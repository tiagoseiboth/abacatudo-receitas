package com.abacatudo.receitas.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/** Conteúdo extraído de uma página web de receita via JSON-LD ou leitura limpa de HTML. */
data class ScrapedRecipeContent(
    val title: String,
    val servingsYield: Double,
    val ingredientLines: List<String>,
    val prepInstructions: String,
    val rawReadableText: String,
)

/** Extrator HTTP + HTML para importar receitas de URLs com suporte a Schema.org JSON-LD. */
class RecipeWebScraper(
    private val okHttpClient: OkHttpClient = defaultClient(),
    private val isOnline: () -> Boolean = { true },
    private val allowCleartextHttp: Boolean = false,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** Baixa e interpreta o HTML de [url], retornando JSON-LD estruturado quando disponível ou texto limpo. */
    suspend fun fetchRecipeFromUrl(url: String): RemoteResult<ScrapedRecipeContent> {
        if (!isOnline()) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.OFFLINE,
                messagePtBr = "Sem conexão com a internet. Você ainda pode colar o texto da receita manualmente.",
            )
        }

        val parsedUrl = url.trim().toHttpUrlOrNull()
        if (parsedUrl == null || parsedUrl.scheme !in ALLOWED_SCHEMES) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.NETWORK_ERROR,
                messagePtBr = "Link inválido. Verifique o endereço (http/https) ou cole o texto da receita.",
            )
        }
        if (parsedUrl.scheme == "http" && !allowCleartextHttp) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.NETWORK_ERROR,
                messagePtBr = "Links HTTP sem segurança não são suportados. Use um endereço https:// ou cole o texto da receita.",
            )
        }

        val htmlResult = withContext(Dispatchers.IO) {
            fetchHtml(parsedUrl.toString())
        }
        return when (htmlResult) {
            is RemoteResult.Error -> htmlResult
            is RemoteResult.Success -> parseHtmlContent(htmlResult.data, parsedUrl.toString())
        }
    }

    private fun fetchHtml(url: String): RemoteResult<String> {
        val request = Request.Builder()
            .url(url)
            .get()
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
            )
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "pt-BR,pt;q=0.9,en;q=0.8")
            .build()

        return try {
            okHttpClient.newCall(request).execute().use { response ->
                val code = response.code
                when {
                    code in setOf(401, 403, 406, 451) -> RemoteResult.Error(
                        kind = RemoteErrorKind.SCRAPE_BLOCKED,
                        messagePtBr = "Este site bloqueou a leitura automática. Copie o texto da receita no navegador e cole aqui no app.",
                    )
                    code == 429 -> RemoteResult.Error(
                        kind = RemoteErrorKind.RATE_LIMITED,
                        messagePtBr = "O site limitou o acesso temporariamente. Tente novamente em instantes ou cole o texto da receita.",
                    )
                    code == 408 || code == 504 -> RemoteResult.Error(
                        kind = RemoteErrorKind.TIMEOUT,
                        messagePtBr = "O site demorou para responder. Tente novamente ou cole o texto da receita.",
                    )
                    !response.isSuccessful -> RemoteResult.Error(
                        kind = RemoteErrorKind.NETWORK_ERROR,
                        messagePtBr = "Não foi possível carregar a página (erro HTTP $code). Tente colar o texto da receita.",
                    )
                    else -> {
                        val body = response.body.string()
                        if (body.isBlank()) {
                            RemoteResult.Error(
                                kind = RemoteErrorKind.PARSE_ERROR,
                                messagePtBr = "A página retornou conteúdo vazio. Tente colar o texto da receita manualmente.",
                            )
                        } else {
                            RemoteResult.Success(body)
                        }
                    }
                }
            }
        } catch (_: SocketTimeoutException) {
            RemoteResult.Error(
                kind = RemoteErrorKind.TIMEOUT,
                messagePtBr = "O site demorou para responder. Tente novamente ou cole o texto da receita.",
            )
        } catch (e: InterruptedIOException) {
            val isTimeout = e.message?.contains("timeout", ignoreCase = true) == true
            RemoteResult.Error(
                kind = if (isTimeout) RemoteErrorKind.TIMEOUT else RemoteErrorKind.NETWORK_ERROR,
                messagePtBr = if (isTimeout) {
                    "O site demorou para responder. Tente novamente ou cole o texto da receita."
                } else {
                    "Falha ao ler a página. Verifique sua conexão ou cole o texto da receita."
                },
            )
        } catch (_: IOException) {
            RemoteResult.Error(
                kind = RemoteErrorKind.NETWORK_ERROR,
                messagePtBr = "Não foi possível conectar ao site. Verifique sua internet ou cole o texto da receita.",
            )
        }
    }

    private fun parseHtmlContent(html: String, baseUrl: String): RemoteResult<ScrapedRecipeContent> {
        val doc = Jsoup.parse(html, baseUrl)
        val readableText = extractReadableText(doc)
        val fallbackTitle = doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotBlank() }
            ?: doc.title().trim()

        val recipeObject = findRecipeJsonLd(doc)
        if (recipeObject != null) {
            val title = recipeObject["name"]?.let(::extractTextValue).orEmpty().ifBlank { fallbackTitle }
            val servingsYield = parseYield(recipeObject["recipeYield"])
            val ingredients = parseIngredients(recipeObject["recipeIngredient"])
            val instructions = parseInstructions(recipeObject["recipeInstructions"])
            return RemoteResult.Success(
                ScrapedRecipeContent(
                    title = title,
                    servingsYield = servingsYield,
                    ingredientLines = ingredients,
                    prepInstructions = instructions,
                    rawReadableText = readableText,
                ),
            )
        }

        if (readableText.isBlank() && fallbackTitle.isBlank()) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "Não foi possível extrair texto legível desta página. Tente colar o texto da receita.",
            )
        }

        return RemoteResult.Success(
            ScrapedRecipeContent(
                title = fallbackTitle,
                servingsYield = 1.0,
                ingredientLines = emptyList(),
                prepInstructions = "",
                rawReadableText = readableText,
            ),
        )
    }

    private fun extractReadableText(sourceDoc: Document): String {
        val cleanDoc = sourceDoc.clone()
        cleanDoc.outputSettings(Document.OutputSettings().prettyPrint(false))
        cleanDoc.select("script, style, noscript, iframe, svg").remove()
        cleanDoc.select("br").after("\n")
        cleanDoc.select("p, h1, h2, h3, h4, h5, h6, li, tr").append("\n")

        val bodyText = cleanDoc.body().wholeText()
        return bodyText
            .lines()
            .map { line -> line.trim().replace(MULTI_WHITESPACE_REGEX, " ") }
            .filter { it.isNotBlank() }
            .joinToString("\n")
    }

    private fun findRecipeJsonLd(doc: Document): JsonObject? {
        val scripts = doc.select("script[type=application/ld+json]")
        for (script in scripts) {
            val rawJson = script.data().ifBlank { script.html() }.trim()
            if (rawJson.isBlank()) continue
            val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: continue
            val match = findRecipeNode(root)
            if (match != null) return match
        }
        return null
    }

    private fun findRecipeNode(element: JsonElement): JsonObject? = when (element) {
        is JsonObject -> {
            if (isRecipeType(element["@type"])) {
                element
            } else {
                val graphMatch = element["@graph"]?.let(::findRecipeNode)
                if (graphMatch != null) {
                    graphMatch
                } else {
                    element.values.firstNotNullOfOrNull(::findRecipeNode)
                }
            }
        }
        is JsonArray -> element.firstNotNullOfOrNull(::findRecipeNode)
        else -> null
    }

    private fun isRecipeType(typeElement: JsonElement?): Boolean = when (typeElement) {
        is JsonPrimitive -> isRecipeTypeName(typeElement.contentOrNull)
        is JsonArray -> typeElement.any { item ->
            item is JsonPrimitive && isRecipeTypeName(item.contentOrNull)
        }
        else -> false
    }

    private fun isRecipeTypeName(value: String?): Boolean {
        val clean = value?.trim()?.lowercase() ?: return false
        return clean == "recipe" || clean.endsWith("/recipe") || clean.endsWith(":recipe")
    }

    private fun parseYield(yieldElement: JsonElement?): Double = when (yieldElement) {
        is JsonPrimitive -> {
            val direct = yieldElement.doubleOrNull
            if (direct != null && direct > 0.0) {
                direct
            } else {
                extractFirstPositiveNumber(yieldElement.contentOrNull) ?: 1.0
            }
        }
        is JsonArray -> yieldElement
            .firstNotNullOfOrNull { item ->
                if (item is JsonPrimitive) {
                    item.doubleOrNull?.takeIf { it > 0.0 }
                        ?: extractFirstPositiveNumber(item.contentOrNull)
                } else {
                    null
                }
            } ?: 1.0
        else -> 1.0
    }

    private fun extractFirstPositiveNumber(text: String?): Double? {
        if (text.isNullOrBlank()) return null
        val match = NUMBER_REGEX.find(text) ?: return null
        val parsed = match.value.replace(',', '.').toDoubleOrNull()
        return parsed?.takeIf { it > 0.0 }
    }

    private fun parseIngredients(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.mapNotNull { item ->
            extractTextValue(item).takeIf { it.isNotBlank() }
        }
        is JsonPrimitive -> element.contentOrNull
            ?.lines()
            ?.map { unescapeText(it) }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        else -> emptyList()
    }

    private fun parseInstructions(element: JsonElement?): String {
        val steps = collectInstructionSteps(element)
        return steps.joinToString("\n")
    }

    private fun collectInstructionSteps(element: JsonElement?): List<String> = when (element) {
        is JsonPrimitive -> element.contentOrNull
            ?.let(::unescapeText)
            ?.takeIf { it.isNotBlank() }
            ?.let(::listOf)
            ?: emptyList()
        is JsonArray -> element.flatMap(::collectInstructionSteps)
        is JsonObject -> {
            val sectionName = element["name"]?.let(::extractTextValue).orEmpty()
            val nested = element["itemListElement"]?.let(::collectInstructionSteps).orEmpty()
            if (nested.isNotEmpty()) {
                if (sectionName.isNotBlank()) listOf(sectionName) + nested else nested
            } else {
                val stepText = element["text"]?.let(::extractTextValue).orEmpty()
                    .ifBlank { sectionName }
                if (stepText.isNotBlank()) listOf(stepText) else emptyList()
            }
        }
        else -> emptyList()
    }

    private fun extractTextValue(element: JsonElement): String = when (element) {
        is JsonPrimitive -> unescapeText(element.contentOrNull.orEmpty())
        else -> ""
    }

    private fun unescapeText(raw: String): String =
        Jsoup.parse(raw).text().trim().replace(MULTI_WHITESPACE_REGEX, " ")

    companion object {
        private val ALLOWED_SCHEMES = setOf("http", "https")
        private val NUMBER_REGEX = Regex("\\d+(?:[.,]\\d+)?")
        private val MULTI_WHITESPACE_REGEX = Regex("[ \\t\\u00A0]+")

        /** Cria o cliente OkHttp padrão configurado para leitura de páginas web. */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
