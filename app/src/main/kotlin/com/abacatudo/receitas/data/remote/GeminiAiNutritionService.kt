package com.abacatudo.receitas.data.remote

import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.ProteinType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.Base64
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Implementação da camada de IA utilizando a API REST multimodal do Gemini em pt-BR,
 * com alternância automática (round-robin), failover imediato em alta demanda e cooldown por modelo.
 */
class GeminiAiNutritionService(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val apiKeyProvider: suspend () -> String,
    private val isOnline: () -> Boolean = { true },
    private val okHttpClient: OkHttpClient = defaultClient(),
    private val json: Json = defaultJson(),
    private val modelCandidates: List<String> = DEFAULT_MODELS,
    private val enableDynamicModelDiscovery: Boolean = true,
    private val enableRoundRobinRotation: Boolean = true,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
) : AiNutritionService {

    private val routingLock = Any()

    @Volatile
    override var lastUsedModel: String? = null
        private set

    private var rotationIndex: Int = 0
    private var lastApiKeyHash: Int? = null
    private val modelCooldownUntilMs = LinkedHashMap<String, Long>()
    private var cachedDiscoveredModels: List<String> = emptyList()
    private var discoveredModelsFetchedAtMs: Long? = null

    @OptIn(ExperimentalSerializationApi::class)
    private val requestJson: Json = Json(json) {
        encodeDefaults = false
        explicitNulls = false
    }

    override suspend fun testConnection(apiKey: String): RemoteResult<Unit> {
        val prompt = """
            Responda exclusivamente em português brasileiro (pt-BR) e apenas com JSON válido, sem markdown.
            Retorne exatamente o objeto: {"status":"ok"}
        """.trimIndent()

        return executePrompt(
            prompt = prompt,
            explicitApiKey = apiKey,
        ) { cleanedJson ->
            val ping = json.decodeFromString<ConnectionPingPayload>(cleanedJson)
            if (ping.status.isBlank()) {
                error("Resposta de conexão vazia.")
            }
        }
    }

    override suspend fun searchRecipes(query: String): RemoteResult<List<AiRecipeCandidate>> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "Informe o que você deseja buscar para gerar receitas.",
            )
        }

        val prompt = """
            Você é um nutricionista e chef brasileiro. Responda exclusivamente em português brasileiro (pt-BR).
            Retorne APENAS um array JSON válido (sem blocos markdown, sem explicações extras) com 3 a 5 receitas alinhadas à busca: "$trimmedQuery".

            Cada item do array deve seguir exatamente este esquema:
            {
              "title": "Nome da receita em pt-BR",
              "servingsYield": 2.0,
              "prepInstructions": "Modo de preparo claro e passo a passo em pt-BR.",
              "ingredients": [
                {
                  "name": "Nome do ingrediente em pt-BR",
                  "amountInGrams": 100.0,
                  "displayUnit": "g",
                  "displayQuantity": 100.0,
                  "kcal": 130.0,
                  "proteinG": 10.0,
                  "carbsG": 12.0,
                  "fatG": 4.0,
                  "fiberG": 2.0
                }
              ]
            }

            Regras:
            - Use medidas caseiras comuns no Brasil (g, ml, colher de sopa, colher de chá, xícara, unid, fatia) e informe o equivalente total em gramas em amountInGrams.
            - Os valores nutricionais (kcal, proteinG, carbsG, fatG, fiberG) devem representar o total da quantidade usada daquele ingrediente na receita inteira.
            - Todos os números devem ser numéricos >= 0 e servingsYield >= 1.
        """.trimIndent()

        return executePrompt(prompt = prompt) { cleanedJson ->
            json.decodeFromString<List<AiRecipeCandidate>>(cleanedJson)
        }
    }

    override suspend fun refineImportedIngredients(
        title: String,
        rawIngredients: List<String>,
    ): RemoteResult<List<AiRefinedIngredient>> {
        if (rawIngredients.isEmpty()) {
            return RemoteResult.Success(emptyList())
        }

        val linesJson = json.encodeToString(rawIngredients)
        val prompt = """
            Você é um nutricionista brasileiro especialista na tabela TACO. Responda exclusivamente em português brasileiro (pt-BR).
            Analise a receita "$title" e os seguintes ingredientes brutos (em JSON):
            $linesJson

            Retorne APENAS um array JSON válido (sem blocos markdown) contendo um objeto para cada linha, na mesma ordem, seguindo exatamente este esquema:
            {
              "rawLine": "texto original exato da linha",
              "name": "nome limpo do alimento em pt-BR",
              "amountInGrams": 100.0,
              "displayUnit": "colher de sopa",
              "displayQuantity": 2.0,
              "kcal": 120.0,
              "proteinG": 4.0,
              "carbsG": 18.0,
              "fatG": 3.0,
              "fiberG": 2.0
            }

            Regras:
            - Preserve "rawLine" idêntico à entrada.
            - Converta medidas caseiras brasileiras para gramas em amountInGrams e estime kcal e macros totais daquela quantidade.
        """.trimIndent()

        return executePrompt(prompt = prompt) { cleanedJson ->
            json.decodeFromString<List<AiRefinedIngredient>>(cleanedJson)
        }
    }

    override suspend fun generateHealthyTips(
        recipeTitle: String,
        servingsYield: Double,
        perServing: NutritionSummary,
        ingredientSummaries: List<String>,
        dailyGoal: DailyGoal,
    ): RemoteResult<HealthyTipsResult> {
        val ingredientsFormatted = ingredientSummaries.joinToString(separator = "\n- ", prefix = "- ")
        val prompt = """
            Você é um nutricionista brasileiro. Responda exclusivamente em português brasileiro (pt-BR).
            Analise a receita "$recipeTitle" (rendimento: ${formatDecimal(servingsYield)} porções) e gere dicas práticas em JSON válido (sem markdown).

            Nutrição por porção:
            - Calorias: ${formatDecimal(perServing.kcal)} kcal
            - Proteínas: ${formatDecimal(perServing.proteinG)} g
            - Carboidratos: ${formatDecimal(perServing.carbsG)} g
            - Gorduras: ${formatDecimal(perServing.fatG)} g
            - Fibras: ${formatDecimal(perServing.fiberG)} g

            Ingredientes:
            $ingredientsFormatted

            Meta diária do usuário:
            - Calorias: ${dailyGoal.calorieGoal} kcal
            - Proteínas: ${dailyGoal.proteinGoalG} g
            - Carboidratos: ${dailyGoal.carbsGoalG} g
            - Gorduras: ${dailyGoal.fatGoalG} g

            Retorne APENAS um objeto JSON seguindo exatamente este esquema:
            {
              "resumoEquilibrio": "Análise breve e acolhedora em pt-BR do equilíbrio nutricional da receita frente à meta diária.",
              "sugestoesMaisSaudavel": [
                {
                  "suggestion": "Sugestão prática de substituição ou ajuste em pt-BR.",
                  "calorieImpact": "-50 kcal por porção"
                }
              ],
              "combinacoesSaudaveis": [
                "Sugestão de acompanhamento ou refeição complementar em pt-BR."
              ]
            }
        """.trimIndent()

        return executePrompt(prompt = prompt) { cleanedJson ->
            json.decodeFromString<HealthyTipsResult>(cleanedJson)
        }
    }

    override suspend fun analyzePlatePhoto(
        imageBytes: ByteArray,
        mealType: MealType?,
        hint: String?,
    ): RemoteResult<AiPlateAnalysisResult> {
        val mealContext = mealType?.labelPtBr?.let { "Refeição informada: $it." }.orEmpty()
        val hintContext = hint?.trim()?.takeIf { it.isNotEmpty() }?.let { "Observação do usuário: $it." }.orEmpty()
        val prompt = """
            Você é um nutricionista brasileiro especialista na tabela TACO. Responda exclusivamente em português brasileiro (pt-BR).
            Analise a foto do prato e identifique cada alimento visível com estimativa realista da porção.
            $mealContext
            $hintContext

            Retorne APENAS um objeto JSON válido (sem blocos markdown) exatamente neste formato:
            {
              "mealSummary": "Resumo curto do prato em pt-BR",
              "items": [
                {
                  "name": "Nome do alimento em pt-BR",
                  "amountInGrams": 120.0,
                  "displayUnit": "colher de sopa",
                  "displayQuantity": 4.0,
                  "kcal": 154.0,
                  "proteinG": 3.0,
                  "carbsG": 33.7,
                  "fatG": 0.3,
                  "fiberG": 1.9,
                  "confidence": "HIGH"
                }
              ]
            }

            Regras:
            - "confidence" deve ser exatamente "HIGH", "MEDIUM" ou "LOW".
            - Os valores nutricionais (kcal, proteinG, carbsG, fatG, fiberG) devem corresponder à quantidade estimada em amountInGrams.
            - Todos os números devem ser >= 0 e amountInGrams > 0.
        """.trimIndent()

        return executePrompt(prompt = prompt, imageBytes = imageBytes) { cleanedJson ->
            json.decodeFromString<AiPlateAnalysisResult>(cleanedJson)
        }
    }

    override suspend fun extractNutritionLabel(
        imageBytes: ByteArray,
        barcode: String?,
    ): RemoteResult<AiNutritionLabelResult> {
        val prompt = """
            Você é um especialista brasileiro em rotulagem nutricional da ANVISA (RDC 429/2020). Responda exclusivamente em português brasileiro (pt-BR).
            Leia a imagem do rótulo / tabela nutricional deste produto e retorne os nutrientes normalizados para a base de 100 g ou 100 ml.

            Retorne APENAS um objeto JSON válido (sem blocos markdown) exatamente neste formato:
            {
              "productName": "Nome do produto em pt-BR",
              "brand": "Marca se visível ou string vazia",
              "servingSizeDescription": "Porção declarada no rótulo (ex: 30 g / 1 fatia)",
              "kcalPer100g": 250.0,
              "proteinPer100g": 8.5,
              "carbsPer100g": 42.0,
              "fatPer100g": 4.2,
              "fiberPer100g": 3.1
            }

            Regras:
            - Quando a tabela nutricional já possuir a coluna "100 g" ou "100 ml", leia diretamente os valores dessa coluna sem multiplicar.
            - Somente se não existir coluna de 100 g/100 ml, converta a partir da coluna da porção (valor * 100 / tamanho_da_porção_em_g_ou_ml).
            - Prefira os valores do produto como vendido na embalagem (não use a coluna "pronto para consumo" com leite/óleo, a menos que seja a única tabela).
            - Todos os valores numéricos devem ser >= 0.
        """.trimIndent()

        val result = executePrompt(prompt = prompt, imageBytes = imageBytes) { cleanedJson ->
            json.decodeFromString<AiNutritionLabelResult>(cleanedJson)
        }
        return when (result) {
            is RemoteResult.Success -> RemoteResult.Success(
                result.data.copy(barcode = result.data.barcode ?: barcode?.trim()?.takeIf { it.isNotEmpty() }),
            )
            is RemoteResult.Error -> result
        }
    }

    override suspend fun parseNaturalMealText(
        text: String,
        mealType: MealType?,
    ): RemoteResult<List<AiDetectedFoodItem>> {
        val cleanText = text.trim()
        if (cleanText.isBlank()) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "Digite ou fale o que você comeu para analisar.",
            )
        }
        val mealContext = mealType?.labelPtBr?.let { "Contexto da refeição: $it." }.orEmpty()
        val prompt = """
            Você é um nutricionista brasileiro especialista na tabela TACO. Responda exclusivamente em português brasileiro (pt-BR).
            Converta o relato livre do usuário em itens alimentares estruturados com porções em gramas/ml e valores nutricionais.
            $mealContext
            Relato: "$cleanText"

            Retorne APENAS um array JSON válido (sem blocos markdown) com este esquema por item:
            {
              "name": "Nome limpo do alimento em pt-BR",
              "amountInGrams": 100.0,
              "displayUnit": "unidade",
              "displayQuantity": 2.0,
              "kcal": 143.0,
              "proteinG": 12.6,
              "carbsG": 0.7,
              "fatG": 9.5,
              "fiberG": 0.0,
              "confidence": "HIGH"
            }

            Regras:
            - "confidence" deve ser "HIGH", "MEDIUM" ou "LOW".
            - Os valores nutricionais devem ser o total da quantidade consumida naquele item.
        """.trimIndent()

        return executePrompt(prompt = prompt) { cleanedJson ->
            json.decodeFromString<List<AiDetectedFoodItem>>(cleanedJson)
        }
    }

    override suspend fun suggestForRemainingMacros(
        remaining: NutritionSummary,
        mealType: MealType,
        proteinPreference: ProteinType?,
    ): RemoteResult<List<AiMealSuggestion>> {
        val proteinText = proteinPreference?.labelPtBr?.let { "Preferência de proteína: $it." }
            ?: "Sem restrição específica de proteína."
        val prompt = """
            Você é um nutricionista e chef brasileiro. Responda exclusivamente em português brasileiro (pt-BR).
            Sugira de 2 a 4 opções práticas de refeição para "${mealType.labelPtBr}" adequadas ao saldo restante do dia do usuário:
            - Calorias restantes: ${formatDecimal(remaining.kcal)} kcal
            - Proteínas restantes: ${formatDecimal(remaining.proteinG)} g
            - Carboidratos restantes: ${formatDecimal(remaining.carbsG)} g
            - Gorduras restantes: ${formatDecimal(remaining.fatG)} g
            $proteinText

            Retorne APENAS um array JSON válido (sem blocos markdown) onde cada item segue exatamente:
            {
              "title": "Nome do prato ou combinação em pt-BR",
              "reason": "Por que essa opção encaixa bem no saldo restante (1 frase em pt-BR)",
              "servingsYield": 1.0,
              "prepInstructions": "Preparo rápido em 2 ou 3 passos em pt-BR.",
              "ingredients": [
                {
                  "name": "Ingrediente em pt-BR",
                  "amountInGrams": 100.0,
                  "displayUnit": "g",
                  "displayQuantity": 100.0,
                  "kcal": 130.0,
                  "proteinG": 20.0,
                  "carbsG": 5.0,
                  "fatG": 3.0,
                  "fiberG": 1.0
                }
              ]
            }
        """.trimIndent()

        return executePrompt(prompt = prompt) { cleanedJson ->
            json.decodeFromString<List<AiMealSuggestion>>(cleanedJson)
        }
    }

    override suspend fun suggestRecipesFromFridge(
        ingredientsText: String,
        imageBytes: ByteArray?,
    ): RemoteResult<List<AiRecipeCandidate>> {
        val cleanText = ingredientsText.trim()
        if (cleanText.isBlank() && imageBytes == null) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "Informe os ingredientes disponíveis ou envie uma foto da geladeira.",
            )
        }
        val textNote = if (cleanText.isNotBlank()) {
            "Ingredientes informados pelo usuário: $cleanText"
        } else {
            "Identifique os alimentos visíveis na foto da geladeira/despensa."
        }
        val prompt = """
            Você é um nutricionista e chef brasileiro focado em refeições saudáveis e práticas. Responda exclusivamente em português brasileiro (pt-BR).
            $textNote
            Sugira de 2 a 4 receitas que aproveitem principalmente esses ingredientes disponíveis (podendo usar temperos básicos como alho, cebola, sal e azeite).

            Retorne APENAS um array JSON válido (sem blocos markdown) seguindo exatamente este esquema:
            {
              "title": "Nome da receita em pt-BR",
              "servingsYield": 2.0,
              "prepInstructions": "Passo a passo claro em pt-BR.",
              "ingredients": [
                {
                  "name": "Nome do ingrediente em pt-BR",
                  "amountInGrams": 100.0,
                  "displayUnit": "g",
                  "displayQuantity": 100.0,
                  "kcal": 130.0,
                  "proteinG": 10.0,
                  "carbsG": 12.0,
                  "fatG": 4.0,
                  "fiberG": 2.0
                }
              ]
            }
        """.trimIndent()

        return executePrompt(prompt = prompt, imageBytes = imageBytes) { cleanedJson ->
            json.decodeFromString<List<AiRecipeCandidate>>(cleanedJson)
        }
    }

    private suspend fun <T> executePrompt(
        prompt: String,
        explicitApiKey: String? = null,
        imageBytes: ByteArray? = null,
        imageMimeType: String = "image/jpeg",
        decode: (String) -> T,
    ): RemoteResult<T> {
        if (imageBytes != null) {
            if (imageBytes.isEmpty()) {
                return RemoteResult.Error(
                    kind = RemoteErrorKind.INVALID_IMAGE,
                    messagePtBr = "Não foi possível ler a imagem selecionada. Tente outra foto.",
                )
            }
            if (imageBytes.size > MAX_IMAGE_BYTES) {
                return RemoteResult.Error(
                    kind = RemoteErrorKind.IMAGE_TOO_LARGE,
                    messagePtBr = "A imagem ficou muito grande para envio. Tente outra foto ou reduza a resolução.",
                )
            }
        }

        if (!isOnline()) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.OFFLINE,
                messagePtBr = "Sem conexão com a internet. Os recursos offline continuam disponíveis.",
            )
        }

        val apiKey = (explicitApiKey ?: apiKeyProvider()).trim()
        if (apiKey.isBlank()) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.MISSING_API_KEY,
                messagePtBr = "Chave da API do Gemini não configurada. Adicione sua chave na aba Perfil para usar os recursos de IA.",
            )
        }

        val parts = buildList {
            add(GeminiPart(text = prompt))
            if (imageBytes != null) {
                val base64Data = Base64.getEncoder().encodeToString(imageBytes)
                add(
                    GeminiPart(
                        inlineData = GeminiInlineData(
                            mimeType = imageMimeType,
                            data = base64Data,
                        ),
                    ),
                )
            }
        }

        val hasImage = imageBytes != null
        val configured = modelCandidates
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .ifEmpty { DEFAULT_MODELS }

        return withContext(Dispatchers.IO) {
            val nowStart = clockMs()
            val (healthyStatic, coolingStatic) = synchronized(routingLock) {
                resetRoutingIfApiKeyChangedLocked(apiKey)
                pruneExpiredCooldownsLocked(nowStart)

                val rotated = if (enableRoundRobinRotation && configured.size > 1) {
                    val startIdx = rotationIndex.mod(configured.size)
                    configured.drop(startIdx) + configured.take(startIdx)
                } else {
                    configured
                }

                val healthy = rotated.filter { it !in modelCooldownUntilMs }
                val cooling = rotated
                    .filter { it in modelCooldownUntilMs }
                    .sortedBy { modelCooldownUntilMs[it] ?: Long.MAX_VALUE }
                healthy to cooling
            }

            val triedModels = LinkedHashSet<String>()
            val retryableErrors = mutableListOf<RetryableFailureRecord>()
            var timeoutAttempts = 0

            suspend fun tryModel(model: String): RemoteResult<T>? {
                if (!triedModels.add(model)) return null
                when (val outcome = executeOnModel(model = model, apiKey = apiKey, parts = parts, hasImage = hasImage)) {
                    is HttpPostOutcome.Success -> {
                        lastUsedModel = model
                        synchronized(routingLock) {
                            modelCooldownUntilMs.remove(model)
                            if (enableRoundRobinRotation && configured.isNotEmpty()) {
                                val idx = configured.indexOf(model)
                                if (idx >= 0) {
                                    rotationIndex = (idx + 1) % configured.size
                                }
                            }
                        }
                        return decodeGeminiResponse(outcome.body, decode)
                    }
                    is HttpPostOutcome.RetryableModelError -> {
                        if (outcome.cooldownMs > 0L) {
                            val cooldownUntil = clockMs() + outcome.cooldownMs
                            synchronized(routingLock) {
                                modelCooldownUntilMs[model] = cooldownUntil
                            }
                        }
                        retryableErrors.add(
                            RetryableFailureRecord(
                                model = model,
                                reason = outcome.reason,
                                httpCode = outcome.httpCode,
                                error = outcome.error,
                            ),
                        )
                        if (outcome.reason == RetryReason.TIMEOUT) {
                            timeoutAttempts++
                        }
                        return null
                    }
                    is HttpPostOutcome.FatalFailure -> return outcome.error
                    is HttpPostOutcome.UnsupportedOption -> return outcome.error
                }
            }

            // Fase A: tenta modelos estáticos saudáveis em ordem rotacionada
            for (model in healthyStatic) {
                if (triedModels.size >= MAX_TOTAL_MODEL_ATTEMPTS || timeoutAttempts >= MAX_TIMEOUT_ATTEMPTS) break
                tryModel(model)?.let { return@withContext it }
            }

            // Fase B: descoberta dinâmica em cache caso os estáticos falhem ou estejam em cooldown
            val discoveredAll = if (
                enableDynamicModelDiscovery &&
                triedModels.size < MAX_TOTAL_MODEL_ATTEMPTS &&
                timeoutAttempts < MAX_TIMEOUT_ATTEMPTS
            ) {
                getDiscoveredFallbackModels(apiKey = apiKey, nowMs = clockMs())
            } else {
                emptyList()
            }

            if (discoveredAll.isNotEmpty()) {
                val nowDisc = clockMs()
                val (healthyDiscovered, coolingDiscovered) = synchronized(routingLock) {
                    pruneExpiredCooldownsLocked(nowDisc)
                    val available = discoveredAll.filter { it !in triedModels }
                    val healthy = available.filter { it !in modelCooldownUntilMs }
                    val cooling = available
                        .filter { it in modelCooldownUntilMs }
                        .sortedBy { modelCooldownUntilMs[it] ?: Long.MAX_VALUE }
                    healthy to cooling
                }

                var dynamicTriedCount = 0
                for (model in healthyDiscovered) {
                    if (dynamicTriedCount >= MAX_DYNAMIC_FALLBACK_ATTEMPTS) break
                    if (triedModels.size >= MAX_TOTAL_MODEL_ATTEMPTS || timeoutAttempts >= MAX_TIMEOUT_ATTEMPTS) break
                    dynamicTriedCount++
                    tryModel(model)?.let { return@withContext it }
                }

                // Fase C parcial para descobertos em cooldown apenas se ainda houver orçamento e nenhum sucesso
                if (triedModels.size < MAX_TOTAL_MODEL_ATTEMPTS && timeoutAttempts < MAX_TIMEOUT_ATTEMPTS) {
                    val coolingCombined = (coolingStatic + coolingDiscovered)
                        .distinct()
                        .filter { it !in triedModels }
                        .sortedBy { model ->
                            synchronized(routingLock) { modelCooldownUntilMs[model] ?: Long.MAX_VALUE }
                        }
                    for (model in coolingCombined) {
                        if (triedModels.size >= MAX_TOTAL_MODEL_ATTEMPTS || timeoutAttempts >= MAX_TIMEOUT_ATTEMPTS) break
                        tryModel(model)?.let { return@withContext it }
                    }
                }
            } else if (triedModels.size < MAX_TOTAL_MODEL_ATTEMPTS && timeoutAttempts < MAX_TIMEOUT_ATTEMPTS) {
                // Fase C: todos os estáticos estavam em cooldown — tenta o de expiração mais próxima
                for (model in coolingStatic) {
                    if (triedModels.size >= MAX_TOTAL_MODEL_ATTEMPTS || timeoutAttempts >= MAX_TIMEOUT_ATTEMPTS) break
                    tryModel(model)?.let { return@withContext it }
                }
            }

            selectBestAggregatedError(retryableErrors, triedModels.size)
        }
    }

    private fun resetRoutingIfApiKeyChangedLocked(apiKey: String) {
        val hash = apiKey.hashCode()
        if (lastApiKeyHash != null && lastApiKeyHash != hash) {
            modelCooldownUntilMs.clear()
            cachedDiscoveredModels = emptyList()
            discoveredModelsFetchedAtMs = null
            rotationIndex = 0
            lastUsedModel = null
        }
        lastApiKeyHash = hash
    }

    private fun pruneExpiredCooldownsLocked(nowMs: Long) {
        val iterator = modelCooldownUntilMs.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value <= nowMs) {
                iterator.remove()
            }
        }
    }

    private fun selectBestAggregatedError(
        records: List<RetryableFailureRecord>,
        triedCount: Int,
    ): RemoteResult.Error {
        if (records.isEmpty()) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.NETWORK_ERROR,
                messagePtBr = "Modelo do Gemini indisponível para sua chave (HTTP 404). Verifique se a API está ativa no Google AI Studio.",
            )
        }

        val count = triedCount.coerceAtLeast(1)
        val rateLimited = records.lastOrNull { it.reason == RetryReason.RATE_LIMITED }
        if (rateLimited != null) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.RATE_LIMITED,
                messagePtBr = "Todos os modelos Gemini testados ($count) atingiram o limite de requisições no momento. Aguarde cerca de 1 minuto e tente novamente.",
            )
        }

        val overloaded = records.lastOrNull { it.reason == RetryReason.OVERLOADED }
        if (overloaded != null) {
            val codeLabel = if (overloaded.httpCode > 0) "HTTP ${overloaded.httpCode}" else "indisponível"
            return RemoteResult.Error(
                kind = RemoteErrorKind.NETWORK_ERROR,
                messagePtBr = "Os modelos Gemini testados ($count) estão com alta demanda no momento ($codeLabel). Tente novamente em instantes.",
            )
        }

        val timedOut = records.lastOrNull { it.reason == RetryReason.TIMEOUT }
        if (timedOut != null) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.TIMEOUT,
                messagePtBr = "Os modelos Gemini testados ($count) demoraram mais que o esperado. Tente novamente em instantes.",
            )
        }

        val unsupportedModality = records.lastOrNull { it.reason == RetryReason.UNSUPPORTED_MODALITY }
        if (unsupportedModality != null) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.NETWORK_ERROR,
                messagePtBr = "Nenhum modelo Gemini disponível aceitou o envio da imagem no momento. Tente novamente em instantes.",
            )
        }

        return records.last().error
    }

    private fun executeOnModel(
        model: String,
        apiKey: String,
        parts: List<GeminiPart>,
        hasImage: Boolean,
    ): HttpPostOutcome {
        val cleanBase = baseUrl.trimEnd('/')
        val endpoint = "$cleanBase/v1beta/models/$model:generateContent"
        var includeThinking = true
        var includeJsonMime = true

        repeat(3) {
            val payload = GeminiGenerateRequest(
                contents = listOf(
                    GeminiContent(
                        role = "user",
                        parts = parts,
                    ),
                ),
                generationConfig = GeminiGenerationConfig(
                    responseMimeType = if (includeJsonMime) "application/json" else null,
                    thinkingConfig = if (includeThinking) GeminiThinkingConfig(thinkingLevel = "low") else null,
                ),
            )
            val outcome = performPost(
                endpoint = endpoint,
                apiKey = apiKey,
                bodyJson = requestJson.encodeToString(payload),
                hasImage = hasImage,
            )
            when (outcome) {
                is HttpPostOutcome.UnsupportedOption -> {
                    when (outcome.option) {
                        UnsupportedConfigOption.THINKING_CONFIG -> if (includeThinking) {
                            includeThinking = false
                        } else {
                            return HttpPostOutcome.FatalFailure(outcome.error)
                        }
                        UnsupportedConfigOption.JSON_MIME -> if (includeJsonMime) {
                            includeJsonMime = false
                        } else {
                            return HttpPostOutcome.FatalFailure(outcome.error)
                        }
                    }
                }
                else -> return outcome
            }
        }

        return HttpPostOutcome.FatalFailure(
            RemoteResult.Error(
                kind = RemoteErrorKind.NETWORK_ERROR,
                messagePtBr = "Não foi possível consultar o modelo $model.",
            ),
        )
    }

    private fun getDiscoveredFallbackModels(
        apiKey: String,
        nowMs: Long,
    ): List<String> {
        synchronized(routingLock) {
            val fetchedAt = discoveredModelsFetchedAtMs
            if (fetchedAt != null && (nowMs - fetchedAt) < DISCOVERY_CACHE_TTL_MS && cachedDiscoveredModels.isNotEmpty()) {
                return cachedDiscoveredModels
            }
        }

        val discovered = fetchAvailableModels(apiKey)
        if (discovered.isNotEmpty()) {
            synchronized(routingLock) {
                cachedDiscoveredModels = discovered
                discoveredModelsFetchedAtMs = clockMs()
            }
        }
        return discovered
    }

    private fun fetchAvailableModels(apiKey: String): List<String> {
        val endpoint = "${baseUrl.trimEnd('/')}/v1beta/models"
        val request = Request.Builder()
            .url(endpoint)
            .get()
            .header("x-goog-api-key", apiKey)
            .build()

        val rawBody = try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                response.body.string()
            }
        } catch (_: IOException) {
            return emptyList()
        }

        val listResponse = runCatching {
            json.decodeFromString<GeminiModelsListResponse>(rawBody)
        }.getOrNull() ?: return emptyList()

        return listResponse.models
            .asSequence()
            .filter { "generateContent" in it.supportedGenerationMethods }
            .map { it.name.removePrefix("models/").trim() }
            .filter { id ->
                id.isNotBlank() &&
                    (id.startsWith("gemini-") || id.startsWith("gemma-")) &&
                    EXCLUDED_MODEL_TOKENS.none { token -> token in id.lowercase() }
            }
            .distinct()
            .sortedWith(compareBy(::modelPriorityScore))
            .toList()
    }

    private fun modelPriorityScore(modelId: String): Int {
        val lower = modelId.lowercase()
        val exactPreference = when {
            lower == "gemini-4-hydrogen" -> 0
            lower.startsWith("gemini-4-hydrogen") -> 1
            lower == "gemini-3.5-flash-lite" -> 2
            lower.startsWith("gemini-3.5-flash-lite") -> 3
            lower == "gemini-4-argon" -> 4
            lower.startsWith("gemini-4-argon") -> 5
            lower == "gemini-3.1-flash-lite" -> 6
            lower.startsWith("gemini-3.1-flash-lite") -> 7
            lower == "gemini-3.8-flash" -> 8
            lower.startsWith("gemini-3.8-flash") -> 9
            lower == "gemini-3.6-flash" -> 10
            lower.startsWith("gemini-3.6-flash") -> 11
            lower.startsWith("gemini-4-") -> 12
            lower.startsWith("gemini-3.") && "flash" in lower -> 14
            lower.startsWith("gemini-") && ("flash" in lower || "hydrogen" in lower || "lite" in lower) -> 20
            lower.startsWith("gemini-") -> 28
            lower.startsWith("gemma-4-") -> 35
            else -> 40
        }
        val penalty = buildList {
            if ("-exp" in lower || "experimental" in lower) add(100)
            if ("pro" in lower || "carbon" in lower || "neon" in lower || "ultra" in lower) add(8)
        }.sum()
        return exactPreference + penalty
    }

    private fun performPost(
        endpoint: String,
        apiKey: String,
        bodyJson: String,
        hasImage: Boolean,
    ): HttpPostOutcome {
        val request = Request.Builder()
            .url(endpoint)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=utf-8")
            .header("x-goog-api-key", apiKey)
            .build()

        return try {
            okHttpClient.newCall(request).execute().use { response ->
                val code = response.code
                val responseBody = response.body.string()
                val sanitizedDetail = extractSanitizedErrorDetail(responseBody)
                val retryAfterMs = parseRetryAfterMs(response.header("Retry-After"))
                when {
                    code == 401 || code == 403 -> HttpPostOutcome.FatalFailure(
                        RemoteResult.Error(
                            kind = RemoteErrorKind.INVALID_API_KEY,
                            messagePtBr = "Chave da API do Gemini inválida ou sem permissão. Confira sua chave na aba Perfil.",
                        ),
                    )
                    code == 400 && responseBody.contains("API_KEY_INVALID", ignoreCase = true) -> HttpPostOutcome.FatalFailure(
                        RemoteResult.Error(
                            kind = RemoteErrorKind.INVALID_API_KEY,
                            messagePtBr = "Chave da API do Gemini inválida. Confira sua chave na aba Perfil.",
                        ),
                    )
                    code == 400 && (
                        responseBody.contains("thinkingConfig", ignoreCase = true) ||
                            responseBody.contains("thinkingLevel", ignoreCase = true)
                        ) -> HttpPostOutcome.UnsupportedOption(
                        option = UnsupportedConfigOption.THINKING_CONFIG,
                        error = RemoteResult.Error(
                            kind = RemoteErrorKind.NETWORK_ERROR,
                            messagePtBr = buildHttpErrorMessage(code, sanitizedDetail),
                        ),
                    )
                    code == 400 && (
                        responseBody.contains("JSON mode", ignoreCase = true) ||
                            responseBody.contains("responseMimeType", ignoreCase = true) ||
                            responseBody.contains("response_mime_type", ignoreCase = true)
                        ) -> HttpPostOutcome.UnsupportedOption(
                        option = UnsupportedConfigOption.JSON_MIME,
                        error = RemoteResult.Error(
                            kind = RemoteErrorKind.NETWORK_ERROR,
                            messagePtBr = buildHttpErrorMessage(code, sanitizedDetail),
                        ),
                    )
                    code == 400 && hasImage && UNSUPPORTED_MODALITY_HINTS.any {
                        responseBody.contains(it, ignoreCase = true)
                    } -> HttpPostOutcome.RetryableModelError(
                        reason = RetryReason.UNSUPPORTED_MODALITY,
                        httpCode = code,
                        cooldownMs = 0L,
                        error = RemoteResult.Error(
                            kind = RemoteErrorKind.NETWORK_ERROR,
                            messagePtBr = buildHttpErrorMessage(code, sanitizedDetail),
                        ),
                    )
                    code == 404 -> HttpPostOutcome.RetryableModelError(
                        reason = RetryReason.NOT_FOUND,
                        httpCode = code,
                        cooldownMs = COOLDOWN_NOT_FOUND_MS,
                        error = RemoteResult.Error(
                            kind = RemoteErrorKind.NETWORK_ERROR,
                            messagePtBr = buildNotFoundMessage(sanitizedDetail),
                        ),
                    )
                    code == 429 -> HttpPostOutcome.RetryableModelError(
                        reason = RetryReason.RATE_LIMITED,
                        httpCode = code,
                        cooldownMs = retryAfterMs ?: if (isDailyOrZeroQuota(responseBody)) {
                            COOLDOWN_DAILY_QUOTA_MS
                        } else {
                            COOLDOWN_RATE_LIMIT_MS
                        },
                        error = RemoteResult.Error(
                            kind = RemoteErrorKind.RATE_LIMITED,
                            messagePtBr = "Limite de requisições da API do Gemini atingido. Aguarde alguns instantes e tente novamente.",
                        ),
                    )
                    code == 503 || code == 529 -> HttpPostOutcome.RetryableModelError(
                        reason = RetryReason.OVERLOADED,
                        httpCode = code,
                        cooldownMs = retryAfterMs ?: COOLDOWN_OVERLOADED_MS,
                        error = RemoteResult.Error(
                            kind = RemoteErrorKind.NETWORK_ERROR,
                            messagePtBr = buildHttpErrorMessage(code, sanitizedDetail),
                        ),
                    )
                    code == 500 || code == 502 -> HttpPostOutcome.RetryableModelError(
                        reason = RetryReason.OVERLOADED,
                        httpCode = code,
                        cooldownMs = retryAfterMs ?: COOLDOWN_SERVER_ERROR_MS,
                        error = RemoteResult.Error(
                            kind = RemoteErrorKind.NETWORK_ERROR,
                            messagePtBr = buildHttpErrorMessage(code, sanitizedDetail),
                        ),
                    )
                    code == 408 || code == 504 -> HttpPostOutcome.RetryableModelError(
                        reason = RetryReason.TIMEOUT,
                        httpCode = code,
                        cooldownMs = retryAfterMs ?: COOLDOWN_SERVER_ERROR_MS,
                        error = RemoteResult.Error(
                            kind = RemoteErrorKind.TIMEOUT,
                            messagePtBr = "A resposta da IA demorou mais que o esperado. Tente novamente em instantes.",
                        ),
                    )
                    !response.isSuccessful -> HttpPostOutcome.FatalFailure(
                        RemoteResult.Error(
                            kind = RemoteErrorKind.NETWORK_ERROR,
                            messagePtBr = buildHttpErrorMessage(code, sanitizedDetail),
                        ),
                    )
                    responseBody.isBlank() -> HttpPostOutcome.FatalFailure(
                        RemoteResult.Error(
                            kind = RemoteErrorKind.PARSE_ERROR,
                            messagePtBr = "A IA retornou uma resposta vazia. Tente novamente.",
                        ),
                    )
                    else -> HttpPostOutcome.Success(responseBody)
                }
            }
        } catch (_: SocketTimeoutException) {
            HttpPostOutcome.RetryableModelError(
                reason = RetryReason.TIMEOUT,
                httpCode = 0,
                cooldownMs = COOLDOWN_SERVER_ERROR_MS,
                error = RemoteResult.Error(
                    kind = RemoteErrorKind.TIMEOUT,
                    messagePtBr = "A resposta da IA demorou mais que o esperado. Tente novamente em instantes.",
                ),
            )
        } catch (e: InterruptedIOException) {
            val isTimeout = e.message?.contains("timeout", ignoreCase = true) == true
            if (isTimeout) {
                HttpPostOutcome.RetryableModelError(
                    reason = RetryReason.TIMEOUT,
                    httpCode = 0,
                    cooldownMs = COOLDOWN_SERVER_ERROR_MS,
                    error = RemoteResult.Error(
                        kind = RemoteErrorKind.TIMEOUT,
                        messagePtBr = "A resposta da IA demorou mais que o esperado. Tente novamente em instantes.",
                    ),
                )
            } else {
                HttpPostOutcome.FatalFailure(
                    RemoteResult.Error(
                        kind = RemoteErrorKind.NETWORK_ERROR,
                        messagePtBr = "Falha na comunicação com a IA. Verifique sua internet e tente novamente.",
                    ),
                )
            }
        } catch (_: IOException) {
            HttpPostOutcome.FatalFailure(
                RemoteResult.Error(
                    kind = RemoteErrorKind.NETWORK_ERROR,
                    messagePtBr = "Erro de conexão ao consultar a IA. Verifique sua internet e tente novamente.",
                ),
            )
        }
    }

    private fun parseRetryAfterMs(headerValue: String?): Long? {
        val raw = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val seconds = raw.toDoubleOrNull() ?: return null
        if (!seconds.isFinite() || seconds <= 0.0) return null
        return (seconds * 1000.0).toLong().coerceIn(MIN_RETRY_AFTER_MS, MAX_RETRY_AFTER_MS)
    }

    private fun isDailyOrZeroQuota(responseBody: String): Boolean =
        responseBody.contains("limit: 0", ignoreCase = true) ||
            responseBody.contains("PerDay", ignoreCase = true) ||
            responseBody.contains("daily", ignoreCase = true)

    private fun extractSanitizedErrorDetail(rawBody: String): String? {
        val rawMessage = runCatching {
            json.decodeFromString<GeminiApiErrorEnvelope>(rawBody).error?.message
        }.getOrNull() ?: return null

        val sanitized = API_KEY_SECRET_REGEX.replace(rawMessage, "[chave]")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .take(MAX_ERROR_DETAIL_CHARS)
        return sanitized.takeIf { it.isNotEmpty() }
    }

    private fun buildHttpErrorMessage(code: Int, detail: String?): String =
        if (detail != null) {
            "Não foi possível consultar a IA (erro HTTP $code: $detail). Tente novamente em instantes."
        } else {
            "Não foi possível consultar a IA (erro HTTP $code). Tente novamente em instantes."
        }

    private fun buildNotFoundMessage(detail: String?): String =
        if (detail != null) {
            "Modelo do Gemini indisponível para sua chave (HTTP 404: $detail). Verifique se a API está ativa no Google AI Studio."
        } else {
            "Modelo do Gemini indisponível para sua chave (HTTP 404). Verifique se a API está ativa no Google AI Studio."
        }

    private fun <T> decodeGeminiResponse(
        rawResponseBody: String,
        decode: (String) -> T,
    ): RemoteResult<T> {
        val envelope = runCatching {
            json.decodeFromString<GeminiGenerateResponse>(rawResponseBody)
        }.getOrNull()
            ?: return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "Não foi possível interpretar a resposta da IA. Tente novamente.",
            )

        val candidateText = envelope.candidates
            .firstOrNull()
            ?.content
            ?.parts
            ?.filter { it.thought != true }
            ?.mapNotNull { part -> part.text?.takeIf { it.isNotBlank() } }
            ?.joinToString(separator = "")
            ?.takeIf { it.isNotBlank() }
            ?: return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "A IA não retornou conteúdo utilizável. Tente reformular ou tentar novamente.",
            )

        val cleanedText = stripMarkdownCodeFences(candidateText)
        val parsed = runCatching { decode(cleanedText) }.getOrNull()
            ?: return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "A IA respondeu em um formato inesperado. Tente novamente.",
            )

        return RemoteResult.Success(parsed)
    }

    private fun formatDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)

    private enum class RetryReason {
        RATE_LIMITED,
        OVERLOADED,
        TIMEOUT,
        UNSUPPORTED_MODALITY,
        NOT_FOUND,
    }

    private enum class UnsupportedConfigOption {
        THINKING_CONFIG,
        JSON_MIME,
    }

    private data class RetryableFailureRecord(
        val model: String,
        val reason: RetryReason,
        val httpCode: Int,
        val error: RemoteResult.Error,
    )

    private sealed interface HttpPostOutcome {
        data class Success(val body: String) : HttpPostOutcome
        data class RetryableModelError(
            val reason: RetryReason,
            val httpCode: Int,
            val cooldownMs: Long,
            val error: RemoteResult.Error,
        ) : HttpPostOutcome
        data class UnsupportedOption(
            val option: UnsupportedConfigOption,
            val error: RemoteResult.Error,
        ) : HttpPostOutcome
        data class FatalFailure(val error: RemoteResult.Error) : HttpPostOutcome
    }

    @Serializable
    private data class GeminiGenerateRequest(
        val contents: List<GeminiContent>,
        val generationConfig: GeminiGenerationConfig,
    )

    @Serializable
    private data class GeminiContent(
        val role: String,
        val parts: List<GeminiPart>,
    )

    @Serializable
    private data class GeminiPart(
        val text: String? = null,
        val inlineData: GeminiInlineData? = null,
        val thought: Boolean? = null,
    )

    @Serializable
    private data class GeminiInlineData(
        val mimeType: String,
        val data: String,
    )

    @Serializable
    private data class GeminiThinkingConfig(
        val thinkingLevel: String,
    )

    @Serializable
    private data class GeminiGenerationConfig(
        val responseMimeType: String? = null,
        val thinkingConfig: GeminiThinkingConfig? = null,
    )

    @Serializable
    private data class GeminiGenerateResponse(
        val candidates: List<GeminiCandidate> = emptyList(),
    )

    @Serializable
    private data class GeminiCandidate(
        val content: GeminiCandidateContent? = null,
    )

    @Serializable
    private data class GeminiCandidateContent(
        val parts: List<GeminiPart> = emptyList(),
    )

    @Serializable
    private data class GeminiModelsListResponse(
        val models: List<GeminiModelInfo> = emptyList(),
    )

    @Serializable
    private data class GeminiModelInfo(
        val name: String = "",
        val supportedGenerationMethods: List<String> = emptyList(),
    )

    @Serializable
    private data class GeminiApiErrorEnvelope(
        val error: GeminiApiErrorBody? = null,
    )

    @Serializable
    private data class GeminiApiErrorBody(
        val message: String? = null,
    )

    @Serializable
    private data class ConnectionPingPayload(
        val status: String = "",
    )

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/"
        const val MAX_IMAGE_BYTES = 3_000_000
        val DEFAULT_MODELS = listOf(
            "gemini-4-hydrogen",
            "gemini-3.5-flash-lite",
            "gemini-4-argon",
            "gemini-3.1-flash-lite",
        )
        private const val MAX_DYNAMIC_FALLBACK_ATTEMPTS = 4
        private const val MAX_TOTAL_MODEL_ATTEMPTS = 6
        private const val MAX_TIMEOUT_ATTEMPTS = 2
        private const val COOLDOWN_OVERLOADED_MS = 60_000L
        private const val COOLDOWN_SERVER_ERROR_MS = 45_000L
        private const val COOLDOWN_RATE_LIMIT_MS = 90_000L
        private const val COOLDOWN_DAILY_QUOTA_MS = 10 * 60_000L
        private const val COOLDOWN_NOT_FOUND_MS = 30 * 60_000L
        private const val MIN_RETRY_AFTER_MS = 10_000L
        private const val MAX_RETRY_AFTER_MS = 5 * 60_000L
        private const val DISCOVERY_CACHE_TTL_MS = 15 * 60_000L
        private const val MAX_ERROR_DETAIL_CHARS = 140
        private val EXCLUDED_MODEL_TOKENS = listOf(
            "embedding", "imagen", "veo", "lyria", "tts", "image", "live",
            "transcribe", "decision", "genie", "aqa", "robotics",
            "computer-use", "deep-research", "tuning", "bison", "gecko", "learnlm",
            "nano-banana", "omni", "gemini-1.", "gemini-2.0", "gemini-2.5",
        )
        private val UNSUPPORTED_MODALITY_HINTS = listOf(
            "does not support image",
            "image input",
            "multimodal",
            "inlineData",
            "modality",
        )
        private val API_KEY_SECRET_REGEX = Regex("AIza[0-9A-Za-z_\\-]{8,}")
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /** Remove cercas markdown ```json ... ``` antes da desserialização JSON. */
        internal fun stripMarkdownCodeFences(raw: String): String {
            var text = raw.trim()
            if (text.startsWith("```")) {
                text = text.removePrefix("```")
                val firstNewline = text.indexOf('\n')
                if (firstNewline >= 0) {
                    val header = text.substring(0, firstNewline).trim()
                    if (header.all { it.isLetterOrDigit() || it == '-' || it == '_' }) {
                        text = text.substring(firstNewline + 1)
                    }
                } else if (text.startsWith("json", ignoreCase = true)) {
                    text = text.drop(4)
                }
                if (text.trimEnd().endsWith("```")) {
                    text = text.trimEnd().removeSuffix("```")
                }
            }
            return text.trim()
        }

        /** Cria o cliente OkHttp padrão com timeouts adequados e failover rápido entre modelos. */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()

        /** Instância padrão de Json tolerante a campos extras retornados pela API. */
        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
