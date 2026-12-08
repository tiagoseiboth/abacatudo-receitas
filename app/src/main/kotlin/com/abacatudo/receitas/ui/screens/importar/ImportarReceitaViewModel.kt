package com.abacatudo.receitas.ui.screens.importar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.remote.AiNutritionService
import com.abacatudo.receitas.data.remote.ConnectivityObserver
import com.abacatudo.receitas.data.remote.RecipeWebScraper
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeNutritionBreakdown
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.domain.parser.FoodCatalogEntry
import com.abacatudo.receitas.domain.parser.FoodMatcher
import com.abacatudo.receitas.domain.parser.LocalRecipeTextParser
import com.abacatudo.receitas.domain.parser.ParsedIngredientLine
import com.abacatudo.receitas.domain.parser.TextNormalizer
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/** Abas de entrada na tela de importação de receitas. */
enum class ImportTab(val labelPtBr: String) {
    LINK("Link (URL)"),
    TEXT("Texto Colado"),
}

/** Etapas do fluxo de importação: entrada inicial ou revisão obrigatória antes de salvar. */
enum class ImportStep {
    INPUT,
    REVIEW,
}

/** Alimento do catálogo local com suas medidas caseiras decodificadas. */
data class CatalogFoodOptionUiState(
    val food: FoodItemEntity,
    val householdMeasures: List<HouseholdMeasure>,
)

/** Ingrediente em revisão antes de salvar a receita importada. */
data class ImportedIngredientDraftUiState(
    val localKey: String,
    val rawLine: String,
    val foodItemId: Long?,
    val displayName: String,
    val amountInGrams: Double,
    val displayUnit: String,
    val displayQuantity: Double,
    val kcalTotal: Double,
    val proteinTotalG: Double,
    val carbsTotalG: Double,
    val fatTotalG: Double,
    val fiberTotalG: Double,
    val status: IngredientResolutionStatus,
    val foodPer100g: NutritionSummary? = null,
)

/** Estado completo da tela de Importação e Revisão Obrigatória de Receitas. */
data class ImportarReceitaUiState(
    val activeTab: ImportTab = ImportTab.LINK,
    val step: ImportStep = ImportStep.INPUT,
    val isOnline: Boolean = false,
    val urlInput: String = "",
    val pastedTextInput: String = "",
    val isLoadingUrl: Boolean = false,
    val isRefiningWithGemini: Boolean = false,
    val isSaving: Boolean = false,
    val importedSource: RecipeSource = RecipeSource.IMPORTED_TEXT,
    val importedSourceUrl: String? = null,
    val reviewTitle: String = "",
    val reviewServingsYieldText: String = "1",
    val reviewPrepInstructions: String = "",
    val reviewIngredients: List<ImportedIngredientDraftUiState> = emptyList(),
    val nutritionBreakdown: RecipeNutritionBreakdown = RecipeNutritionCalculator.calculateRecipe(emptyList(), 1.0),
    val foodSearchQuery: String = "",
    val filteredCatalogFoods: List<CatalogFoodOptionUiState> = emptyList(),
    val urlErrorMessage: String? = null,
    val suggestPasteFallback: Boolean = false,
    val validationError: String? = null,
    val feedbackMessage: String? = null,
    val savedRecipeId: Long? = null,
)

/** ViewModel para importação de receitas por URL ou texto colado com revisão obrigatória. */
class ImportarReceitaViewModel(
    private val recipeWebScraper: RecipeWebScraper,
    private val foodRepository: FoodRepository,
    private val recipeRepository: RecipeRepository,
    private val aiNutritionService: AiNutritionService,
    private val isOnlineFlow: StateFlow<Boolean>,
    private val clockProvider: () -> Long = { System.currentTimeMillis() },
    private val checkIsOnline: () -> Boolean = { isOnlineFlow.value },
) : ViewModel() {

    constructor(
        recipeWebScraper: RecipeWebScraper,
        foodRepository: FoodRepository,
        recipeRepository: RecipeRepository,
        aiNutritionService: AiNutritionService,
        connectivityObserver: ConnectivityObserver,
    ) : this(
        recipeWebScraper = recipeWebScraper,
        foodRepository = foodRepository,
        recipeRepository = recipeRepository,
        aiNutritionService = aiNutritionService,
        isOnlineFlow = connectivityObserver.isOnlineFlow,
        checkIsOnline = connectivityObserver::refresh,
    )

    private val _foodSearchQuery = MutableStateFlow("")
    private var nextKeyCounter = 1L
    private var fetchUrlJob: Job? = null
    private var parseTextJob: Job? = null
    private var refineJob: Job? = null
    private var stateGeneration: Long = 0L

    private val _uiState = MutableStateFlow(
        ImportarReceitaUiState(isOnline = isOnlineFlow.value),
    )
    val uiState: StateFlow<ImportarReceitaUiState> = _uiState.asStateFlow()

    init {
        observeCatalogAndConnectivity()
    }

    private fun observeCatalogAndConnectivity() {
        viewModelScope.launch {
            combine(
                _foodSearchQuery,
                foodRepository.observeAllFoods(),
                isOnlineFlow,
            ) { query, foods, online ->
                val filtered = foods.filter { food ->
                    FoodRepository.matchesSearchQuery(food, query)
                }.map { food ->
                    CatalogFoodOptionUiState(
                        food = food,
                        householdMeasures = foodRepository.decodeMeasures(food.householdMeasuresJson),
                    )
                }
                Triple(query, filtered, online)
            }.collectLatest { (query, filtered, online) ->
                _uiState.update { state ->
                    state.copy(
                        isOnline = online,
                        foodSearchQuery = query,
                        filteredCatalogFoods = filtered,
                    )
                }
            }
        }
    }

    fun onTabSelected(tab: ImportTab) {
        if (_uiState.value.activeTab == tab) return
        cancelPendingImportAndRefineJobs()
        _uiState.update {
            it.copy(
                activeTab = tab,
                validationError = null,
            )
        }
    }

    fun onUrlInputChange(value: String) {
        _uiState.update {
            it.copy(
                urlInput = value,
                urlErrorMessage = null,
                suggestPasteFallback = false,
                validationError = null,
            )
        }
    }

    fun onPastedTextInputChange(value: String) {
        _uiState.update {
            it.copy(
                pastedTextInput = value,
                validationError = null,
            )
        }
    }

    fun switchToPasteTabWithFallback() {
        cancelPendingImportAndRefineJobs()
        _uiState.update {
            it.copy(
                activeTab = ImportTab.TEXT,
                step = ImportStep.INPUT,
                suggestPasteFallback = false,
                validationError = null,
            )
        }
    }

    fun fetchFromUrl() {
        val url = _uiState.value.urlInput.trim()
        if (url.isEmpty()) {
            _uiState.update {
                it.copy(urlErrorMessage = "Cole o endereço (link) da receita para importar.")
            }
            return
        }

        cancelPendingImportAndRefineJobs()
        val requestGeneration = stateGeneration

        _uiState.update {
            it.copy(
                isLoadingUrl = true,
                urlErrorMessage = null,
                suggestPasteFallback = false,
                validationError = null,
            )
        }

        fetchUrlJob = viewModelScope.launch {
            when (val result = recipeWebScraper.fetchRecipeFromUrl(url)) {
                is RemoteResult.Error -> {
                    if (!isActive || stateGeneration != requestGeneration) return@launch
                    _uiState.update {
                        it.copy(
                            isLoadingUrl = false,
                            urlErrorMessage = result.messagePtBr,
                            suggestPasteFallback = true,
                        )
                    }
                }
                is RemoteResult.Success -> {
                    if (!isActive || stateGeneration != requestGeneration) return@launch
                    val content = result.data
                    val parsedIngredients: List<ParsedIngredientLine>
                    val title: String
                    val servingsYield: Double
                    val prepInstructions: String

                    if (content.ingredientLines.isNotEmpty()) {
                        val synthetic = "Ingredientes:\n" + content.ingredientLines.joinToString("\n")
                        val draft = LocalRecipeTextParser.parse(synthetic)
                        parsedIngredients = draft.ingredients
                        title = content.title.ifBlank { draft.title }
                        servingsYield = content.servingsYield.coerceAtLeast(1.0)
                        prepInstructions = content.prepInstructions.ifBlank { draft.prepInstructions }
                    } else {
                        val draft = LocalRecipeTextParser.parse(content.rawReadableText)
                        parsedIngredients = draft.ingredients
                        title = draft.title.ifBlank { content.title }
                        servingsYield = if (draft.servingsYield > 1.0) {
                            draft.servingsYield
                        } else {
                            content.servingsYield.coerceAtLeast(1.0)
                        }
                        prepInstructions = draft.prepInstructions.ifBlank { content.prepInstructions }
                    }

                    if (parsedIngredients.isEmpty()) {
                        _uiState.update { state ->
                            state.copy(
                                isLoadingUrl = false,
                                pastedTextInput = state.pastedTextInput.ifBlank { content.rawReadableText },
                                urlErrorMessage = "Não encontramos uma lista clara de ingredientes neste link. Você pode colar ou ajustar o texto na aba Texto Colado.",
                                suggestPasteFallback = true,
                            )
                        }
                    } else {
                        enterReviewStep(
                            expectedGeneration = requestGeneration,
                            title = title,
                            servingsYield = servingsYield,
                            prepInstructions = prepInstructions,
                            parsedLines = parsedIngredients,
                            source = RecipeSource.IMPORTED_URL,
                            sourceUrl = url,
                        )
                    }
                }
            }
        }
    }

    fun parsePastedText() {
        val rawText = _uiState.value.pastedTextInput
        if (rawText.isBlank()) {
            _uiState.update {
                it.copy(validationError = "Cole o texto da receita antes de analisar.")
            }
            return
        }

        val draft = LocalRecipeTextParser.parse(rawText)
        if (draft.ingredients.isEmpty()) {
            _uiState.update {
                it.copy(
                    validationError = "Não foi possível identificar ingredientes no texto. Inclua linhas com quantidades ou um cabeçalho \"Ingredientes:\".",
                )
            }
            return
        }

        cancelPendingImportAndRefineJobs()
        val requestGeneration = stateGeneration

        parseTextJob = viewModelScope.launch {
            enterReviewStep(
                expectedGeneration = requestGeneration,
                title = draft.title,
                servingsYield = draft.servingsYield,
                prepInstructions = draft.prepInstructions,
                parsedLines = draft.ingredients,
                source = RecipeSource.IMPORTED_TEXT,
                sourceUrl = null,
            )
        }
    }

    private suspend fun enterReviewStep(
        expectedGeneration: Long,
        title: String,
        servingsYield: Double,
        prepInstructions: String,
        parsedLines: List<ParsedIngredientLine>,
        source: RecipeSource,
        sourceUrl: String?,
    ) {
        val allFoods = foodRepository.getAllFoods()
        if (stateGeneration != expectedGeneration) return
        val foodsById = allFoods.associateBy { it.id }
        val catalogEntries = allFoods.map { entity ->
            FoodCatalogEntry(
                id = entity.id,
                name = entity.name,
                normalizedName = entity.normalizedName,
                householdMeasures = foodRepository.decodeMeasures(entity.householdMeasuresJson),
            )
        }

        val matchedDrafts = parsedLines.map { line ->
            val match = FoodMatcher.match(line, catalogEntries)
            val matchedFood = match.foodId?.let { foodsById[it] }
            if (matchedFood != null) {
                val foodPer100g = NutritionSummary(
                    kcal = matchedFood.kcalPer100g,
                    proteinG = matchedFood.proteinPer100g,
                    carbsG = matchedFood.carbsPer100g,
                    fatG = matchedFood.fatPer100g,
                    fiberG = matchedFood.fiberPer100g,
                )
                val macros = RecipeNutritionCalculator.calculateIngredient(foodPer100g, match.amountInGrams)
                ImportedIngredientDraftUiState(
                    localKey = nextLocalKey(),
                    rawLine = line.rawLine,
                    foodItemId = matchedFood.id,
                    displayName = matchedFood.name,
                    amountInGrams = match.amountInGrams,
                    displayUnit = line.unit.ifBlank { "g" },
                    displayQuantity = if (line.quantity > 0.0) line.quantity else match.amountInGrams,
                    kcalTotal = macros.kcal,
                    proteinTotalG = macros.proteinG,
                    carbsTotalG = macros.carbsG,
                    fatTotalG = macros.fatG,
                    fiberTotalG = macros.fiberG,
                    status = if (matchedFood.isCustom) {
                        IngredientResolutionStatus.CUSTOM_FOOD
                    } else {
                        IngredientResolutionStatus.MATCHED_TACO
                    },
                    foodPer100g = foodPer100g,
                )
            } else {
                ImportedIngredientDraftUiState(
                    localKey = nextLocalKey(),
                    rawLine = line.rawLine,
                    foodItemId = null,
                    displayName = line.ingredientName.ifBlank { line.rawLine },
                    amountInGrams = 0.0,
                    displayUnit = line.unit.ifBlank { "g" },
                    displayQuantity = line.quantity,
                    kcalTotal = 0.0,
                    proteinTotalG = 0.0,
                    carbsTotalG = 0.0,
                    fatTotalG = 0.0,
                    fiberTotalG = 0.0,
                    status = IngredientResolutionStatus.UNRESOLVED,
                    foodPer100g = null,
                )
            }
        }

        val servingsText = formatQuantity(servingsYield.coerceAtLeast(1.0))
        _uiState.update { state ->
            state.copy(
                isLoadingUrl = false,
                step = ImportStep.REVIEW,
                importedSource = source,
                importedSourceUrl = sourceUrl,
                reviewTitle = title,
                reviewServingsYieldText = servingsText,
                reviewPrepInstructions = prepInstructions,
                reviewIngredients = matchedDrafts,
                nutritionBreakdown = calculateBreakdown(matchedDrafts, servingsText),
                urlErrorMessage = null,
                suggestPasteFallback = false,
                validationError = null,
            )
        }
    }

    fun backToInput() {
        cancelPendingImportAndRefineJobs()
        _uiState.update {
            it.copy(
                step = ImportStep.INPUT,
                validationError = null,
            )
        }
    }

    fun onReviewTitleChange(value: String) {
        _uiState.update { it.copy(reviewTitle = value, validationError = null) }
    }

    fun onReviewServingsYieldChange(value: String) {
        _uiState.update { state ->
            state.copy(
                reviewServingsYieldText = value,
                nutritionBreakdown = calculateBreakdown(state.reviewIngredients, value),
                validationError = null,
            )
        }
    }

    fun onReviewPrepInstructionsChange(value: String) {
        _uiState.update { it.copy(reviewPrepInstructions = value) }
    }

    fun onFoodSearchQueryChange(query: String) {
        _foodSearchQuery.value = query
    }

    fun replaceIngredientFood(
        localKey: String,
        food: FoodItemEntity,
    ) {
        cancelPendingRefine()
        val foodPer100g = NutritionSummary(
            kcal = food.kcalPer100g,
            proteinG = food.proteinPer100g,
            carbsG = food.carbsPer100g,
            fatG = food.fatPer100g,
            fiberG = food.fiberPer100g,
        )
        _uiState.update { state ->
            val updated = state.reviewIngredients.map { item ->
                if (item.localKey != localKey) {
                    item
                } else {
                    val targetGrams = if (item.amountInGrams > 0.0) item.amountInGrams else 100.0
                    val macros = RecipeNutritionCalculator.calculateIngredient(foodPer100g, targetGrams)
                    item.copy(
                        foodItemId = food.id,
                        displayName = food.name,
                        amountInGrams = targetGrams,
                        displayUnit = if (item.amountInGrams > 0.0) item.displayUnit else "g",
                        displayQuantity = if (item.amountInGrams > 0.0) item.displayQuantity else targetGrams,
                        kcalTotal = macros.kcal,
                        proteinTotalG = macros.proteinG,
                        carbsTotalG = macros.carbsG,
                        fatTotalG = macros.fatG,
                        fiberTotalG = macros.fiberG,
                        status = if (food.isCustom) {
                            IngredientResolutionStatus.CUSTOM_FOOD
                        } else {
                            IngredientResolutionStatus.MATCHED_TACO
                        },
                        foodPer100g = foodPer100g,
                    )
                }
            }
            state.copy(
                reviewIngredients = updated,
                nutritionBreakdown = calculateBreakdown(updated, state.reviewServingsYieldText),
                validationError = null,
            )
        }
    }

    fun updateIngredientGrams(
        localKey: String,
        grams: Double,
    ): Boolean {
        if (!grams.isFinite() || grams <= 0.0) {
            _uiState.update {
                it.copy(validationError = "Informe uma quantidade em gramas maior que zero.")
            }
            return false
        }

        cancelPendingRefine()
        _uiState.update { state ->
            val updated = state.reviewIngredients.map { item ->
                if (item.localKey != localKey) {
                    item
                } else {
                    val newMacros = if (item.foodPer100g != null) {
                        RecipeNutritionCalculator.calculateIngredient(item.foodPer100g, grams)
                    } else if (item.amountInGrams > 0.0) {
                        val ratio = grams / item.amountInGrams
                        NutritionSummary(
                            kcal = item.kcalTotal * ratio,
                            proteinG = item.proteinTotalG * ratio,
                            carbsG = item.carbsTotalG * ratio,
                            fatG = item.fatTotalG * ratio,
                            fiberG = item.fiberTotalG * ratio,
                        )
                    } else {
                        NutritionSummary(
                            kcal = item.kcalTotal,
                            proteinG = item.proteinTotalG,
                            carbsG = item.carbsTotalG,
                            fatG = item.fatTotalG,
                            fiberG = item.fiberTotalG,
                        )
                    }
                    item.copy(
                        amountInGrams = grams,
                        displayUnit = "g",
                        displayQuantity = grams,
                        kcalTotal = newMacros.kcal,
                        proteinTotalG = newMacros.proteinG,
                        carbsTotalG = newMacros.carbsG,
                        fatTotalG = newMacros.fatG,
                        fiberTotalG = newMacros.fiberG,
                    )
                }
            }
            state.copy(
                reviewIngredients = updated,
                nutritionBreakdown = calculateBreakdown(updated, state.reviewServingsYieldText),
                validationError = null,
            )
        }
        return true
    }

    fun removeIngredient(localKey: String) {
        cancelPendingRefine()
        _uiState.update { state ->
            val updated = state.reviewIngredients.filterNot { it.localKey == localKey }
            state.copy(
                reviewIngredients = updated,
                nutritionBreakdown = calculateBreakdown(updated, state.reviewServingsYieldText),
                validationError = null,
            )
        }
    }

    fun refineWithGemini() {
        val current = _uiState.value
        if (!checkIsOnline()) {
            _uiState.update {
                it.copy(
                    validationError = "Sem conexão com a internet. Ajuste os ingredientes manualmente usando o catálogo local.",
                )
            }
            return
        }

        val targets = current.reviewIngredients.filter {
            it.status == IngredientResolutionStatus.UNRESOLVED || it.amountInGrams <= 0.0
        }
        if (targets.isEmpty()) {
            _uiState.update {
                it.copy(feedbackMessage = "Todos os ingredientes já estão resolvidos na base local.")
            }
            return
        }

        cancelPendingRefine()
        val refineGeneration = stateGeneration

        _uiState.update {
            it.copy(
                isRefiningWithGemini = true,
                validationError = null,
                feedbackMessage = null,
            )
        }

        refineJob = viewModelScope.launch {
            val result = aiNutritionService.refineImportedIngredients(
                title = current.reviewTitle.ifBlank { "Receita importada" },
                rawIngredients = targets.map { it.rawLine },
            )
            if (!isActive || stateGeneration != refineGeneration || _uiState.value.step != ImportStep.REVIEW) {
                return@launch
            }
            when (result) {
                is RemoteResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isRefiningWithGemini = false,
                            validationError = result.messagePtBr,
                        )
                    }
                }
                is RemoteResult.Success -> {
                    val refinedByRaw = result.data.associateBy { TextNormalizer.normalize(it.rawLine) }
                    val targetKeys = targets.map { it.localKey }

                    _uiState.update { state ->
                        var positionalIndex = 0
                        val updated = state.reviewIngredients.map { item ->
                            if (item.localKey !in targetKeys) {
                                item
                            } else {
                                val refined = refinedByRaw[TextNormalizer.normalize(item.rawLine)]
                                    ?: result.data.getOrNull(positionalIndex)
                                positionalIndex++
                                if (refined != null) {
                                    val safeGrams = refined.amountInGrams.coerceAtLeast(1.0)
                                    item.copy(
                                        foodItemId = null,
                                        displayName = refined.name.ifBlank { item.displayName },
                                        amountInGrams = safeGrams,
                                        displayUnit = refined.displayUnit.ifBlank { "g" },
                                        displayQuantity = if (refined.displayQuantity > 0.0) {
                                            refined.displayQuantity
                                        } else {
                                            safeGrams
                                        },
                                        kcalTotal = refined.kcal.coerceAtLeast(0.0),
                                        proteinTotalG = refined.proteinG.coerceAtLeast(0.0),
                                        carbsTotalG = refined.carbsG.coerceAtLeast(0.0),
                                        fatTotalG = refined.fatG.coerceAtLeast(0.0),
                                        fiberTotalG = refined.fiberG.coerceAtLeast(0.0),
                                        status = IngredientResolutionStatus.GEMINI_ESTIMATED,
                                        foodPer100g = null,
                                    )
                                } else {
                                    item
                                }
                            }
                        }
                        state.copy(
                            isRefiningWithGemini = false,
                            reviewIngredients = updated,
                            nutritionBreakdown = calculateBreakdown(updated, state.reviewServingsYieldText),
                            feedbackMessage = "Ingredientes estimados pelo Gemini. Revise os valores antes de salvar.",
                        )
                    }
                }
            }
        }
    }

    fun saveImportedRecipe(): Boolean {
        val current = _uiState.value
        if (current.step != ImportStep.REVIEW) {
            _uiState.update {
                it.copy(validationError = "Analise a receita e revise os ingredientes antes de salvar.")
            }
            return false
        }

        val cleanTitle = current.reviewTitle.trim()
        if (cleanTitle.isEmpty()) {
            _uiState.update {
                it.copy(validationError = "Informe o título da receita antes de salvar.")
            }
            return false
        }

        val parsedYield = parsePositiveDecimal(current.reviewServingsYieldText)
        if (parsedYield == null) {
            _uiState.update {
                it.copy(validationError = "Informe um rendimento em porções maior que zero.")
            }
            return false
        }

        if (current.reviewIngredients.isEmpty()) {
            _uiState.update {
                it.copy(validationError = "A receita precisa ter pelo menos 1 ingrediente.")
            }
            return false
        }

        if (current.reviewIngredients.any { it.status == IngredientResolutionStatus.UNRESOLVED }) {
            _uiState.update {
                it.copy(
                    validationError = "Resolva ou remova os ingredientes não identificados antes de salvar.",
                )
            }
            return false
        }

        if (current.reviewIngredients.any { it.amountInGrams <= 0.0 }) {
            _uiState.update {
                it.copy(
                    validationError = "Ajuste a quantidade em gramas (> 0) de todos os ingredientes antes de salvar.",
                )
            }
            return false
        }

        _uiState.update { it.copy(isSaving = true, validationError = null) }
        viewModelScope.launch {
            val now = clockProvider()
            val recipe = RecipeEntity(
                title = cleanTitle,
                normalizedTitle = TextNormalizer.normalize(cleanTitle),
                servingsYield = parsedYield,
                prepInstructions = current.reviewPrepInstructions.trim(),
                source = current.importedSource,
                sourceUrl = current.importedSourceUrl,
                isInLibrary = true,
                isFavorite = false,
                createdAt = now,
                updatedAt = now,
            )
            val entities = current.reviewIngredients.map { item ->
                RecipeIngredientEntity(
                    recipeId = 0L,
                    foodItemId = item.foodItemId,
                    displayName = item.displayName.trim(),
                    amountInGrams = item.amountInGrams,
                    displayUnit = item.displayUnit,
                    displayQuantity = item.displayQuantity,
                    kcalTotal = item.kcalTotal,
                    proteinTotalG = item.proteinTotalG,
                    carbsTotalG = item.carbsTotalG,
                    fatTotalG = item.fatTotalG,
                    fiberTotalG = item.fiberTotalG,
                    resolutionStatus = item.status,
                )
            }
            val savedId = recipeRepository.saveRecipe(recipe, entities)
            _uiState.update {
                it.copy(
                    isSaving = false,
                    savedRecipeId = savedId,
                    feedbackMessage = "Receita importada e salva na biblioteca!",
                )
            }
        }
        return true
    }

    fun clearMessages() {
        _uiState.update { it.copy(feedbackMessage = null, validationError = null) }
    }

    private fun cancelPendingImportAndRefineJobs() {
        stateGeneration++
        fetchUrlJob?.cancel()
        fetchUrlJob = null
        parseTextJob?.cancel()
        parseTextJob = null
        refineJob?.cancel()
        refineJob = null
        _uiState.update {
            it.copy(
                isLoadingUrl = false,
                isRefiningWithGemini = false,
            )
        }
    }

    private fun cancelPendingRefine() {
        stateGeneration++
        refineJob?.cancel()
        refineJob = null
        if (_uiState.value.isRefiningWithGemini) {
            _uiState.update { it.copy(isRefiningWithGemini = false) }
        }
    }

    private fun nextLocalKey(): String = "imp_${nextKeyCounter++}"

    private fun parsePositiveDecimal(raw: String): Double? {
        val value = raw.trim().replace(',', '.').toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() && it > 0.0 }
    }

    private fun calculateBreakdown(
        ingredients: List<ImportedIngredientDraftUiState>,
        servingsYieldText: String,
    ): RecipeNutritionBreakdown {
        val servings = parsePositiveDecimal(servingsYieldText) ?: 1.0
        return RecipeNutritionCalculator.calculateRecipe(
            ingredients = ingredients.map {
                NutritionSummary(
                    kcal = it.kcalTotal,
                    proteinG = it.proteinTotalG,
                    carbsG = it.carbsTotalG,
                    fatG = it.fatTotalG,
                    fiberG = it.fiberTotalG,
                )
            },
            servingsYield = servings,
        )
    }

    private fun formatQuantity(value: Double): String {
        val roundedInt = value.toInt()
        return if (kotlin.math.abs(value - roundedInt) < 0.001) {
            roundedInt.toString()
        } else {
            String.format(Locale.forLanguageTag("pt-BR"), "%.1f", value)
        }
    }
}
