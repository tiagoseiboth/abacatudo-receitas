package com.abacatudo.receitas.ui.screens.hoje

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.local.dao.MealTemplateWithItems
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.data.remote.ConnectivityObserver
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.data.repository.MealTemplateRepository
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.data.repository.WaterRepository
import com.abacatudo.receitas.data.repository.WorkoutRepository
import com.abacatudo.receitas.domain.calculator.WaterGoalCalculator
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.domain.model.RecipeNutritionBreakdown
import com.abacatudo.receitas.domain.model.WorkoutDaySummary
import com.abacatudo.receitas.domain.parser.TextNormalizer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

/** Agrupamento de lançamentos e totais para uma refeição do dia. */
data class MealSectionUiState(
    val mealType: MealType,
    val entries: List<MealLogEntryEntity>,
    val totalKcal: Int,
    val totalProteinG: Int,
    val totalCarbsG: Int,
    val totalFatG: Int,
)

/** Receita da biblioteca pronta para seleção rápida com macros por porção. */
data class PickerRecipeItem(
    val recipeWithIngredients: RecipeWithIngredients,
    val breakdown: RecipeNutritionBreakdown,
)

/** Alimento pronto para seleção rápida com suas medidas caseiras decodificadas. */
data class PickerFoodItem(
    val food: FoodItemEntity,
    val householdMeasures: List<HouseholdMeasure>,
)

/** Estado completo da tela Hoje e do seletor rápido de refeições. */
data class HojeUiState(
    val isLoading: Boolean = true,
    val selectedDate: String = LocalDate.now().toString(),
    val todayDate: String = LocalDate.now().toString(),
    val dateHeaderLabel: String = "",
    val isToday: Boolean = true,
    val isOnline: Boolean = false,
    val goal: DailyGoal = DailyGoal(2000, 150, 200, 67),
    val consumedKcal: Int = 0,
    val consumedProteinG: Int = 0,
    val consumedCarbsG: Int = 0,
    val consumedFatG: Int = 0,
    val mealSections: List<MealSectionUiState> = MealType.entries.map {
        MealSectionUiState(
            mealType = it,
            entries = emptyList(),
            totalKcal = 0,
            totalProteinG = 0,
            totalCarbsG = 0,
            totalFatG = 0,
        )
    },
    val pickerSearchQuery: String = "",
    val favoriteRecipes: List<PickerRecipeItem> = emptyList(),
    val recentRecipes: List<PickerRecipeItem> = emptyList(),
    val libraryRecipes: List<PickerRecipeItem> = emptyList(),
    val filteredFoods: List<PickerFoodItem> = emptyList(),
    val waterConsumedMl: Int = 0,
    val waterGoalMl: Int = 2000,
    val isWaterGoalAuto: Boolean = true,
    val canUndoWater: Boolean = false,
    val mealTemplates: List<MealTemplateWithItems> = emptyList(),
    val selectedFoodProteinType: ProteinType? = null,
    val recentEntriesForActiveMeal: List<MealLogEntryEntity> = emptyList(),
    val copyPreviewEntries: List<MealLogEntryEntity> = emptyList(),
    val workoutSummary: WorkoutDaySummary? = null,
    val feedbackMessage: String? = null,
    val validationError: String? = null,
)

/** ViewModel da tela Hoje: resumo do dia, hidratação, cópias, padrões e lançamentos. */
@OptIn(ExperimentalCoroutinesApi::class)
class HojeViewModel(
    private val diaryRepository: DiaryRepository,
    private val recipeRepository: RecipeRepository,
    private val foodRepository: FoodRepository,
    private val profileRepository: ProfileRepository,
    private val isOnlineFlow: StateFlow<Boolean>,
    initialDate: String? = null,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val waterRepository: WaterRepository? = null,
    private val mealTemplateRepository: MealTemplateRepository? = null,
    private val workoutRepository: WorkoutRepository? = null,
) : ViewModel() {

    constructor(
        diaryRepository: DiaryRepository,
        recipeRepository: RecipeRepository,
        foodRepository: FoodRepository,
        profileRepository: ProfileRepository,
        connectivityObserver: ConnectivityObserver,
        initialDate: String? = null,
        waterRepository: WaterRepository? = null,
        mealTemplateRepository: MealTemplateRepository? = null,
        workoutRepository: WorkoutRepository? = null,
    ) : this(
        diaryRepository = diaryRepository,
        recipeRepository = recipeRepository,
        foodRepository = foodRepository,
        profileRepository = profileRepository,
        isOnlineFlow = connectivityObserver.isOnlineFlow,
        initialDate = initialDate,
        waterRepository = waterRepository,
        mealTemplateRepository = mealTemplateRepository,
        workoutRepository = workoutRepository,
    )

    private val initialLocalDate: LocalDate = parseDateOrNull(initialDate) ?: todayProvider()
    private val _selectedDate = MutableStateFlow(initialLocalDate)
    private val _searchQuery = MutableStateFlow("")
    private val _selectedFoodProteinType = MutableStateFlow<ProteinType?>(null)

    private val _uiState = MutableStateFlow(
        HojeUiState(
            selectedDate = initialLocalDate.toString(),
            todayDate = todayProvider().toString(),
            dateHeaderLabel = formatDateHeader(initialLocalDate, todayProvider()),
            isToday = initialLocalDate == todayProvider(),
            isOnline = isOnlineFlow.value,
        ),
    )
    val uiState: StateFlow<HojeUiState> = _uiState.asStateFlow()

    init {
        observeDailyDiary()
        observePickerCatalogs()
        observeWater()
        observeTemplates()
        observeWorkoutSummary()
    }

    private fun observeWorkoutSummary() {
        val repo = workoutRepository ?: return
        viewModelScope.launch {
            repo.observeTodaySummary(_selectedDate.map { it.toString() }).collectLatest { summary ->
                _uiState.update { it.copy(workoutSummary = summary) }
            }
        }
    }

    private fun observeDailyDiary() {
        val entriesFlow: Flow<List<MealLogEntryEntity>> = _selectedDate.flatMapLatest { date ->
            diaryRepository.observeEntriesForDate(date.toString())
        }
        val goalFlow: Flow<DailyGoal?> = _selectedDate.flatMapLatest { date ->
            profileRepository.observeGoalForDate(date.toString())
        }

        viewModelScope.launch {
            combine(_selectedDate, entriesFlow, goalFlow, isOnlineFlow) { date, entries, goal, online ->
                val today = todayProvider()
                val resolvedGoal = goal ?: DEFAULT_GOAL
                val sections = MealType.entries.map { mealType ->
                    val mealEntries = entries.filter { it.mealType == mealType }
                    MealSectionUiState(
                        mealType = mealType,
                        entries = mealEntries,
                        totalKcal = mealEntries.sumOf { it.kcalConsumed }.roundToInt(),
                        totalProteinG = mealEntries.sumOf { it.proteinConsumedG }.roundToInt(),
                        totalCarbsG = mealEntries.sumOf { it.carbsConsumedG }.roundToInt(),
                        totalFatG = mealEntries.sumOf { it.fatConsumedG }.roundToInt(),
                    )
                }
                DailyDiarySnapshot(
                    selectedDate = date.toString(),
                    todayDate = today.toString(),
                    dateHeaderLabel = formatDateHeader(date, today),
                    isToday = date == today,
                    isOnline = online,
                    goal = resolvedGoal,
                    consumedKcal = entries.sumOf { it.kcalConsumed }.roundToInt(),
                    consumedProteinG = entries.sumOf { it.proteinConsumedG }.roundToInt(),
                    consumedCarbsG = entries.sumOf { it.carbsConsumedG }.roundToInt(),
                    consumedFatG = entries.sumOf { it.fatConsumedG }.roundToInt(),
                    mealSections = sections,
                )
            }.collectLatest { snapshot ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        selectedDate = snapshot.selectedDate,
                        todayDate = snapshot.todayDate,
                        dateHeaderLabel = snapshot.dateHeaderLabel,
                        isToday = snapshot.isToday,
                        isOnline = snapshot.isOnline,
                        goal = snapshot.goal,
                        consumedKcal = snapshot.consumedKcal,
                        consumedProteinG = snapshot.consumedProteinG,
                        consumedCarbsG = snapshot.consumedCarbsG,
                        consumedFatG = snapshot.consumedFatG,
                        mealSections = snapshot.mealSections,
                    )
                }
            }
        }
    }

    private fun observePickerCatalogs() {
        val today = todayProvider()
        val recentRecipeIdsFlow: Flow<List<Long>> = diaryRepository
            .observeEntriesForDateRange(
                startDate = today.minusDays(30).toString(),
                endDate = today.plusDays(1).toString(),
            )
            .map { entries ->
                entries
                    .asSequence()
                    .filter { it.entryType == LogEntryType.RECIPE && it.recipeId != null }
                    .sortedByDescending { it.loggedAt }
                    .mapNotNull { it.recipeId }
                    .distinct()
                    .take(8)
                    .toList()
            }

        viewModelScope.launch {
            combine(
                _searchQuery,
                _selectedFoodProteinType,
                recipeRepository.observeLibraryRecipes(),
                recentRecipeIdsFlow,
                foodRepository.observeAllFoods(),
            ) { query, proteinFilter, libraryRecipes, recentIds, allFoods ->
                val tokens = TextNormalizer.tokenize(query)
                val allPickerRecipes = libraryRecipes.map { item ->
                    PickerRecipeItem(
                        recipeWithIngredients = item,
                        breakdown = recipeRepository.calculateNutrition(item),
                    )
                }
                val filteredRecipes = if (tokens.isEmpty()) {
                    allPickerRecipes
                } else {
                    allPickerRecipes.filter { item ->
                        val normTitle = item.recipeWithIngredients.recipe.normalizedTitle
                            .ifBlank { TextNormalizer.normalize(item.recipeWithIngredients.recipe.title) }
                        tokens.all { token -> token in normTitle }
                    }
                }
                val favorites = allPickerRecipes.filter { it.recipeWithIngredients.recipe.isFavorite }
                val recipeById = allPickerRecipes.associateBy { it.recipeWithIngredients.recipe.id }
                val recents = recentIds.mapNotNull { recipeById[it] }

                val filteredFoods = allFoods.filter { food ->
                    val matchesProtein = proteinFilter == null ||
                        food.proteinType.equals(proteinFilter.name, ignoreCase = true)
                    val matchesQuery = FoodRepository.matchesSearchQuery(food, query)
                    matchesProtein && matchesQuery
                }.map { food ->
                    PickerFoodItem(
                        food = food,
                        householdMeasures = foodRepository.decodeMeasures(food.householdMeasuresJson),
                    )
                }

                PickerCatalogSnapshot(
                    query = query,
                    selectedProteinType = proteinFilter,
                    favorites = favorites,
                    recents = recents,
                    recipes = filteredRecipes,
                    foods = filteredFoods,
                )
            }.collectLatest { snapshot ->
                _uiState.update { state ->
                    state.copy(
                        pickerSearchQuery = snapshot.query,
                        selectedFoodProteinType = snapshot.selectedProteinType,
                        favoriteRecipes = snapshot.favorites,
                        recentRecipes = snapshot.recents,
                        libraryRecipes = snapshot.recipes,
                        filteredFoods = snapshot.foods,
                    )
                }
            }
        }
    }

    private fun observeWater() {
        val logsFlow = if (waterRepository != null) {
            _selectedDate.flatMapLatest { date ->
                waterRepository.observeLogsForDate(date.toString())
            }
        } else {
            flowOf(emptyList())
        }

        viewModelScope.launch {
            combine(logsFlow, profileRepository.observeProfile()) { logs, profile ->
                val resolvedGoal = profile?.let {
                    it.waterGoalMl ?: WaterGoalCalculator.calculateDailyGoalMl(it.weightKg)
                } ?: 2000
                WaterSnapshot(
                    consumedMl = logs.sumOf { it.amountMl },
                    goalMl = resolvedGoal,
                    isAutoGoal = profile?.waterGoalMl == null,
                    canUndo = logs.isNotEmpty(),
                )
            }.collectLatest { water ->
                _uiState.update { state ->
                    state.copy(
                        waterConsumedMl = water.consumedMl,
                        waterGoalMl = water.goalMl,
                        isWaterGoalAuto = water.isAutoGoal,
                        canUndoWater = water.canUndo,
                    )
                }
            }
        }
    }

    private fun observeTemplates() {
        val repo = mealTemplateRepository ?: return
        viewModelScope.launch {
            repo.observeTemplates().collectLatest { templates ->
                _uiState.update { it.copy(mealTemplates = templates) }
            }
        }
    }

    fun selectDate(dateString: String) {
        val parsed = parseDateOrNull(dateString) ?: return
        _selectedDate.value = parsed
    }

    fun previousDay() {
        _selectedDate.value = _selectedDate.value.minusDays(1)
    }

    fun nextDay() {
        _selectedDate.value = _selectedDate.value.plusDays(1)
    }

    fun goToToday() {
        _selectedDate.value = todayProvider()
    }

    fun onPickerSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onFoodProteinFilterChange(proteinType: ProteinType?) {
        _selectedFoodProteinType.value = proteinType
    }

    fun clearMessages() {
        _uiState.update { it.copy(feedbackMessage = null, validationError = null) }
    }

    /** Registra consumo de água (1..5000 ml) na data selecionada. */
    fun addWater(amountMl: Int): Boolean {
        if (amountMl !in 1..5000) {
            _uiState.update { it.copy(validationError = "Informe uma quantidade de água entre 1 e 5000 ml.") }
            return false
        }
        val repo = waterRepository ?: return false
        val targetDate = _selectedDate.value.toString()
        _uiState.update { it.copy(validationError = null) }
        viewModelScope.launch {
            repo.addWater(date = targetDate, amountMl = amountMl)
            _uiState.update { it.copy(feedbackMessage = "+$amountMl ml de água registrado.") }
        }
        return true
    }

    /** Desfaz o registro de água mais recente da data selecionada. */
    fun undoLastWater() {
        val repo = waterRepository ?: return
        val targetDate = _selectedDate.value.toString()
        viewModelScope.launch {
            val removed = repo.undoLastWater(targetDate)
            if (removed) {
                _uiState.update { it.copy(feedbackMessage = "Último registro de água desfeito.") }
            }
        }
    }

    fun copyMealFromYesterday(mealType: MealType) {
        val yesterday = _selectedDate.value.minusDays(1).toString()
        copyMealFromDate(
            sourceDate = yesterday,
            sourceMealType = mealType,
            targetMealType = mealType,
        )
    }

    fun copyMealFromDate(
        sourceDate: String,
        sourceMealType: MealType,
        targetMealType: MealType,
    ) {
        val targetDate = _selectedDate.value.toString()
        if (sourceDate == targetDate && sourceMealType == targetMealType) {
            _uiState.update { it.copy(validationError = "Escolha outra data ou refeição para copiar.") }
            return
        }
        _uiState.update { it.copy(validationError = null) }
        viewModelScope.launch {
            val copiedCount = diaryRepository.copyMeal(
                sourceDate = sourceDate,
                sourceMealType = sourceMealType,
                targetDate = targetDate,
                targetMealType = targetMealType,
            )
            _uiState.update {
                it.copy(
                    feedbackMessage = if (copiedCount == 0) {
                        "Nenhum item encontrado em ${sourceMealType.labelPtBr} nessa data."
                    } else {
                        "$copiedCount item(ns) copiado(s) para ${targetMealType.labelPtBr}."
                    },
                )
            }
        }
    }

    fun loadCopyPreview(sourceDate: String, sourceMealType: MealType) {
        viewModelScope.launch {
            val preview = diaryRepository.getEntriesForDate(sourceDate)
                .filter { it.mealType == sourceMealType }
            _uiState.update { it.copy(copyPreviewEntries = preview) }
        }
    }

    fun saveMealAsTemplate(name: String, mealType: MealType): Boolean {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            _uiState.update { it.copy(validationError = "Informe um nome para a refeição padrão.") }
            return false
        }
        val repo = mealTemplateRepository ?: return false
        val targetDate = _selectedDate.value.toString()
        _uiState.update { it.copy(validationError = null) }
        viewModelScope.launch {
            val entries = diaryRepository.getEntriesForDate(targetDate).filter { it.mealType == mealType }
            if (entries.isEmpty()) {
                _uiState.update {
                    it.copy(validationError = "Não há itens em ${mealType.labelPtBr} para salvar como padrão.")
                }
            } else {
                repo.saveFromEntries(
                    name = cleanName,
                    defaultMealType = mealType,
                    entries = entries,
                )
                _uiState.update { it.copy(feedbackMessage = "Padrão \"$cleanName\" salvo!") }
            }
        }
        return true
    }

    fun applyMealTemplate(templateId: Long, targetMealType: MealType) {
        val repo = mealTemplateRepository ?: return
        val targetDate = _selectedDate.value.toString()
        viewModelScope.launch {
            val template = repo.getTemplate(templateId) ?: return@launch
            diaryRepository.applyTemplate(
                template = template,
                targetDate = targetDate,
                targetMealType = targetMealType,
            )
            _uiState.update {
                it.copy(feedbackMessage = "Padrão \"${template.template.name}\" aplicado em ${targetMealType.labelPtBr}.")
            }
        }
    }

    fun deleteMealTemplate(templateId: Long) {
        val repo = mealTemplateRepository ?: return
        viewModelScope.launch {
            repo.deleteTemplate(templateId)
            _uiState.update { it.copy(feedbackMessage = "Refeição padrão removida.") }
        }
    }

    fun loadRecentEntriesForMeal(mealType: MealType) {
        viewModelScope.launch {
            val recent = diaryRepository.getRecentEntriesForMeal(mealType = mealType, limit = 8)
            _uiState.update { it.copy(recentEntriesForActiveMeal = recent) }
        }
    }

    fun relogRecentEntry(entry: MealLogEntryEntity, targetMealType: MealType) {
        val targetDate = _selectedDate.value.toString()
        viewModelScope.launch {
            diaryRepository.logDirectSnapshot(
                date = targetDate,
                mealType = targetMealType,
                title = entry.titleSnapshot,
                nutrition = NutritionSummary(
                    kcal = entry.kcalConsumed,
                    proteinG = entry.proteinConsumedG,
                    carbsG = entry.carbsConsumedG,
                    fatG = entry.fatConsumedG,
                    fiberG = entry.fiberConsumedG,
                ),
                amountInGrams = entry.amountInGrams,
                displayUnit = entry.displayUnit,
                displayQuantity = entry.displayQuantity,
                foodItemId = entry.foodItemId,
                recipeId = entry.recipeId,
                servingsConsumed = entry.servingsConsumed,
                entryType = entry.entryType,
            )
            _uiState.update {
                it.copy(feedbackMessage = "\"${entry.titleSnapshot}\" registrado em ${targetMealType.labelPtBr}.")
            }
        }
    }

    /** Registra uma receita no diário garantindo porções estritamente positivas (`> 0.0`). */
    fun logRecipe(
        mealType: MealType,
        recipeId: Long,
        servingsConsumed: Double,
    ): Boolean {
        if (!servingsConsumed.isFinite() || servingsConsumed <= 0.0) {
            _uiState.update { it.copy(validationError = "Informe uma quantidade de porções maior que zero.") }
            return false
        }
        val targetDate = _selectedDate.value.toString()
        _uiState.update { it.copy(validationError = null) }
        viewModelScope.launch {
            diaryRepository.logRecipe(
                date = targetDate,
                mealType = mealType,
                recipeId = recipeId,
                servingsConsumed = servingsConsumed,
            )
            _uiState.update { it.copy(feedbackMessage = "Receita registrada em ${mealType.labelPtBr}.") }
        }
        return true
    }

    /** Registra um alimento avulso no diário garantindo peso/medida estritamente positivos (`> 0.0`). */
    fun logFood(
        mealType: MealType,
        foodItemId: Long,
        amountInGrams: Double,
        displayUnit: String? = "g",
        displayQuantity: Double? = amountInGrams,
    ): Boolean {
        if (!isValidPositiveAmount(amountInGrams, displayQuantity)) {
            _uiState.update { it.copy(validationError = "Informe uma quantidade maior que zero.") }
            return false
        }
        val targetDate = _selectedDate.value.toString()
        _uiState.update { it.copy(validationError = null) }
        viewModelScope.launch {
            diaryRepository.logFood(
                date = targetDate,
                mealType = mealType,
                foodItemId = foodItemId,
                amountInGrams = amountInGrams,
                displayUnit = displayUnit,
                displayQuantity = displayQuantity,
            )
            _uiState.update { it.copy(feedbackMessage = "Alimento registrado em ${mealType.labelPtBr}.") }
        }
        return true
    }

    /** Atualiza porções de receita registrada sem nunca permitir zerar o snapshot (`> 0.0`). */
    fun updateRecipeEntryServings(
        entryId: Long,
        servingsConsumed: Double,
    ): Boolean {
        if (!servingsConsumed.isFinite() || servingsConsumed <= 0.0) {
            _uiState.update { it.copy(validationError = "Informe uma quantidade de porções maior que zero.") }
            return false
        }
        _uiState.update { it.copy(validationError = null) }
        viewModelScope.launch {
            diaryRepository.updateEntryPortion(
                entryId = entryId,
                servingsConsumed = servingsConsumed,
                displayUnit = "porção",
                displayQuantity = servingsConsumed,
            )
            _uiState.update { it.copy(feedbackMessage = "Porção atualizada.") }
        }
        return true
    }

    /** Atualiza quantidade de alimento registrado sem nunca permitir zerar o snapshot (`> 0.0`). */
    fun updateFoodEntryAmount(
        entryId: Long,
        amountInGrams: Double,
        displayUnit: String? = "g",
        displayQuantity: Double? = amountInGrams,
    ): Boolean {
        if (!isValidPositiveAmount(amountInGrams, displayQuantity)) {
            _uiState.update { it.copy(validationError = "Informe uma quantidade maior que zero.") }
            return false
        }
        _uiState.update { it.copy(validationError = null) }
        viewModelScope.launch {
            diaryRepository.updateEntryPortion(
                entryId = entryId,
                amountInGrams = amountInGrams,
                displayUnit = displayUnit,
                displayQuantity = displayQuantity,
            )
            _uiState.update { it.copy(feedbackMessage = "Quantidade atualizada.") }
        }
        return true
    }

    fun deleteEntry(entryId: Long) {
        viewModelScope.launch {
            diaryRepository.deleteEntry(entryId)
            _uiState.update { it.copy(feedbackMessage = "Item removido do diário.") }
        }
    }

    fun createCustomFood(
        name: String,
        kcalPer100g: Double,
        proteinPer100g: Double,
        carbsPer100g: Double,
        fatPer100g: Double,
        fiberPer100g: Double,
        unitName: String?,
        unitGrams: Double?,
    ) {
        viewModelScope.launch {
            val measures = if (!unitName.isNullOrBlank() && unitGrams != null && unitGrams > 0.0) {
                listOf(HouseholdMeasure(name = unitName.trim(), grams = unitGrams))
            } else {
                emptyList()
            }
            foodRepository.createCustomFood(
                name = name,
                kcalPer100g = kcalPer100g,
                proteinPer100g = proteinPer100g,
                carbsPer100g = carbsPer100g,
                fatPer100g = fatPer100g,
                fiberPer100g = fiberPer100g,
                householdMeasures = measures,
            )
            _uiState.update { it.copy(feedbackMessage = "Alimento \"${name.trim()}\" cadastrado!") }
        }
    }

    suspend fun getMeasuresForFood(foodItemId: Long): List<HouseholdMeasure> {
        val food = foodRepository.getById(foodItemId) ?: return emptyList()
        return foodRepository.decodeMeasures(food.householdMeasuresJson)
    }

    private fun isValidPositiveAmount(amountInGrams: Double, displayQuantity: Double?): Boolean {
        if (!amountInGrams.isFinite() || amountInGrams <= 0.0) return false
        if (displayQuantity != null && (!displayQuantity.isFinite() || displayQuantity <= 0.0)) return false
        return true
    }

    private fun parseDateOrNull(raw: String?): LocalDate? =
        raw?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private data class DailyDiarySnapshot(
        val selectedDate: String,
        val todayDate: String,
        val dateHeaderLabel: String,
        val isToday: Boolean,
        val isOnline: Boolean,
        val goal: DailyGoal,
        val consumedKcal: Int,
        val consumedProteinG: Int,
        val consumedCarbsG: Int,
        val consumedFatG: Int,
        val mealSections: List<MealSectionUiState>,
    )

    private data class PickerCatalogSnapshot(
        val query: String,
        val selectedProteinType: ProteinType?,
        val favorites: List<PickerRecipeItem>,
        val recents: List<PickerRecipeItem>,
        val recipes: List<PickerRecipeItem>,
        val foods: List<PickerFoodItem>,
    )

    private data class WaterSnapshot(
        val consumedMl: Int,
        val goalMl: Int,
        val isAutoGoal: Boolean,
        val canUndo: Boolean,
    )

    companion object {
        private val DEFAULT_GOAL = DailyGoal(2000, 150, 200, 67)
        private val MONTH_ABBR = listOf(
            "Jan", "Fev", "Mar", "Abr", "Mai", "Jun",
            "Jul", "Ago", "Set", "Out", "Nov", "Dez",
        )
        private val DAY_ABBR = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")

        fun formatDateHeader(selected: LocalDate, today: LocalDate): String {
            val month = MONTH_ABBR[selected.monthValue - 1]
            val dayTwoDigits = "%02d".format(selected.dayOfMonth)
            return when {
                selected == today -> "Hoje, $dayTwoDigits $month"
                selected == today.minusDays(1) -> "Ontem, $dayTwoDigits $month"
                selected == today.plusDays(1) -> "Amanhã, $dayTwoDigits $month"
                selected.year == today.year -> {
                    val dow = DAY_ABBR[selected.dayOfWeek.value - 1]
                    "$dow, $dayTwoDigits $month"
                }
                else -> "$dayTwoDigits $month ${selected.year}"
            }
        }
    }
}
