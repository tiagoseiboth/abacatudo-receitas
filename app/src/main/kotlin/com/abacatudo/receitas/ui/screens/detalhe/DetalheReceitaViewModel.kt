package com.abacatudo.receitas.ui.screens.detalhe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.remote.AiNutritionService
import com.abacatudo.receitas.data.remote.ConnectivityObserver
import com.abacatudo.receitas.data.remote.HealthyTipsResult
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeNutritionBreakdown
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.domain.parser.TextNormalizer
import com.abacatudo.receitas.ui.components.AvocadoAssistantUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** Modo de exibição nutricional e proporcional dos ingredientes na tela de detalhe. */
enum class NutritionDisplayMode(val labelPtBr: String) {
    PER_SERVING("Por Porção"),
    WHOLE_RECIPE("Receita Inteira"),
}

/** Ingrediente escalado proporcionalmente para exibição por porção ou na receita inteira. */
data class ScaledIngredientUiState(
    val id: Long,
    val displayName: String,
    val amountInGrams: Double,
    val displayUnit: String,
    val displayQuantity: Double,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double,
    val resolutionStatus: IngredientResolutionStatus,
)

/** Estado completo da tela de detalhe da receita e do assistente flutuante. */
data class DetalheReceitaUiState(
    val isLoading: Boolean = true,
    val notFound: Boolean = false,
    val isOnline: Boolean = false,
    val recipe: RecipeEntity? = null,
    val displayIngredients: List<ScaledIngredientUiState> = emptyList(),
    val displayMode: NutritionDisplayMode = NutritionDisplayMode.PER_SERVING,
    val breakdown: RecipeNutritionBreakdown = RecipeNutritionCalculator.calculateRecipe(emptyList(), 1.0),
    val displayedNutrition: NutritionSummary = NutritionSummary.ZERO,
    val dailyGoal: DailyGoal = DetalheReceitaViewModel.DEFAULT_DAILY_GOAL,
    val assistantState: AvocadoAssistantUiState = AvocadoAssistantUiState(),
    val isDeleted: Boolean = false,
    val duplicatedRecipeId: Long? = null,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null,
)

private data class AssistantControlState(
    val isExpanded: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val errorKind: RemoteErrorKind? = null,
)

private data class ActionState(
    val isDeleting: Boolean = false,
    val isDeleted: Boolean = false,
    val duplicatedRecipeId: Long? = null,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null,
)

/** ViewModel da tela de detalhe da receita com cálculo proporcional, diário e dicas Gemini em cache. */
class DetalheReceitaViewModel(
    private val recipeId: Long,
    private val recipeRepository: RecipeRepository,
    private val diaryRepository: DiaryRepository,
    private val profileRepository: ProfileRepository,
    private val aiNutritionService: AiNutritionService,
    private val isOnlineFlow: StateFlow<Boolean>,
    private val json: Json = DefaultJson,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val clockProvider: () -> Long = { System.currentTimeMillis() },
    private val checkIsOnline: () -> Boolean = { isOnlineFlow.value },
) : ViewModel() {

    constructor(
        recipeId: Long,
        recipeRepository: RecipeRepository,
        diaryRepository: DiaryRepository,
        profileRepository: ProfileRepository,
        aiNutritionService: AiNutritionService,
        connectivityObserver: ConnectivityObserver,
        json: Json = DefaultJson,
    ) : this(
        recipeId = recipeId,
        recipeRepository = recipeRepository,
        diaryRepository = diaryRepository,
        profileRepository = profileRepository,
        aiNutritionService = aiNutritionService,
        isOnlineFlow = connectivityObserver.isOnlineFlow,
        json = json,
        checkIsOnline = connectivityObserver::refresh,
    )

    private val _displayMode = MutableStateFlow(NutritionDisplayMode.PER_SERVING)
    private val _assistantControl = MutableStateFlow(AssistantControlState())
    private val _actionState = MutableStateFlow(ActionState())
    private var latestRecipeWithIngredients: RecipeWithIngredients? = null

    private val _uiState = MutableStateFlow(DetalheReceitaUiState())
    val uiState: StateFlow<DetalheReceitaUiState> = _uiState.asStateFlow()

    init {
        observeConnectivityRecovery()
        observeRecipeAndGoal()
    }

    private fun observeConnectivityRecovery() {
        viewModelScope.launch {
            isOnlineFlow.collectLatest { isOnline ->
                if (isOnline && _assistantControl.value.errorKind == RemoteErrorKind.OFFLINE) {
                    _assistantControl.update {
                        it.copy(errorMessage = null, errorKind = null)
                    }
                }
            }
        }
    }

    private fun observeRecipeAndGoal() {
        val todayStr = todayProvider().toString()
        viewModelScope.launch {
            combine(
                recipeRepository.observeRecipe(recipeId),
                profileRepository.observeGoalForDate(todayStr),
                isOnlineFlow,
                _displayMode,
                combine(_assistantControl, _actionState) { assistant, action -> assistant to action },
            ) { recipeWithIngredients, goal, isOnline, mode, (assistantControl, action) ->
                latestRecipeWithIngredients = recipeWithIngredients
                val resolvedGoal = goal ?: DEFAULT_DAILY_GOAL
                val clearStaleOfflineError =
                    isOnline && assistantControl.errorKind == RemoteErrorKind.OFFLINE
                val resolvedAssistantError =
                    if (clearStaleOfflineError) null else assistantControl.errorMessage
                val resolvedAssistantErrorKind =
                    if (clearStaleOfflineError) null else assistantControl.errorKind

                if (recipeWithIngredients == null) {
                    DetalheReceitaUiState(
                        isLoading = action.isDeleting,
                        notFound = !action.isDeleted && !action.isDeleting,
                        isOnline = isOnline,
                        displayMode = mode,
                        dailyGoal = resolvedGoal,
                        assistantState = AvocadoAssistantUiState(
                            isExpanded = assistantControl.isExpanded,
                            isLoading = assistantControl.isLoading,
                            errorMessage = resolvedAssistantError,
                            errorKind = resolvedAssistantErrorKind,
                        ),
                        isDeleted = action.isDeleted,
                        duplicatedRecipeId = action.duplicatedRecipeId,
                        feedbackMessage = action.feedbackMessage,
                        errorMessage = action.errorMessage,
                    )
                } else {
                    val recipe = recipeWithIngredients.recipe
                    val breakdown = recipeRepository.calculateNutrition(recipeWithIngredients)
                    val safeServings = recipe.servingsYield.coerceAtLeast(1.0)
                    val scaleFactor = when (mode) {
                        NutritionDisplayMode.PER_SERVING -> 1.0 / safeServings
                        NutritionDisplayMode.WHOLE_RECIPE -> 1.0
                    }
                    val displayedNutrition = when (mode) {
                        NutritionDisplayMode.PER_SERVING -> breakdown.perServing
                        NutritionDisplayMode.WHOLE_RECIPE -> breakdown.total
                    }
                    val scaledIngredients = recipeWithIngredients.ingredients.map { item ->
                        item.toScaledUiState(scaleFactor)
                    }
                    val cachedTips = decodeCachedTips(recipe.cachedTipsJson)

                    DetalheReceitaUiState(
                        isLoading = false,
                        notFound = false,
                        isOnline = isOnline,
                        recipe = recipe,
                        displayIngredients = scaledIngredients,
                        displayMode = mode,
                        breakdown = breakdown,
                        displayedNutrition = displayedNutrition,
                        dailyGoal = resolvedGoal,
                        assistantState = AvocadoAssistantUiState(
                            isExpanded = assistantControl.isExpanded,
                            isLoading = assistantControl.isLoading,
                            tips = cachedTips,
                            cachedUpdatedAt = recipe.cachedTipsUpdatedAt,
                            errorMessage = resolvedAssistantError,
                            errorKind = resolvedAssistantErrorKind,
                        ),
                        isDeleted = action.isDeleted,
                        duplicatedRecipeId = action.duplicatedRecipeId,
                        feedbackMessage = action.feedbackMessage,
                        errorMessage = action.errorMessage,
                    )
                }
            }.collectLatest { state ->
                _uiState.value = state
            }
        }
    }

    fun onDisplayModeChange(mode: NutritionDisplayMode) {
        _displayMode.value = mode
    }

    fun toggleFavorite() {
        val recipe = latestRecipeWithIngredients?.recipe ?: return
        val nextFavorite = !recipe.isFavorite
        viewModelScope.launch {
            recipeRepository.setFavorite(
                id = recipe.id,
                isFavorite = nextFavorite,
                updatedAt = clockProvider(),
            )
            _actionState.update {
                it.copy(
                    feedbackMessage = if (nextFavorite) {
                        "Receita adicionada aos favoritos!"
                    } else {
                        "Receita removida dos favoritos."
                    },
                )
            }
        }
    }

    fun saveToLibrary() {
        val recipe = latestRecipeWithIngredients?.recipe ?: return
        if (recipe.isInLibrary) return
        viewModelScope.launch {
            recipeRepository.setInLibrary(
                id = recipe.id,
                isInLibrary = true,
                updatedAt = clockProvider(),
            )
            _actionState.update {
                it.copy(feedbackMessage = "Receita salva na biblioteca!")
            }
        }
    }

    fun logToMeal(
        mealType: MealType,
        servingsConsumed: Double,
        date: LocalDate = todayProvider(),
    ): Boolean {
        if (!servingsConsumed.isFinite() || servingsConsumed <= 0.0) {
            val message = "Informe uma quantidade de porções maior que zero."
            _actionState.update { it.copy(errorMessage = message) }
            _uiState.update { it.copy(errorMessage = message) }
            return false
        }
        val recipe = latestRecipeWithIngredients?.recipe ?: return false

        viewModelScope.launch {
            diaryRepository.logRecipe(
                date = date.toString(),
                mealType = mealType,
                recipeId = recipe.id,
                servingsConsumed = servingsConsumed,
                loggedAt = clockProvider(),
            )
            _actionState.update {
                it.copy(
                    feedbackMessage = "Registrado em ${mealType.labelPtBr}!",
                    errorMessage = null,
                )
            }
        }
        return true
    }

    fun duplicateRecipe() {
        val current = latestRecipeWithIngredients ?: return
        val sourceRecipe = current.recipe
        val now = clockProvider()
        val copyTitle = "${sourceRecipe.title} (Cópia)"

        viewModelScope.launch {
            val copiedRecipe = RecipeEntity(
                title = copyTitle,
                normalizedTitle = TextNormalizer.normalize(copyTitle),
                servingsYield = sourceRecipe.servingsYield,
                prepInstructions = sourceRecipe.prepInstructions,
                source = RecipeSource.MANUAL,
                sourceUrl = sourceRecipe.sourceUrl,
                isInLibrary = true,
                isFavorite = false,
                cachedTipsJson = null,
                cachedTipsUpdatedAt = null,
                createdAt = now,
                updatedAt = now,
            )
            val copiedIngredients = current.ingredients.map { item ->
                item.copy(id = 0L, recipeId = 0L)
            }
            val newId = recipeRepository.saveRecipe(copiedRecipe, copiedIngredients)
            _actionState.update {
                it.copy(
                    duplicatedRecipeId = newId,
                    feedbackMessage = "Receita duplicada!",
                )
            }
        }
    }

    fun consumeDuplicatedRecipeId() {
        _actionState.update { it.copy(duplicatedRecipeId = null) }
    }

    fun deleteRecipe() {
        val recipe = latestRecipeWithIngredients?.recipe ?: return
        if (recipe.source == RecipeSource.BUILTIN) {
            _actionState.update {
                it.copy(errorMessage = "Receitas do catálogo inicial não podem ser excluídas.")
            }
            return
        }
        if (_actionState.value.isDeleting || _actionState.value.isDeleted) return
        viewModelScope.launch {
            _actionState.update { it.copy(isDeleting = true) }
            recipeRepository.deleteRecipe(recipe.id)
            _actionState.update { it.copy(isDeleting = false, isDeleted = true) }
        }
    }

    fun toggleAssistantBubble() {
        val nextExpanded = !_assistantControl.value.isExpanded
        _assistantControl.update { it.copy(isExpanded = nextExpanded) }
        _uiState.update { it.copy(assistantState = it.assistantState.copy(isExpanded = nextExpanded)) }
    }

    fun dismissAssistantBubble() {
        _assistantControl.update { it.copy(isExpanded = false) }
        _uiState.update { it.copy(assistantState = it.assistantState.copy(isExpanded = false)) }
    }

    fun generateOrRefreshTips() {
        val current = latestRecipeWithIngredients ?: return
        val recipe = current.recipe
        val hasCachedTips = decodeCachedTips(recipe.cachedTipsJson) != null

        if (!checkIsOnline()) {
            _assistantControl.update {
                it.copy(
                    isLoading = false,
                    errorKind = RemoteErrorKind.OFFLINE,
                    errorMessage = if (hasCachedTips) {
                        "Sem conexão com a internet. Exibindo as últimas dicas salvas em cache."
                    } else {
                        "Sem conexão com a internet. As dicas do Gemini serão geradas quando houver conexão."
                    },
                )
            }
            return
        }

        if (_assistantControl.value.isLoading) return

        viewModelScope.launch {
            _assistantControl.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    errorKind = null,
                )
            }

            val breakdown = recipeRepository.calculateNutrition(current)
            val ingredientSummaries = current.ingredients.map { item ->
                "${item.displayName} (${formatCompact(item.displayQuantity)} ${item.displayUnit} / ${item.amountInGrams.roundToInt()}g)"
            }
            val goal = _uiState.value.dailyGoal

            when (
                val result = aiNutritionService.generateHealthyTips(
                    recipeTitle = recipe.title,
                    servingsYield = recipe.servingsYield,
                    perServing = breakdown.perServing,
                    ingredientSummaries = ingredientSummaries,
                    dailyGoal = goal,
                )
            ) {
                is RemoteResult.Success -> {
                    val tipsJson = json.encodeToString(result.data)
                    recipeRepository.updateCachedTips(
                        id = recipe.id,
                        tipsJson = tipsJson,
                        updatedAt = clockProvider(),
                    )
                    _assistantControl.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = null,
                            errorKind = null,
                        )
                    }
                }

                is RemoteResult.Error -> {
                    _assistantControl.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = result.messagePtBr,
                            errorKind = result.kind,
                        )
                    }
                }
            }
        }
    }

    fun clearMessages() {
        _actionState.update { it.copy(feedbackMessage = null, errorMessage = null) }
        _uiState.update { it.copy(feedbackMessage = null, errorMessage = null) }
    }

    private fun decodeCachedTips(rawJson: String?): HealthyTipsResult? {
        if (rawJson.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<HealthyTipsResult>(rawJson) }.getOrNull()
    }

    private fun RecipeIngredientEntity.toScaledUiState(scaleFactor: Double): ScaledIngredientUiState =
        ScaledIngredientUiState(
            id = id,
            displayName = displayName,
            amountInGrams = amountInGrams * scaleFactor,
            displayUnit = displayUnit,
            displayQuantity = displayQuantity * scaleFactor,
            kcal = kcalTotal * scaleFactor,
            proteinG = proteinTotalG * scaleFactor,
            carbsG = carbsTotalG * scaleFactor,
            fatG = fatTotalG * scaleFactor,
            fiberG = fiberTotalG * scaleFactor,
            resolutionStatus = resolutionStatus,
        )

    private fun formatCompact(value: Double): String {
        val rounded = value.roundToInt()
        return if (kotlin.math.abs(value - rounded) < 0.05) {
            rounded.toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
    }

    companion object {
        val DEFAULT_DAILY_GOAL = DailyGoal(
            calorieGoal = 2000,
            proteinGoalG = 120,
            carbsGoalG = 220,
            fatGoalG = 65,
        )

        val DefaultJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }
    }
}
