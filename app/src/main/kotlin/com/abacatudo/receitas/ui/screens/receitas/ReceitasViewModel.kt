package com.abacatudo.receitas.ui.screens.receitas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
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
import java.time.LocalDate

/** Filtros rápidos da biblioteca de receitas. */
enum class RecipeLibraryFilter(val labelPtBr: String) {
    TODAS("Todas"),
    FAVORITAS("Favoritas"),
    MINHAS("Minhas"),
    CATALOGO("Do app"),
}

/** Item da lista de receitas com cálculo nutricional pronto para exibição. */
data class RecipeListItemUiState(
    val recipeWithIngredients: RecipeWithIngredients,
    val breakdown: RecipeNutritionBreakdown,
)

/** Sugestão de receita retornada pelo Gemini com totais e por porção calculados. */
data class GeminiCandidateUiState(
    val candidate: AiRecipeCandidate,
    val breakdown: RecipeNutritionBreakdown,
)

/** Estado completo da tela de Receitas e da busca híbrida com Gemini. */
data class ReceitasUiState(
    val isLoading: Boolean = true,
    val isOnline: Boolean = false,
    val searchQuery: String = "",
    val activeFilter: RecipeLibraryFilter = RecipeLibraryFilter.TODAS,
    val selectedProteinType: ProteinType? = null,
    val selectedCategory: String? = null,
    val availableCategories: List<String> = emptyList(),
    val recipes: List<RecipeListItemUiState> = emptyList(),
    val isSearchingGemini: Boolean = false,
    val showGeminiSheet: Boolean = false,
    val geminiResults: List<GeminiCandidateUiState> = emptyList(),
    val savedCandidateIndices: Set<Int> = emptySet(),
    val savedCandidateRecipeIds: Map<Int, Long> = emptyMap(),
    val savingCandidateIndices: Set<Int> = emptySet(),
    val geminiSheetFeedbackMessage: String? = null,
    val geminiErrorMessage: String? = null,
    val feedbackMessage: String? = null,
    val validationError: String? = null,
)

/** ViewModel da tela Receitas: busca local instantânea, filtros, favoritos e busca via Gemini. */
class ReceitasViewModel(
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

    private val _searchQuery = MutableStateFlow("")
    private val _activeFilter = MutableStateFlow(RecipeLibraryFilter.TODAS)
    private val _selectedProteinType = MutableStateFlow<ProteinType?>(null)
    private val _selectedCategory = MutableStateFlow<String?>(null)

    private val _uiState = MutableStateFlow(
        ReceitasUiState(isOnline = isOnlineFlow.value),
    )
    val uiState: StateFlow<ReceitasUiState> = _uiState.asStateFlow()

    init {
        observeRecipes()
    }

    private fun observeRecipes() {
        val filtersFlow = combine(
            _searchQuery,
            _activeFilter,
            _selectedProteinType,
            _selectedCategory,
        ) { query, filter, proteinType, category ->
            RecipeFilterCriteria(
                query = query,
                filter = filter,
                proteinType = proteinType,
                category = category,
            )
        }

        viewModelScope.launch {
            combine(
                filtersFlow,
                recipeRepository.observeLibraryRecipes(),
                recipeRepository.observeFavoriteRecipes(),
                isOnlineFlow,
            ) { criteria, libraryRecipes, favoriteRecipes, online ->
                val availableCategories = libraryRecipes
                    .map { it.recipe.category.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .sorted()

                val baseList = when (criteria.filter) {
                    RecipeLibraryFilter.TODAS -> libraryRecipes
                    RecipeLibraryFilter.FAVORITAS -> favoriteRecipes
                    RecipeLibraryFilter.MINHAS -> libraryRecipes.filter { it.recipe.source != RecipeSource.BUILTIN }
                    RecipeLibraryFilter.CATALOGO -> libraryRecipes.filter { it.recipe.source == RecipeSource.BUILTIN }
                }.filter { item ->
                    val matchesProtein = criteria.proteinType == null ||
                        item.recipe.proteinType.equals(criteria.proteinType.name, ignoreCase = true)
                    val matchesCategory = criteria.category == null ||
                        item.recipe.category.equals(criteria.category, ignoreCase = true)
                    matchesProtein && matchesCategory
                }

                val tokens = TextNormalizer.tokenize(criteria.query)
                val filtered = if (tokens.isEmpty()) {
                    baseList
                } else {
                    baseList.filter { item ->
                        val titleNorm = item.recipe.normalizedTitle
                            .ifBlank { TextNormalizer.normalize(item.recipe.title) }
                        val ingredientsNorm = item.ingredients
                            .joinToString(" ") { TextNormalizer.normalize(it.displayName) }
                        val searchable = "$titleNorm $ingredientsNorm"
                        tokens.all { token -> token in searchable }
                    }
                }.map { item ->
                    RecipeListItemUiState(
                        recipeWithIngredients = item,
                        breakdown = recipeRepository.calculateNutrition(item),
                    )
                }

                RecipeSnapshot(
                    query = criteria.query,
                    filter = criteria.filter,
                    selectedProteinType = criteria.proteinType,
                    selectedCategory = criteria.category,
                    availableCategories = availableCategories,
                    items = filtered,
                    isOnline = online,
                )
            }.collectLatest { snapshot ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        isOnline = snapshot.isOnline,
                        searchQuery = snapshot.query,
                        activeFilter = snapshot.filter,
                        selectedProteinType = snapshot.selectedProteinType,
                        selectedCategory = snapshot.selectedCategory,
                        availableCategories = snapshot.availableCategories,
                        recipes = snapshot.items,
                    )
                }
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onFilterSelected(filter: RecipeLibraryFilter) {
        _activeFilter.value = filter
    }

    fun onProteinTypeSelected(proteinType: ProteinType?) {
        _selectedProteinType.value = proteinType
    }

    fun onCategorySelected(category: String?) {
        _selectedCategory.value = category
    }

    fun toggleFavorite(recipeId: Long, currentIsFavorite: Boolean) {
        viewModelScope.launch {
            recipeRepository.setFavorite(
                id = recipeId,
                isFavorite = !currentIsFavorite,
                updatedAt = clockProvider(),
            )
        }
    }

    fun searchWithGemini() {
        val query = _searchQuery.value.trim()
        if (query.isEmpty()) {
            _uiState.update {
                it.copy(validationError = "Digite o nome de uma receita ou ingrediente para buscar com o Gemini.")
            }
            return
        }

        if (!checkIsOnline()) {
            _uiState.update {
                it.copy(
                    showGeminiSheet = true,
                    isSearchingGemini = false,
                    geminiResults = emptyList(),
                    savedCandidateIndices = emptySet(),
                    savedCandidateRecipeIds = emptyMap(),
                    savingCandidateIndices = emptySet(),
                    geminiErrorMessage = "Sem conexão com a internet. A busca na sua biblioteca local continua disponível offline.",
                    validationError = null,
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                showGeminiSheet = true,
                isSearchingGemini = true,
                savedCandidateIndices = emptySet(),
                savedCandidateRecipeIds = emptyMap(),
                savingCandidateIndices = emptySet(),
                geminiSheetFeedbackMessage = null,
                geminiErrorMessage = null,
                validationError = null,
            )
        }

        viewModelScope.launch {
            when (val result = aiNutritionService.searchRecipes(query)) {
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
                            servingsYield = candidate.servingsYield,
                        )
                        GeminiCandidateUiState(
                            candidate = candidate,
                            breakdown = breakdown,
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isSearchingGemini = false,
                            geminiResults = mapped,
                            geminiErrorMessage = if (mapped.isEmpty()) {
                                "Nenhuma receita encontrada pelo Gemini para essa busca."
                            } else {
                                null
                            },
                        )
                    }
                }
                is RemoteResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isSearchingGemini = false,
                            geminiResults = emptyList(),
                            geminiErrorMessage = result.messagePtBr,
                        )
                    }
                }
            }
        }
    }

    fun dismissGeminiSheet() {
        _uiState.update {
            it.copy(
                showGeminiSheet = false,
                isSearchingGemini = false,
                geminiSheetFeedbackMessage = null,
                geminiErrorMessage = null,
            )
        }
    }

    fun saveGeminiRecipeToLibrary(
        candidate: AiRecipeCandidate,
        candidateIndex: Int = _uiState.value.geminiResults.indexOfFirst { it.candidate == candidate },
    ) {
        val current = _uiState.value
        if (candidateIndex >= 0 &&
            (candidateIndex in current.savedCandidateIndices ||
                candidateIndex in current.savedCandidateRecipeIds ||
                candidateIndex in current.savingCandidateIndices)
        ) {
            return
        }

        if (candidateIndex >= 0) {
            _uiState.update {
                it.copy(savingCandidateIndices = it.savingCandidateIndices + candidateIndex)
            }
        }

        viewModelScope.launch {
            val savedId = persistGeminiCandidate(candidate, isInLibrary = true)
            _uiState.update { state ->
                state.copy(
                    savingCandidateIndices = if (candidateIndex >= 0) {
                        state.savingCandidateIndices - candidateIndex
                    } else {
                        state.savingCandidateIndices
                    },
                    savedCandidateIndices = if (candidateIndex >= 0) {
                        state.savedCandidateIndices + candidateIndex
                    } else {
                        state.savedCandidateIndices
                    },
                    savedCandidateRecipeIds = if (candidateIndex >= 0) {
                        state.savedCandidateRecipeIds + (candidateIndex to savedId)
                    } else {
                        state.savedCandidateRecipeIds
                    },
                    geminiSheetFeedbackMessage = "Receita \"${candidate.title.trim()}\" salva na biblioteca!",
                )
            }
        }
    }

    fun logGeminiRecipeDirectly(
        candidate: AiRecipeCandidate,
        mealType: MealType,
        servings: Double,
        alsoSaveToLibrary: Boolean = false,
        candidateIndex: Int = _uiState.value.geminiResults.indexOfFirst { it.candidate == candidate },
    ): Boolean {
        if (!servings.isFinite() || servings <= 0.0) {
            _uiState.update {
                it.copy(validationError = "Informe uma quantidade de porções maior que zero.")
            }
            return false
        }

        val targetDate = todayProvider().toString()
        _uiState.update { it.copy(validationError = null) }

        viewModelScope.launch {
            val existingSavedId = if (candidateIndex >= 0) {
                _uiState.value.savedCandidateRecipeIds[candidateIndex]
            } else {
                null
            }
            val recipeId = existingSavedId ?: persistGeminiCandidate(candidate, isInLibrary = alsoSaveToLibrary)
            diaryRepository.logRecipe(
                date = targetDate,
                mealType = mealType,
                recipeId = recipeId,
                servingsConsumed = servings,
                loggedAt = clockProvider(),
            )
            val newlySavedToLibrary = existingSavedId == null && alsoSaveToLibrary
            _uiState.update { state ->
                state.copy(
                    showGeminiSheet = false,
                    geminiSheetFeedbackMessage = null,
                    savedCandidateIndices = if (newlySavedToLibrary && candidateIndex >= 0) {
                        state.savedCandidateIndices + candidateIndex
                    } else {
                        state.savedCandidateIndices
                    },
                    savedCandidateRecipeIds = if (newlySavedToLibrary && candidateIndex >= 0) {
                        state.savedCandidateRecipeIds + (candidateIndex to recipeId)
                    } else {
                        state.savedCandidateRecipeIds
                    },
                    feedbackMessage = if (newlySavedToLibrary) {
                        "Receita salva na biblioteca e registrada em ${mealType.labelPtBr}."
                    } else {
                        "Receita registrada em ${mealType.labelPtBr}."
                    },
                )
            }
        }
        return true
    }

    fun clearMessages() {
        _uiState.update {
            it.copy(
                feedbackMessage = null,
                geminiSheetFeedbackMessage = null,
                validationError = null,
            )
        }
    }

    private suspend fun persistGeminiCandidate(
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

    private data class RecipeFilterCriteria(
        val query: String,
        val filter: RecipeLibraryFilter,
        val proteinType: ProteinType?,
        val category: String?,
    )

    private data class RecipeSnapshot(
        val query: String,
        val filter: RecipeLibraryFilter,
        val selectedProteinType: ProteinType?,
        val selectedCategory: String?,
        val availableCategories: List<String>,
        val items: List<RecipeListItemUiState>,
        val isOnline: Boolean,
    )
}
