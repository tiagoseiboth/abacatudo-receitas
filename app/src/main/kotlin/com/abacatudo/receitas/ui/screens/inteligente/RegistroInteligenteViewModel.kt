package com.abacatudo.receitas.ui.screens.inteligente

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.remote.AiDetectedFoodItem
import com.abacatudo.receitas.data.remote.AiNutritionService
import com.abacatudo.receitas.data.remote.ConnectivityObserver
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.DetectionConfidence
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.SmartEntryMode
import com.abacatudo.receitas.domain.parser.FoodCatalogEntry
import com.abacatudo.receitas.domain.parser.NaturalMealTextParser
import com.abacatudo.receitas.domain.parser.TextNormalizer
import com.abacatudo.receitas.ui.screens.hoje.HojeViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Origem nutricional de cada item na lista de revisão do registro inteligente. */
enum class SmartItemOrigin(val labelPtBr: String) {
    TACO_LOCAL("TACO local"),
    AI_ESTIMATED("Estimado por IA"),
    UNRESOLVED("Não encontrado"),
}

/** Item revisável (marcar, ajustar gramas, trocar por item TACO, remover) antes do lançamento. */
data class SmartReviewItem(
    val id: Long,
    val name: String,
    val foodItemId: Long?,
    val amountInGrams: Double,
    val displayUnit: String,
    val displayQuantity: Double,
    val per100g: NutritionSummary,
    val nutrition: NutritionSummary,
    val origin: SmartItemOrigin,
    val confidence: DetectionConfidence? = null,
    val isSelected: Boolean = true,
)

/** Estado do hub unificado de Registro Inteligente (foto do prato e frase/voz). */
data class RegistroInteligenteUiState(
    val date: String,
    val dateLabel: String,
    val selectedMealType: MealType,
    val activeMode: SmartEntryMode,
    val isOnline: Boolean,
    val naturalText: String = "",
    val photoHint: String = "",
    val hasPhotoPreview: Boolean = false,
    val mealSummary: String = "",
    val isAnalyzing: Boolean = false,
    val isLogging: Boolean = false,
    val reviewItems: List<SmartReviewItem> = emptyList(),
    val swapSearchQuery: String = "",
    val swapFoodResults: List<FoodItemEntity> = emptyList(),
    val errorMessage: String? = null,
    val feedbackMessage: String? = null,
    val didLogSuccessfully: Boolean = false,
) {
    val selectedCount: Int
        get() = reviewItems.count { it.isSelected && it.amountInGrams > 0.0 }

    val selectedTotalNutrition: NutritionSummary
        get() = reviewItems
            .filter { it.isSelected }
            .fold(NutritionSummary.ZERO) { acc, item ->
                NutritionSummary(
                    kcal = acc.kcal + item.nutrition.kcal,
                    proteinG = acc.proteinG + item.nutrition.proteinG,
                    carbsG = acc.carbsG + item.nutrition.carbsG,
                    fatG = acc.fatG + item.nutrition.fatG,
                    fiberG = acc.fiberG + item.nutrition.fiberG,
                )
            }
}

/** ViewModel do hub RegistroInteligente: parser offline em pt-BR, visão e texto via Gemini. */
class RegistroInteligenteViewModel(
    val date: String,
    initialMealType: MealType,
    initialMode: SmartEntryMode = SmartEntryMode.PLATE_PHOTO,
    private val foodRepository: FoodRepository,
    private val diaryRepository: DiaryRepository,
    private val aiNutritionService: AiNutritionService,
    private val isOnlineFlow: StateFlow<Boolean>,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val checkIsOnline: () -> Boolean = { isOnlineFlow.value },
) : ViewModel() {

    constructor(
        date: String,
        initialMealType: MealType,
        initialMode: SmartEntryMode,
        foodRepository: FoodRepository,
        diaryRepository: DiaryRepository,
        aiNutritionService: AiNutritionService,
        connectivityObserver: ConnectivityObserver,
    ) : this(
        date = date,
        initialMealType = initialMealType,
        initialMode = initialMode,
        foodRepository = foodRepository,
        diaryRepository = diaryRepository,
        aiNutritionService = aiNutritionService,
        isOnlineFlow = connectivityObserver.isOnlineFlow,
        checkIsOnline = connectivityObserver::refresh,
    )

    private var nextReviewItemId = 1L
    private var cachedFoods: List<FoodItemEntity> = emptyList()

    private val _uiState = MutableStateFlow(
        RegistroInteligenteUiState(
            date = date,
            dateLabel = runCatching {
                HojeViewModel.formatDateHeader(LocalDate.parse(date), todayProvider())
            }.getOrDefault(date),
            selectedMealType = initialMealType,
            activeMode = initialMode,
            isOnline = isOnlineFlow.value,
        ),
    )
    val uiState: StateFlow<RegistroInteligenteUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            isOnlineFlow.collectLatest { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
        viewModelScope.launch {
            foodRepository.observeAllFoods().collectLatest { foods ->
                cachedFoods = foods
                val filtered = filterFoodsForSwap(foods, _uiState.value.swapSearchQuery)
                _uiState.update { it.copy(swapFoodResults = filtered) }
            }
        }
    }

    fun setMode(mode: SmartEntryMode) {
        _uiState.update { it.copy(activeMode = mode, errorMessage = null) }
    }

    fun setMealType(mealType: MealType) {
        _uiState.update { it.copy(selectedMealType = mealType) }
    }

    fun onNaturalTextChange(text: String) {
        _uiState.update { it.copy(naturalText = text, errorMessage = null) }
    }

    fun onPhotoHintChange(hint: String) {
        _uiState.update { it.copy(photoHint = hint) }
    }

    fun appendVoiceTranscript(transcript: String) {
        val clean = transcript.trim()
        if (clean.isEmpty()) return
        _uiState.update { state ->
            val updatedText = if (state.naturalText.isBlank()) {
                clean
            } else {
                "${state.naturalText.trimEnd()}, $clean"
            }
            state.copy(naturalText = updatedText, errorMessage = null)
        }
        analyzeTextOffline()
    }

    fun analyzeTextOffline() {
        val rawText = _uiState.value.naturalText.trim()
        if (rawText.isEmpty()) {
            _uiState.update {
                it.copy(errorMessage = "Digite ou fale o que você comeu para analisar.")
            }
            return
        }

        _uiState.update { it.copy(isAnalyzing = true, errorMessage = null, mealSummary = "") }
        viewModelScope.launch {
            val allFoods = foodRepository.getAllFoods()
            val foodsById = allFoods.associateBy { it.id }
            val catalog = allFoods.map { food ->
                FoodCatalogEntry(
                    id = food.id,
                    name = food.name,
                    normalizedName = food.normalizedName,
                    householdMeasures = foodRepository.decodeMeasures(food.householdMeasuresJson),
                )
            }

            val parsedItems = NaturalMealTextParser.parse(rawText, catalog)
            val mapped = parsedItems.map { matched ->
                val food = matched.foodId?.let { foodsById[it] }
                if (food != null) {
                    val grams = matched.amountInGrams.coerceAtLeast(1.0)
                    val per100g = NutritionSummary(
                        kcal = food.kcalPer100g,
                        proteinG = food.proteinPer100g,
                        carbsG = food.carbsPer100g,
                        fatG = food.fatPer100g,
                        fiberG = food.fiberPer100g,
                    )
                    val nutrition = RecipeNutritionCalculator.calculateIngredient(per100g, grams)
                    SmartReviewItem(
                        id = nextReviewItemId++,
                        name = food.name,
                        foodItemId = food.id,
                        amountInGrams = grams,
                        displayUnit = matched.parsed.unit.ifBlank { "g" },
                        displayQuantity = if (matched.parsed.quantity > 0.0) matched.parsed.quantity else grams,
                        per100g = per100g,
                        nutrition = nutrition,
                        origin = SmartItemOrigin.TACO_LOCAL,
                        confidence = null,
                        isSelected = true,
                    )
                } else {
                    val fallbackName = matched.parsed.ingredientName.ifBlank { matched.parsed.rawLine }
                    SmartReviewItem(
                        id = nextReviewItemId++,
                        name = fallbackName,
                        foodItemId = null,
                        amountInGrams = matched.amountInGrams.coerceAtLeast(100.0),
                        displayUnit = matched.parsed.unit.ifBlank { "g" },
                        displayQuantity = if (matched.parsed.quantity > 0.0) matched.parsed.quantity else 100.0,
                        per100g = NutritionSummary.ZERO,
                        nutrition = NutritionSummary.ZERO,
                        origin = SmartItemOrigin.UNRESOLVED,
                        confidence = null,
                        isSelected = false,
                    )
                }
            }

            _uiState.update { state ->
                state.copy(
                    isAnalyzing = false,
                    reviewItems = mapped,
                    errorMessage = if (mapped.isEmpty()) {
                        "Não foi possível identificar itens nessa descrição."
                    } else {
                        null
                    },
                )
            }
        }
    }

    fun refineTextWithGemini() {
        val rawText = _uiState.value.naturalText.trim()
        if (rawText.isEmpty()) {
            _uiState.update {
                it.copy(errorMessage = "Digite ou fale o que você comeu antes de refinar com o Gemini.")
            }
            return
        }
        if (!checkIsOnline()) {
            _uiState.update {
                it.copy(
                    errorMessage = "Sem conexão com a internet. Use \"Analisar offline (TACO)\" ou tente novamente online.",
                )
            }
            return
        }

        _uiState.update { it.copy(isAnalyzing = true, errorMessage = null) }
        viewModelScope.launch {
            when (
                val result = aiNutritionService.parseNaturalMealText(
                    text = rawText,
                    mealType = _uiState.value.selectedMealType,
                )
            ) {
                is RemoteResult.Success -> {
                    val items = mapAiItems(result.data)
                    _uiState.update { state ->
                        state.copy(
                            isAnalyzing = false,
                            reviewItems = items,
                            errorMessage = if (items.isEmpty()) {
                                "O Gemini não identificou alimentos nessa frase."
                            } else {
                                null
                            },
                        )
                    }
                }
                is RemoteResult.Error -> {
                    _uiState.update {
                        it.copy(isAnalyzing = false, errorMessage = result.messagePtBr)
                    }
                }
            }
        }
    }

    fun analyzePlatePhoto(imageBytes: ByteArray) {
        if (imageBytes.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Imagem vazia ou inválida.") }
            return
        }
        if (!checkIsOnline()) {
            _uiState.update {
                it.copy(
                    errorMessage = "Sem conexão com a internet para analisar a foto com o Gemini.",
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                hasPhotoPreview = true,
                isAnalyzing = true,
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            val state = _uiState.value
            when (
                val result = aiNutritionService.analyzePlatePhoto(
                    imageBytes = imageBytes,
                    mealType = state.selectedMealType,
                    hint = state.photoHint.trim().ifBlank { null },
                )
            ) {
                is RemoteResult.Success -> {
                    val items = mapAiItems(result.data.items)
                    _uiState.update { prev ->
                        prev.copy(
                            isAnalyzing = false,
                            mealSummary = result.data.mealSummary.trim(),
                            reviewItems = items,
                            errorMessage = if (items.isEmpty()) {
                                "Nenhum alimento foi identificado na foto. Tente outra foto ou adicione uma dica."
                            } else {
                                null
                            },
                        )
                    }
                }
                is RemoteResult.Error -> {
                    _uiState.update {
                        it.copy(isAnalyzing = false, errorMessage = result.messagePtBr)
                    }
                }
            }
        }
    }

    fun reportMediaError(message: String) {
        _uiState.update { it.copy(isAnalyzing = false, errorMessage = message) }
    }

    fun toggleItemSelected(itemId: Long) {
        _uiState.update { state ->
            state.copy(
                reviewItems = state.reviewItems.map { item ->
                    if (item.id == itemId) item.copy(isSelected = !item.isSelected) else item
                },
            )
        }
    }

    fun updateItemGrams(itemId: Long, newGrams: Double): Boolean {
        if (!newGrams.isFinite() || newGrams <= 0.0) {
            _uiState.update { it.copy(errorMessage = "Informe uma quantidade em gramas maior que zero.") }
            return false
        }
        _uiState.update { state ->
            state.copy(
                errorMessage = null,
                reviewItems = state.reviewItems.map { item ->
                    if (item.id == itemId) {
                        val updatedNutrition = RecipeNutritionCalculator.calculateIngredient(
                            foodPer100g = item.per100g,
                            amountInGrams = newGrams,
                        )
                        item.copy(
                            amountInGrams = newGrams,
                            displayUnit = "g",
                            displayQuantity = newGrams,
                            nutrition = updatedNutrition,
                        )
                    } else {
                        item
                    }
                },
            )
        }
        return true
    }

    fun swapItemWithFood(itemId: Long, food: FoodItemEntity) {
        val per100g = NutritionSummary(
            kcal = food.kcalPer100g,
            proteinG = food.proteinPer100g,
            carbsG = food.carbsPer100g,
            fatG = food.fatPer100g,
            fiberG = food.fiberPer100g,
        )
        _uiState.update { state ->
            state.copy(
                errorMessage = null,
                reviewItems = state.reviewItems.map { item ->
                    if (item.id == itemId) {
                        val grams = item.amountInGrams.takeIf { it > 0.0 } ?: 100.0
                        item.copy(
                            name = food.name,
                            foodItemId = food.id,
                            amountInGrams = grams,
                            displayUnit = "g",
                            displayQuantity = grams,
                            per100g = per100g,
                            nutrition = RecipeNutritionCalculator.calculateIngredient(per100g, grams),
                            origin = SmartItemOrigin.TACO_LOCAL,
                            confidence = null,
                            isSelected = true,
                        )
                    } else {
                        item
                    }
                },
            )
        }
    }

    fun removeItem(itemId: Long) {
        _uiState.update { state ->
            state.copy(reviewItems = state.reviewItems.filterNot { it.id == itemId })
        }
    }

    fun onSwapSearchQueryChange(query: String) {
        _uiState.update { state ->
            state.copy(
                swapSearchQuery = query,
                swapFoodResults = filterFoodsForSwap(cachedFoods, query),
            )
        }
    }

    fun confirmAndLogAll() {
        val state = _uiState.value
        if (state.isLogging) return
        val selected = state.reviewItems.filter { it.isSelected && it.amountInGrams > 0.0 }
        if (selected.isEmpty()) {
            _uiState.update {
                it.copy(errorMessage = "Selecione ao menos um item válido para registrar.")
            }
            return
        }

        _uiState.update { it.copy(isLogging = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                selected.forEachIndexed { index, item ->
                    val ts = System.currentTimeMillis() + index
                    if (item.foodItemId != null && item.origin == SmartItemOrigin.TACO_LOCAL) {
                        diaryRepository.logFood(
                            date = date,
                            mealType = state.selectedMealType,
                            foodItemId = item.foodItemId,
                            amountInGrams = item.amountInGrams,
                            displayUnit = item.displayUnit,
                            displayQuantity = item.displayQuantity,
                            loggedAt = ts,
                        )
                    } else {
                        diaryRepository.logDirectSnapshot(
                            date = date,
                            mealType = state.selectedMealType,
                            title = item.name,
                            nutrition = item.nutrition,
                            amountInGrams = item.amountInGrams,
                            displayUnit = item.displayUnit,
                            displayQuantity = item.displayQuantity,
                            foodItemId = item.foodItemId,
                            loggedAt = ts,
                        )
                    }
                }
                _uiState.update {
                    it.copy(
                        isLogging = false,
                        didLogSuccessfully = true,
                        feedbackMessage = "${selected.size} item(ns) registrado(s) em ${state.selectedMealType.labelPtBr}!",
                    )
                }
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isLogging = false,
                        errorMessage = err.message ?: "Não foi possível registrar os itens.",
                    )
                }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, feedbackMessage = null) }
    }

    private fun mapAiItems(aiItems: List<AiDetectedFoodItem>): List<SmartReviewItem> =
        aiItems.map { item ->
            val grams = item.amountInGrams.coerceAtLeast(1.0)
            val per100g = NutritionSummary(
                kcal = (item.kcal.coerceAtLeast(0.0) * 100.0) / grams,
                proteinG = (item.proteinG.coerceAtLeast(0.0) * 100.0) / grams,
                carbsG = (item.carbsG.coerceAtLeast(0.0) * 100.0) / grams,
                fatG = (item.fatG.coerceAtLeast(0.0) * 100.0) / grams,
                fiberG = (item.fiberG.coerceAtLeast(0.0) * 100.0) / grams,
            )
            val nutrition = NutritionSummary(
                kcal = item.kcal.coerceAtLeast(0.0),
                proteinG = item.proteinG.coerceAtLeast(0.0),
                carbsG = item.carbsG.coerceAtLeast(0.0),
                fatG = item.fatG.coerceAtLeast(0.0),
                fiberG = item.fiberG.coerceAtLeast(0.0),
            )
            SmartReviewItem(
                id = nextReviewItemId++,
                name = item.name.trim(),
                foodItemId = null,
                amountInGrams = grams,
                displayUnit = item.displayUnit.ifBlank { "g" },
                displayQuantity = if (item.displayQuantity > 0.0) item.displayQuantity else grams,
                per100g = per100g,
                nutrition = nutrition,
                origin = SmartItemOrigin.AI_ESTIMATED,
                confidence = DetectionConfidence.fromCodeOrDefault(item.confidence),
                isSelected = true,
            )
        }

    private fun filterFoodsForSwap(
        foods: List<FoodItemEntity>,
        query: String,
    ): List<FoodItemEntity> {
        val filtered = foods.filter { food ->
            FoodRepository.matchesSearchQuery(food, query)
        }
        return filtered.take(40)
    }
}
