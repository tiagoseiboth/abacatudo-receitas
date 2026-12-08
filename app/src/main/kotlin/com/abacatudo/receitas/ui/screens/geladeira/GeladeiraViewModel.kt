package com.abacatudo.receitas.ui.screens.geladeira

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.remote.AiNutritionService
import com.abacatudo.receitas.data.remote.AiRecipeCandidate
import com.abacatudo.receitas.data.remote.ConnectivityObserver
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeNutritionBreakdown
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.domain.parser.TextNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Receita sugerida a partir dos ingredientes da geladeira com cálculo nutricional pronto. */
data class FridgeRecipeUiItem(
    val candidate: AiRecipeCandidate,
    val breakdown: RecipeNutritionBreakdown,
)

/** Estado da tela Geladeira (gerar receitas a partir de ingredientes/foto via Gemini). */
data class GeladeiraUiState(
    val ingredientsText: String = "",
    val hasAttachedPhoto: Boolean = false,
    val isOnline: Boolean = false,
    val isGenerating: Boolean = false,
    val suggestions: List<FridgeRecipeUiItem> = emptyList(),
    val savedRecipeIds: Map<Int, Long> = emptyMap(),
    val savingIndices: Set<Int> = emptySet(),
    val errorMessage: String? = null,
    val feedbackMessage: String? = null,
)

/** ViewModel da tela Geladeira: combina lista de ingredientes e/ou foto para sugerir receitas via Gemini. */
class GeladeiraViewModel(
    private val recipeRepository: RecipeRepository,
    private val diaryRepository: DiaryRepository,
    private val aiNutritionService: AiNutritionService,
    private val isOnlineFlow: StateFlow<Boolean>,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val clockProvider: () -> Long = { System.currentTimeMillis() },
    private val checkIsOnline: () -> Boolean = { isOnlineFlow.value },
) : ViewModel() {

    constructor(
        recipeRepository: RecipeRepository,
        diaryRepository: DiaryRepository,
        aiNutritionService: AiNutritionService,
        connectivityObserver: ConnectivityObserver,
    ) : this(
        recipeRepository = recipeRepository,
        diaryRepository = diaryRepository,
        aiNutritionService = aiNutritionService,
        isOnlineFlow = connectivityObserver.isOnlineFlow,
        checkIsOnline = connectivityObserver::refresh,
    )

    private var attachedPhotoBytes: ByteArray? = null

    private val _uiState = MutableStateFlow(
        GeladeiraUiState(isOnline = isOnlineFlow.value),
    )
    val uiState: StateFlow<GeladeiraUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            isOnlineFlow.collectLatest { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
    }

    fun onIngredientsTextChange(text: String) {
        _uiState.update { it.copy(ingredientsText = text, errorMessage = null) }
    }

    fun appendVoiceTranscript(transcript: String) {
        val clean = transcript.trim()
        if (clean.isEmpty()) return
        _uiState.update { state ->
            val next = if (state.ingredientsText.isBlank()) {
                clean
            } else {
                "${state.ingredientsText.trimEnd()}, $clean"
            }
            state.copy(ingredientsText = next, errorMessage = null)
        }
    }

    fun attachPhoto(bytes: ByteArray) {
        if (bytes.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Imagem vazia ou inválida.") }
            return
        }
        attachedPhotoBytes = bytes
        _uiState.update { it.copy(hasAttachedPhoto = true, errorMessage = null) }
    }

    fun clearPhoto() {
        attachedPhotoBytes = null
        _uiState.update { it.copy(hasAttachedPhoto = false) }
    }

    fun reportMediaError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    fun generateRecipes() {
        val text = _uiState.value.ingredientsText.trim()
        val photo = attachedPhotoBytes
        if (text.isEmpty() && photo == null) {
            _uiState.update {
                it.copy(errorMessage = "Informe alguns ingredientes ou anexe uma foto da geladeira.")
            }
            return
        }
        if (!checkIsOnline()) {
            _uiState.update {
                it.copy(errorMessage = "Sem conexão com a internet para gerar receitas com o Gemini.")
            }
            return
        }

        _uiState.update {
            it.copy(
                isGenerating = true,
                errorMessage = null,
                savedRecipeIds = emptyMap(),
                savingIndices = emptySet(),
            )
        }

        viewModelScope.launch {
            when (val result = aiNutritionService.suggestRecipesFromFridge(text, photo)) {
                is RemoteResult.Success -> {
                    val mapped = result.data.map { candidate ->
                        val breakdown = RecipeNutritionCalculator.calculateRecipe(
                            ingredients = candidate.ingredients.map { ing ->
                                NutritionSummary(
                                    kcal = ing.kcal,
                                    proteinG = ing.proteinG,
                                    carbsG = ing.carbsG,
                                    fatG = ing.fatG,
                                    fiberG = ing.fiberG,
                                )
                            },
                            servingsYield = candidate.servingsYield.coerceAtLeast(1.0),
                        )
                        FridgeRecipeUiItem(candidate = candidate, breakdown = breakdown)
                    }
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            suggestions = mapped,
                            errorMessage = if (mapped.isEmpty()) {
                                "Não foi possível gerar receitas com esses itens."
                            } else {
                                null
                            },
                        )
                    }
                }
                is RemoteResult.Error -> {
                    _uiState.update {
                        it.copy(isGenerating = false, errorMessage = result.messagePtBr)
                    }
                }
            }
        }
    }

    fun saveRecipeToLibrary(index: Int) {
        val state = _uiState.value
        val item = state.suggestions.getOrNull(index) ?: return
        if (index in state.savedRecipeIds || index in state.savingIndices) return

        _uiState.update { it.copy(savingIndices = it.savingIndices + index) }
        viewModelScope.launch {
            val savedId = persistCandidate(item.candidate, isInLibrary = true)
            _uiState.update { prev ->
                prev.copy(
                    savingIndices = prev.savingIndices - index,
                    savedRecipeIds = prev.savedRecipeIds + (index to savedId),
                    feedbackMessage = "Receita \"${item.candidate.title}\" salva na biblioteca!",
                )
            }
        }
    }

    fun logRecipeDirectly(
        index: Int,
        mealType: MealType,
        servings: Double = 1.0,
        alsoSaveToLibrary: Boolean = false,
    ): Boolean {
        if (!servings.isFinite() || servings <= 0.0) {
            _uiState.update { it.copy(errorMessage = "Informe uma quantidade de porções maior que zero.") }
            return false
        }
        val state = _uiState.value
        val item = state.suggestions.getOrNull(index) ?: return false

        viewModelScope.launch {
            val existingId = state.savedRecipeIds[index]
            val recipeId = existingId ?: persistCandidate(item.candidate, isInLibrary = alsoSaveToLibrary)
            diaryRepository.logRecipe(
                date = todayProvider().toString(),
                mealType = mealType,
                recipeId = recipeId,
                servingsConsumed = servings,
                loggedAt = clockProvider(),
            )
            _uiState.update { prev ->
                prev.copy(
                    savedRecipeIds = if (alsoSaveToLibrary && existingId == null) {
                        prev.savedRecipeIds + (index to recipeId)
                    } else {
                        prev.savedRecipeIds
                    },
                    feedbackMessage = "\"${item.candidate.title}\" registrada em ${mealType.labelPtBr}!",
                )
            }
        }
        return true
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, feedbackMessage = null) }
    }

    private suspend fun persistCandidate(
        candidate: AiRecipeCandidate,
        isInLibrary: Boolean,
    ): Long {
        val now = clockProvider()
        val cleanTitle = candidate.title.trim()
        val recipe = RecipeEntity(
            title = cleanTitle,
            normalizedTitle = TextNormalizer.normalize(cleanTitle),
            servingsYield = candidate.servingsYield.coerceAtLeast(1.0),
            prepInstructions = candidate.prepInstructions.trim(),
            source = RecipeSource.GEMINI_SEARCH,
            isInLibrary = isInLibrary,
            isFavorite = false,
            createdAt = now,
            updatedAt = now,
        )
        val ingredients = candidate.ingredients.map { ing ->
            val grams = ing.amountInGrams.coerceAtLeast(0.0)
            RecipeIngredientEntity(
                recipeId = 0L,
                foodItemId = null,
                displayName = ing.name.trim(),
                amountInGrams = grams,
                displayUnit = ing.displayUnit.ifBlank { "g" },
                displayQuantity = if (ing.displayQuantity > 0.0) ing.displayQuantity else grams,
                kcalTotal = ing.kcal.coerceAtLeast(0.0),
                proteinTotalG = ing.proteinG.coerceAtLeast(0.0),
                carbsTotalG = ing.carbsG.coerceAtLeast(0.0),
                fatTotalG = ing.fatG.coerceAtLeast(0.0),
                fiberTotalG = ing.fiberG.coerceAtLeast(0.0),
                resolutionStatus = IngredientResolutionStatus.GEMINI_ESTIMATED,
            )
        }
        return recipeRepository.saveRecipe(recipe, ingredients)
    }
}
