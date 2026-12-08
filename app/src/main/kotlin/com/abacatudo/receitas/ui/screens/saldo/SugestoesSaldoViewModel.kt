package com.abacatudo.receitas.ui.screens.saldo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.remote.AiMealSuggestion
import com.abacatudo.receitas.data.remote.AiNutritionService
import com.abacatudo.receitas.data.remote.ConnectivityObserver
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.domain.model.RecipeNutritionBreakdown
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.domain.parser.TextNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.max

/** Sugestão com cálculo nutricional por porção pronto para exibição. */
data class RemainingSuggestionUiItem(
    val suggestion: AiMealSuggestion,
    val breakdown: RecipeNutritionBreakdown,
)

/** Estado da tela "O que posso comer?" com saldo calórico/macros restante no dia. */
data class SugestoesSaldoUiState(
    val date: String,
    val selectedMealType: MealType,
    val selectedProteinType: ProteinType? = null,
    val isOnline: Boolean = false,
    val goal: DailyGoal = DailyGoal(2000, 150, 200, 67),
    val consumed: NutritionSummary = NutritionSummary.ZERO,
    val remaining: NutritionSummary = NutritionSummary(2000.0, 150.0, 200.0, 67.0),
    val isOverKcalGoal: Boolean = false,
    val isGenerating: Boolean = false,
    val suggestions: List<RemainingSuggestionUiItem> = emptyList(),
    val savedRecipeIds: Map<Int, Long> = emptyMap(),
    val savingIndices: Set<Int> = emptySet(),
    val errorMessage: String? = null,
    val feedbackMessage: String? = null,
)

/** ViewModel para sugerir preparos/refeições ajustados ao saldo restante de kcal e macros. */
class SugestoesSaldoViewModel(
    val date: String,
    initialMealType: MealType,
    private val diaryRepository: DiaryRepository,
    private val profileRepository: ProfileRepository,
    private val recipeRepository: RecipeRepository,
    private val aiNutritionService: AiNutritionService,
    private val isOnlineFlow: StateFlow<Boolean>,
    private val clockProvider: () -> Long = { System.currentTimeMillis() },
    private val checkIsOnline: () -> Boolean = { isOnlineFlow.value },
) : ViewModel() {

    constructor(
        date: String,
        initialMealType: MealType,
        diaryRepository: DiaryRepository,
        profileRepository: ProfileRepository,
        recipeRepository: RecipeRepository,
        aiNutritionService: AiNutritionService,
        connectivityObserver: ConnectivityObserver,
    ) : this(
        date = date,
        initialMealType = initialMealType,
        diaryRepository = diaryRepository,
        profileRepository = profileRepository,
        recipeRepository = recipeRepository,
        aiNutritionService = aiNutritionService,
        isOnlineFlow = connectivityObserver.isOnlineFlow,
        checkIsOnline = connectivityObserver::refresh,
    )

    private val _uiState = MutableStateFlow(
        SugestoesSaldoUiState(
            date = date,
            selectedMealType = initialMealType,
            isOnline = isOnlineFlow.value,
        ),
    )
    val uiState: StateFlow<SugestoesSaldoUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                diaryRepository.observeEntriesForDate(date),
                profileRepository.observeGoalForDate(date),
                isOnlineFlow,
            ) { entries, resolvedGoal, online ->
                val goal = resolvedGoal ?: DailyGoal(2000, 150, 200, 67)
                val consumed = NutritionSummary(
                    kcal = entries.sumOf { it.kcalConsumed },
                    proteinG = entries.sumOf { it.proteinConsumedG },
                    carbsG = entries.sumOf { it.carbsConsumedG },
                    fatG = entries.sumOf { it.fatConsumedG },
                    fiberG = entries.sumOf { it.fiberConsumedG },
                )
                val remaining = NutritionSummary(
                    kcal = max(0.0, goal.calorieGoal - consumed.kcal),
                    proteinG = max(0.0, goal.proteinGoalG - consumed.proteinG),
                    carbsG = max(0.0, goal.carbsGoalG - consumed.carbsG),
                    fatG = max(0.0, goal.fatGoalG - consumed.fatG),
                    fiberG = 0.0,
                )
                Triple(goal, consumed to remaining, online)
            }.collectLatest { (goal, pair, online) ->
                val (consumed, remaining) = pair
                _uiState.update { state ->
                    state.copy(
                        isOnline = online,
                        goal = goal,
                        consumed = consumed,
                        remaining = remaining,
                        isOverKcalGoal = consumed.kcal > goal.calorieGoal,
                    )
                }
            }
        }
    }

    fun onMealTypeSelected(mealType: MealType) {
        _uiState.update { it.copy(selectedMealType = mealType) }
    }

    fun onProteinPreferenceSelected(proteinType: ProteinType?) {
        _uiState.update { it.copy(selectedProteinType = proteinType) }
    }

    fun generateSuggestions() {
        if (!checkIsOnline()) {
            _uiState.update {
                it.copy(errorMessage = "Sem conexão com a internet para gerar sugestões com o Gemini.")
            }
            return
        }
        val state = _uiState.value
        _uiState.update {
            it.copy(
                isGenerating = true,
                errorMessage = null,
                savedRecipeIds = emptyMap(),
                savingIndices = emptySet(),
            )
        }
        viewModelScope.launch {
            when (
                val result = aiNutritionService.suggestForRemainingMacros(
                    remaining = state.remaining,
                    mealType = state.selectedMealType,
                    proteinPreference = state.selectedProteinType,
                )
            ) {
                is RemoteResult.Success -> {
                    val mapped = result.data.map { item ->
                        val breakdown = RecipeNutritionCalculator.calculateRecipe(
                            ingredients = item.ingredients.map { ing ->
                                NutritionSummary(
                                    kcal = ing.kcal,
                                    proteinG = ing.proteinG,
                                    carbsG = ing.carbsG,
                                    fatG = ing.fatG,
                                    fiberG = ing.fiberG,
                                )
                            },
                            servingsYield = item.servingsYield.coerceAtLeast(1.0),
                        )
                        RemainingSuggestionUiItem(suggestion = item, breakdown = breakdown)
                    }
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            suggestions = mapped,
                            errorMessage = if (mapped.isEmpty()) {
                                "Nenhuma sugestão retornada para esse saldo."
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

    fun saveSuggestionToLibrary(index: Int) {
        val state = _uiState.value
        val item = state.suggestions.getOrNull(index) ?: return
        if (index in state.savedRecipeIds || index in state.savingIndices) return

        _uiState.update { it.copy(savingIndices = it.savingIndices + index) }
        viewModelScope.launch {
            val savedId = persistSuggestion(item.suggestion, isInLibrary = true)
            _uiState.update { prev ->
                prev.copy(
                    savingIndices = prev.savingIndices - index,
                    savedRecipeIds = prev.savedRecipeIds + (index to savedId),
                    feedbackMessage = "\"${item.suggestion.title}\" salva na biblioteca!",
                )
            }
        }
    }

    fun logSuggestionToDiary(
        index: Int,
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
            val recipeId = existingId ?: persistSuggestion(
                suggestion = item.suggestion,
                isInLibrary = alsoSaveToLibrary,
            )
            diaryRepository.logRecipe(
                date = date,
                mealType = state.selectedMealType,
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
                    feedbackMessage = "\"${item.suggestion.title}\" registrada em ${state.selectedMealType.labelPtBr}!",
                )
            }
        }
        return true
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, feedbackMessage = null) }
    }

    private suspend fun persistSuggestion(
        suggestion: AiMealSuggestion,
        isInLibrary: Boolean,
    ): Long {
        val now = clockProvider()
        val cleanTitle = suggestion.title.trim()
        val recipe = RecipeEntity(
            title = cleanTitle,
            normalizedTitle = TextNormalizer.normalize(cleanTitle),
            servingsYield = suggestion.servingsYield.coerceAtLeast(1.0),
            prepInstructions = suggestion.prepInstructions.trim(),
            source = RecipeSource.GEMINI_SEARCH,
            isInLibrary = isInLibrary,
            isFavorite = false,
            createdAt = now,
            updatedAt = now,
            proteinType = _uiState.value.selectedProteinType?.name,
        )
        val ingredients = suggestion.ingredients.map { ing ->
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
