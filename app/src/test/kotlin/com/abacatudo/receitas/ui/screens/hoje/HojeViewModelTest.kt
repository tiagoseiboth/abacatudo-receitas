package com.abacatudo.receitas.ui.screens.hoje

import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.GoalHistoryDao
import com.abacatudo.receitas.data.local.dao.MealLogDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.dao.UserProfileDao
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.GoalHistoryEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.local.entity.UserProfileEntity
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.data.repository.MealTemplateRepository
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.data.repository.WaterRepository
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.testutil.InMemoryMealTemplateDao
import com.abacatudo.receitas.testutil.InMemoryWaterLogDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class HojeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var mealLogDao: InMemoryMealLogDao
    private lateinit var recipeDao: InMemoryRecipeDao
    private lateinit var foodDao: InMemoryFoodItemDao
    private lateinit var profileDao: InMemoryUserProfileDao
    private lateinit var goalHistoryDao: InMemoryGoalHistoryDao
    private lateinit var waterLogDao: InMemoryWaterLogDao
    private lateinit var mealTemplateDao: InMemoryMealTemplateDao
    private lateinit var isOnlineFlow: MutableStateFlow<Boolean>

    private lateinit var diaryRepository: DiaryRepository
    private lateinit var recipeRepository: RecipeRepository
    private lateinit var foodRepository: FoodRepository
    private lateinit var profileRepository: ProfileRepository
    private lateinit var waterRepository: WaterRepository
    private lateinit var mealTemplateRepository: MealTemplateRepository

    private val fixedToday = LocalDate.of(2026, 12, 2)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Before
    fun setup() {
        mealLogDao = InMemoryMealLogDao()
        recipeDao = InMemoryRecipeDao()
        foodDao = InMemoryFoodItemDao()
        profileDao = InMemoryUserProfileDao(
            UserProfileEntity(
                id = 1,
                sex = BiologicalSex.FEMALE,
                age = 28,
                heightCm = 165,
                weightKg = 64.0,
                activityLevel = ActivityLevel.MODERATE,
                goalPace = GoalPace.MODERATE_500,
                useAutoGoal = false,
                calorieGoal = 1750,
                proteinGoalG = 130,
                carbsGoalG = 175,
                fatGoalG = 58,
                onboardingCompleted = true,
            ),
        )
        goalHistoryDao = InMemoryGoalHistoryDao(
            listOf(
                GoalHistoryEntity("2026-11-01", 2000, 140, 200, 70),
                GoalHistoryEntity("2026-12-01", 1750, 130, 175, 58),
            ),
        )
        isOnlineFlow = MutableStateFlow(true)

        diaryRepository = DiaryRepository(mealLogDao, recipeDao, foodDao)
        recipeRepository = RecipeRepository(recipeDao)
        foodRepository = FoodRepository(foodDao, json)
        profileRepository = ProfileRepository(profileDao, goalHistoryDao)
        waterLogDao = InMemoryWaterLogDao()
        mealTemplateDao = InMemoryMealTemplateDao()
        waterRepository = WaterRepository(waterLogDao)
        mealTemplateRepository = MealTemplateRepository(mealTemplateDao)
    }

    private fun createViewModel(initialDate: String? = null): HojeViewModel = HojeViewModel(
        diaryRepository = diaryRepository,
        recipeRepository = recipeRepository,
        foodRepository = foodRepository,
        profileRepository = profileRepository,
        isOnlineFlow = isOnlineFlow,
        initialDate = initialDate,
        todayProvider = { fixedToday },
        waterRepository = waterRepository,
        mealTemplateRepository = mealTemplateRepository,
    )

    @Test
    fun `initializes with initialDate and resolves historical goal for that date`() = runTest {
        val viewModel = createViewModel(initialDate = "2026-11-29")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("2026-11-29", state.selectedDate)
        assertFalse(state.isToday)
        assertEquals(2000, state.goal.calorieGoal)
        assertEquals(140, state.goal.proteinGoalG)
    }

    @Test
    fun `previousDay nextDay and goToToday update selectedDate and entries`() = runTest {
        val foodId = insertSampleFood("Banana prata", kcalPer100g = 98.0, proteinPer100g = 1.3, carbsPer100g = 26.0, fatPer100g = 0.1)
        diaryRepository.logFood("2026-12-01", MealType.BREAKFAST, foodId, amountInGrams = 100.0)

        val viewModel = createViewModel()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isToday)
        assertEquals("Hoje, 02 Dez", viewModel.uiState.value.dateHeaderLabel)
        assertEquals(0, viewModel.uiState.value.consumedKcal)

        viewModel.previousDay()
        advanceUntilIdle()

        assertEquals("2026-12-01", viewModel.uiState.value.selectedDate)
        assertEquals("Ontem, 01 Dez", viewModel.uiState.value.dateHeaderLabel)
        assertFalse(viewModel.uiState.value.isToday)
        assertEquals(98, viewModel.uiState.value.consumedKcal)
        assertEquals(1750, viewModel.uiState.value.goal.calorieGoal)

        viewModel.previousDay()
        advanceUntilIdle()
        assertEquals("2026-11-30", viewModel.uiState.value.selectedDate)
        assertEquals(2000, viewModel.uiState.value.goal.calorieGoal)

        viewModel.nextDay()
        advanceUntilIdle()
        assertEquals("2026-12-01", viewModel.uiState.value.selectedDate)

        viewModel.goToToday()
        advanceUntilIdle()
        assertEquals("2026-12-02", viewModel.uiState.value.selectedDate)
        assertTrue(viewModel.uiState.value.isToday)
    }

    @Test
    fun `reflects connectivity state changes from isOnlineFlow`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isOnline)

        isOnlineFlow.value = false
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isOnline)
    }

    @Test
    fun `logs library recipe with positive servings and updates meal totals`() = runTest {
        val recipeId = insertSampleRecipe(
            title = "Omelete Proteica",
            servingsYield = 2.0,
            totalKcal = 400.0,
            totalProtein = 36.0,
            totalCarbs = 8.0,
            totalFat = 24.0,
        )
        val viewModel = createViewModel()
        advanceUntilIdle()

        val success = viewModel.logRecipe(
            mealType = MealType.BREAKFAST,
            recipeId = recipeId,
            servingsConsumed = 1.5,
        )
        advanceUntilIdle()

        assertTrue(success)
        val state = viewModel.uiState.value
        assertEquals(300, state.consumedKcal)
        assertEquals(27, state.consumedProteinG)
        assertEquals(6, state.consumedCarbsG)
        assertEquals(18, state.consumedFatG)

        val breakfast = state.mealSections.first { it.mealType == MealType.BREAKFAST }
        assertEquals(1, breakfast.entries.size)
        assertEquals(LogEntryType.RECIPE, breakfast.entries.first().entryType)
        assertEquals(300, breakfast.totalKcal)
    }

    @Test
    fun `rejects zero or negative servings when logging or editing recipe entry`() = runTest {
        val recipeId = insertSampleRecipe(
            title = "Vitamina de Abacate",
            servingsYield = 1.0,
            totalKcal = 320.0,
            totalProtein = 10.0,
            totalCarbs = 24.0,
            totalFat = 20.0,
        )
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertFalse(viewModel.logRecipe(MealType.SNACKS, recipeId, 0.0))
        assertNotNull(viewModel.uiState.value.validationError)
        assertFalse(viewModel.logRecipe(MealType.SNACKS, recipeId, -1.0))
        assertEquals(0, diaryRepository.getEntriesForDate("2026-12-02").size)

        assertTrue(viewModel.logRecipe(MealType.SNACKS, recipeId, 1.0))
        advanceUntilIdle()

        val entry = diaryRepository.getEntriesForDate("2026-12-02").single()
        assertFalse(viewModel.updateRecipeEntryServings(entry.id, 0.0))
        assertNotNull(viewModel.uiState.value.validationError)
        assertFalse(viewModel.updateRecipeEntryServings(entry.id, -0.5))
        advanceUntilIdle()

        val preserved = diaryRepository.getEntriesForDate("2026-12-02").single()
        assertEquals(1.0, preserved.servingsConsumed ?: 0.0, 0.001)
        assertEquals(320.0, preserved.kcalConsumed, 0.01)

        assertTrue(viewModel.updateRecipeEntryServings(entry.id, 1.5))
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.validationError)
        val updated = diaryRepository.getEntriesForDate("2026-12-02").single()
        assertEquals(1.5, updated.servingsConsumed ?: 0.0, 0.001)
        assertEquals(480.0, updated.kcalConsumed, 0.01)
    }

    @Test
    fun `logs food by grams or household measure and rejects non-positive amount`() = runTest {
        val foodId = insertSampleFood(
            name = "Aveia em flocos",
            kcalPer100g = 400.0,
            proteinPer100g = 14.0,
            carbsPer100g = 66.0,
            fatPer100g = 8.0,
            measures = listOf(HouseholdMeasure("colher de sopa", 15.0)),
        )
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertFalse(viewModel.logFood(MealType.BREAKFAST, foodId, amountInGrams = 0.0))
        assertNotNull(viewModel.uiState.value.validationError)

        assertTrue(
            viewModel.logFood(
                mealType = MealType.BREAKFAST,
                foodItemId = foodId,
                amountInGrams = 30.0,
                displayUnit = "colher de sopa",
                displayQuantity = 2.0,
            ),
        )
        advanceUntilIdle()

        val entry = diaryRepository.getEntriesForDate("2026-12-02").single()
        assertEquals(LogEntryType.FOOD, entry.entryType)
        assertEquals(120.0, entry.kcalConsumed, 0.01)
        assertEquals("colher de sopa", entry.displayUnit)
        assertEquals(2.0, entry.displayQuantity ?: 0.0, 0.001)

        assertFalse(viewModel.updateFoodEntryAmount(entry.id, amountInGrams = 0.0))
        advanceUntilIdle()
        assertEquals(30.0, diaryRepository.getEntriesForDate("2026-12-02").single().amountInGrams ?: 0.0, 0.001)

        assertTrue(
            viewModel.updateFoodEntryAmount(
                entryId = entry.id,
                amountInGrams = 45.0,
                displayUnit = "colher de sopa",
                displayQuantity = 3.0,
            ),
        )
        advanceUntilIdle()
        val updated = diaryRepository.getEntriesForDate("2026-12-02").single()
        assertEquals(180.0, updated.kcalConsumed, 0.01)
        assertEquals(45.0, updated.amountInGrams ?: 0.0, 0.001)
    }

    @Test
    fun `search filters recipes and foods ignoring accents and createCustomFood inserts item`() = runTest {
        insertSampleFood("Feijão carioca cozido", 76.0, 4.8, 13.6, 0.5)
        insertSampleFood("Arroz integral", 124.0, 2.6, 25.8, 1.0)
        insertSampleRecipe("Frango Grelhado com Limão", 2.0, 320.0, 50.0, 4.0, 10.0)
        insertSampleRecipe("Salada Tropical", 1.0, 180.0, 4.0, 20.0, 9.0, isFavorite = true)

        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.libraryRecipes.size)
        assertEquals(1, viewModel.uiState.value.favoriteRecipes.size)
        assertEquals(2, viewModel.uiState.value.filteredFoods.size)

        viewModel.onPickerSearchQueryChange("feijao")
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.filteredFoods.size)
        assertEquals("Feijão carioca cozido", viewModel.uiState.value.filteredFoods.first().food.name)
        assertEquals(0, viewModel.uiState.value.libraryRecipes.size)

        viewModel.onPickerSearchQueryChange("limao")
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.libraryRecipes.size)
        assertEquals("Frango Grelhado com Limão", viewModel.uiState.value.libraryRecipes.first().recipeWithIngredients.recipe.title)

        viewModel.onPickerSearchQueryChange("")
        viewModel.createCustomFood(
            name = "Granola Sem Açúcar",
            kcalPer100g = 420.0,
            proteinPer100g = 11.0,
            carbsPer100g = 62.0,
            fatPer100g = 14.0,
            fiberPer100g = 9.0,
            unitName = "xícara",
            unitGrams = 60.0,
        )
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.filteredFoods.size)
    }

    @Test
    fun `deleteEntry removes logged item and updates daily totals`() = runTest {
        val foodId = insertSampleFood("Ovo cozido", 146.0, 13.3, 0.6, 9.5)
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.logFood(MealType.LUNCH, foodId, 100.0)
        advanceUntilIdle()
        assertEquals(146, viewModel.uiState.value.consumedKcal)

        val entryId = diaryRepository.getEntriesForDate("2026-12-02").single().id
        viewModel.deleteEntry(entryId)
        advanceUntilIdle()

        assertEquals(0, viewModel.uiState.value.consumedKcal)
        assertTrue(diaryRepository.getEntriesForDate("2026-12-02").isEmpty())
    }

    @Test
    fun `water tracker calculates auto goal from weight, logs water and supports undo`() = runTest {
        val profile = profileDao.getProfile()!!.copy(weightKg = 70.0, waterGoalMl = null)
        profileDao.upsert(profile)

        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(2450, viewModel.uiState.value.waterGoalMl)
        assertTrue(viewModel.uiState.value.isWaterGoalAuto)
        assertEquals(0, viewModel.uiState.value.waterConsumedMl)
        assertFalse(viewModel.uiState.value.canUndoWater)

        assertFalse(viewModel.addWater(0))
        assertNotNull(viewModel.uiState.value.validationError)

        assertTrue(viewModel.addWater(200))
        assertTrue(viewModel.addWater(300))
        assertTrue(viewModel.addWater(500))
        advanceUntilIdle()

        assertEquals(1000, viewModel.uiState.value.waterConsumedMl)
        assertTrue(viewModel.uiState.value.canUndoWater)

        viewModel.undoLastWater()
        advanceUntilIdle()
        assertEquals(500, viewModel.uiState.value.waterConsumedMl)
    }

    @Test
    fun `copies meal from yesterday or specific date creating independent snapshots`() = runTest {
        val foodId = insertSampleFood("Frango grelhado", 159.0, 32.0, 0.0, 2.5)
        diaryRepository.logFood("2026-12-01", MealType.LUNCH, foodId, amountInGrams = 150.0, loggedAt = 500L)

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.copyMealFromYesterday(MealType.LUNCH)
        advanceUntilIdle()

        val copiedEntries = diaryRepository.getEntriesForDate("2026-12-02")
        assertEquals(1, copiedEntries.size)
        assertEquals(MealType.LUNCH, copiedEntries.single().mealType)
        assertEquals("Frango grelhado", copiedEntries.single().titleSnapshot)
        assertTrue(copiedEntries.single().loggedAt > 500L)

        viewModel.copyMealFromDate("2026-12-01", MealType.LUNCH, MealType.DINNER)
        advanceUntilIdle()
        assertEquals(2, diaryRepository.getEntriesForDate("2026-12-02").size)
        assertEquals(1, diaryRepository.getEntriesForDate("2026-12-02").count { it.mealType == MealType.DINNER })
    }

    @Test
    fun `saves meal as template, applies and deletes template`() = runTest {
        val foodId = insertSampleFood("Iogurte natural", 61.0, 3.5, 4.7, 3.0)
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.logFood(MealType.BREAKFAST, foodId, 200.0)
        advanceUntilIdle()

        assertTrue(viewModel.saveMealAsTemplate("Café proteico", MealType.BREAKFAST))
        advanceUntilIdle()

        val templates = viewModel.uiState.value.mealTemplates
        assertEquals(1, templates.size)
        assertEquals("Café proteico", templates.single().template.name)

        viewModel.applyMealTemplate(templates.single().template.id, MealType.SNACKS)
        advanceUntilIdle()

        val snacks = diaryRepository.getEntriesForDate("2026-12-02").filter { it.mealType == MealType.SNACKS }
        assertEquals(1, snacks.size)
        assertEquals("Iogurte natural", snacks.single().titleSnapshot)

        viewModel.deleteMealTemplate(templates.single().template.id)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.mealTemplates.isEmpty())
    }

    @Test
    fun `filters foods by protein type and loads or relogs recent entries`() = runTest {
        val fishId = foodDao.insert(
            FoodItemEntity(
                name = "Filé de tilápia grelhado",
                normalizedName = "file de tilapia grelhado",
                kcalPer100g = 128.0,
                proteinPer100g = 26.0,
                carbsPer100g = 0.0,
                fatPer100g = 2.7,
                fiberPer100g = 0.0,
                householdMeasuresJson = "[]",
                isCustom = false,
                createdAt = 1000L,
                category = "Peixes",
                proteinType = ProteinType.PEIXE.name,
            ),
        )
        insertSampleFood("Pão francês", 300.0, 8.0, 58.0, 3.0)
        diaryRepository.logFood("2026-11-30", MealType.DINNER, fishId, 150.0, loggedAt = 9000L)

        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.filteredFoods.size)
        viewModel.onFoodProteinFilterChange(ProteinType.PEIXE)
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.filteredFoods.size)
        assertEquals("Filé de tilápia grelhado", viewModel.uiState.value.filteredFoods.single().food.name)

        viewModel.loadRecentEntriesForMeal(MealType.DINNER)
        advanceUntilIdle()
        val recents = viewModel.uiState.value.recentEntriesForActiveMeal
        assertEquals(1, recents.size)

        viewModel.relogRecentEntry(recents.single(), MealType.DINNER)
        advanceUntilIdle()
        val todayEntries = diaryRepository.getEntriesForDate("2026-12-02")
        assertEquals(1, todayEntries.size)
        assertEquals("Filé de tilápia grelhado", todayEntries.single().titleSnapshot)
    }

    @Test
    fun `finds scanned product by brand, barcode and hyphenless query and shows again after resetting protein filter`() = runTest {
        foodDao.insert(
            FoodItemEntity(
                name = "Iogurte Grego Natural",
                normalizedName = com.abacatudo.receitas.domain.parser.TextNormalizer.normalize("Iogurte Grego Natural"),
                kcalPer100g = 90.0,
                proteinPer100g = 5.5,
                carbsPer100g = 8.0,
                fatPer100g = 4.0,
                fiberPer100g = 0.0,
                householdMeasuresJson = "[]",
                isCustom = true,
                createdAt = 2000L,
                category = "Industrializados",
                proteinType = null,
                barcode = "7891999000111",
                brand = "Vigor",
            ),
        )
        foodDao.insert(
            FoodItemEntity(
                name = "Coca-Cola Zero",
                normalizedName = com.abacatudo.receitas.domain.parser.TextNormalizer.normalize("Coca-Cola Zero"),
                kcalPer100g = 0.0,
                proteinPer100g = 0.0,
                carbsPer100g = 0.0,
                fatPer100g = 0.0,
                fiberPer100g = 0.0,
                householdMeasuresJson = "[]",
                isCustom = true,
                createdAt = 3000L,
                category = "Industrializados",
                proteinType = null,
                barcode = "7894900027013",
                brand = "Coca-Cola",
            ),
        )

        val viewModel = createViewModel()
        advanceUntilIdle()

        // Search by brand
        viewModel.onPickerSearchQueryChange("vigor")
        advanceUntilIdle()
        assertEquals(listOf("Iogurte Grego Natural"), viewModel.uiState.value.filteredFoods.map { it.food.name })

        // Search by name + brand
        viewModel.onPickerSearchQueryChange("iogurte vigor")
        advanceUntilIdle()
        assertEquals(listOf("Iogurte Grego Natural"), viewModel.uiState.value.filteredFoods.map { it.food.name })

        // Search by EAN
        viewModel.onPickerSearchQueryChange("7891999000111")
        advanceUntilIdle()
        assertEquals(listOf("Iogurte Grego Natural"), viewModel.uiState.value.filteredFoods.map { it.food.name })

        // Search without hyphen
        viewModel.onPickerSearchQueryChange("cocacola")
        advanceUntilIdle()
        assertEquals(listOf("Coca-Cola Zero"), viewModel.uiState.value.filteredFoods.map { it.food.name })

        // Protein filter hides custom item with proteinType = null, resetting shows it again
        viewModel.onPickerSearchQueryChange("")
        viewModel.onFoodProteinFilterChange(ProteinType.AVES)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.filteredFoods.isEmpty())

        viewModel.onFoodProteinFilterChange(null)
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.filteredFoods.size)
    }

    private suspend fun insertSampleFood(
        name: String,
        kcalPer100g: Double,
        proteinPer100g: Double,
        carbsPer100g: Double,
        fatPer100g: Double,
        measures: List<HouseholdMeasure> = emptyList(),
    ): Long = foodDao.insert(
        FoodItemEntity(
            name = name,
            normalizedName = com.abacatudo.receitas.domain.parser.TextNormalizer.normalize(name),
            kcalPer100g = kcalPer100g,
            proteinPer100g = proteinPer100g,
            carbsPer100g = carbsPer100g,
            fatPer100g = fatPer100g,
            fiberPer100g = 2.0,
            householdMeasuresJson = json.encodeToString(measures),
            isCustom = false,
            createdAt = 1000L,
        ),
    )

    private suspend fun insertSampleRecipe(
        title: String,
        servingsYield: Double,
        totalKcal: Double,
        totalProtein: Double,
        totalCarbs: Double,
        totalFat: Double,
        isFavorite: Boolean = false,
    ): Long {
        val id = recipeDao.insertRecipe(
            RecipeEntity(
                title = title,
                normalizedTitle = com.abacatudo.receitas.domain.parser.TextNormalizer.normalize(title),
                servingsYield = servingsYield,
                prepInstructions = "Prepare e sirva.",
                source = RecipeSource.MANUAL,
                isInLibrary = true,
                isFavorite = isFavorite,
                createdAt = 1000L,
                updatedAt = 2000L,
            ),
        )
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(
                    recipeId = id,
                    foodItemId = null,
                    displayName = "Base",
                    amountInGrams = 100.0,
                    displayUnit = "g",
                    displayQuantity = 100.0,
                    kcalTotal = totalKcal,
                    proteinTotalG = totalProtein,
                    carbsTotalG = totalCarbs,
                    fatTotalG = totalFat,
                    fiberTotalG = 2.0,
                    resolutionStatus = IngredientResolutionStatus.MATCHED_TACO,
                ),
            ),
        )
        return id
    }

    class MainDispatcherRule : TestWatcher() {
        private val dispatcher = StandardTestDispatcher()

        override fun starting(description: Description) {
            Dispatchers.setMain(dispatcher)
        }

        override fun finished(description: Description) {
            Dispatchers.resetMain()
        }
    }

    private class InMemoryUserProfileDao(initial: UserProfileEntity?) : UserProfileDao {
        private val profile = MutableStateFlow(initial)
        override fun observeProfile(): Flow<UserProfileEntity?> = profile
        override suspend fun getProfile(): UserProfileEntity? = profile.value
        override suspend fun upsert(profile: UserProfileEntity) {
            this.profile.value = profile
        }
    }

    private class InMemoryGoalHistoryDao(initial: List<GoalHistoryEntity>) : GoalHistoryDao {
        private val entries = MutableStateFlow(initial)
        override fun observeAll(): Flow<List<GoalHistoryEntity>> = entries
        override suspend fun getAll(): List<GoalHistoryEntity> = entries.value
        override suspend fun upsert(entry: GoalHistoryEntity) {
            entries.value = (entries.value.filterNot { it.effectiveDate == entry.effectiveDate } + entry)
                .sortedBy { it.effectiveDate }
        }
    }

    private class InMemoryFoodItemDao : FoodItemDao {
        private var nextId = 1L
        private val items = MutableStateFlow<List<FoodItemEntity>>(emptyList())
        override fun observeAll(): Flow<List<FoodItemEntity>> = items
        override fun searchByNormalizedName(query: String): Flow<List<FoodItemEntity>> =
            items.map { list -> list.filter { query in it.normalizedName } }
        override suspend fun getAll(): List<FoodItemEntity> = items.value
        override suspend fun getById(id: Long): FoodItemEntity? = items.value.firstOrNull { it.id == id }
        override suspend fun getByExactName(name: String): FoodItemEntity? = items.value.firstOrNull { it.name == name }
        override suspend fun getByNormalizedName(normalizedName: String): FoodItemEntity? =
            items.value.firstOrNull { it.normalizedName == normalizedName }
        override suspend fun getByBarcode(barcode: String): FoodItemEntity? =
            items.value.firstOrNull { it.barcode == barcode }
        override suspend fun count(): Int = items.value.size
        override suspend fun insert(food: FoodItemEntity): Long {
            val id = if (food.id == 0L) nextId++ else food.id
            items.value = items.value + food.copy(id = id)
            return id
        }
        override suspend fun insertAll(foods: List<FoodItemEntity>): List<Long> = foods.map { insert(it) }
        override suspend fun update(food: FoodItemEntity) {
            items.value = items.value.map { if (it.id == food.id) food else it }
        }
        override suspend fun deleteById(id: Long) {
            items.value = items.value.filterNot { it.id == id }
        }
    }

    private class InMemoryRecipeDao : RecipeDao {
        private var nextRecipeId = 1L
        private var nextIngredientId = 1L
        private val recipes = MutableStateFlow<List<RecipeEntity>>(emptyList())
        private val ingredients = MutableStateFlow<List<RecipeIngredientEntity>>(emptyList())

        override fun observeLibraryRecipes(): Flow<List<RecipeWithIngredients>> =
            observeAllWithIngredients().map { list -> list.filter { it.recipe.isInLibrary } }
        override fun observeFavoriteRecipes(): Flow<List<RecipeWithIngredients>> =
            observeAllWithIngredients().map { list -> list.filter { it.recipe.isFavorite && it.recipe.isInLibrary } }
        override fun observeAllWithIngredients(): Flow<List<RecipeWithIngredients>> =
            combine(recipes, ingredients) { rList, iList ->
                rList.map { r -> RecipeWithIngredients(r, iList.filter { it.recipeId == r.id }) }
            }
        override fun observeByIdWithIngredients(id: Long): Flow<RecipeWithIngredients?> =
            observeAllWithIngredients().map { list -> list.firstOrNull { it.recipe.id == id } }
        override suspend fun getByIdWithIngredients(id: Long): RecipeWithIngredients? {
            val recipe = recipes.value.firstOrNull { it.id == id } ?: return null
            return RecipeWithIngredients(recipe, ingredients.value.filter { it.recipeId == id })
        }
        override suspend fun getById(id: Long): RecipeEntity? = recipes.value.firstOrNull { it.id == id }
        override suspend fun getByNormalizedTitle(normalizedTitle: String): RecipeEntity? =
            recipes.value.firstOrNull { it.normalizedTitle == normalizedTitle }
        override suspend fun getBuiltinRecipes(): List<RecipeEntity> =
            recipes.value.filter { it.source == RecipeSource.BUILTIN }
        override suspend fun getIngredientsForRecipe(recipeId: Long): List<RecipeIngredientEntity> =
            ingredients.value.filter { it.recipeId == recipeId }
        override suspend fun count(): Int = recipes.value.size
        override suspend fun insertRecipe(recipe: RecipeEntity): Long {
            val id = if (recipe.id == 0L) nextRecipeId++ else recipe.id
            recipes.value = recipes.value + recipe.copy(id = id)
            return id
        }
        override suspend fun updateRecipe(recipe: RecipeEntity) {
            recipes.value = recipes.value.map { if (it.id == recipe.id) recipe else it }
        }
        override suspend fun deleteRecipeById(id: Long) {
            recipes.value = recipes.value.filterNot { it.id == id }
            ingredients.value = ingredients.value.filterNot { it.recipeId == id }
        }
        override suspend fun insertIngredients(items: List<RecipeIngredientEntity>) {
            val assigned = items.map { it.copy(id = if (it.id == 0L) nextIngredientId++ else it.id) }
            ingredients.value = ingredients.value + assigned
        }
        override suspend fun deleteIngredientsForRecipe(recipeId: Long) {
            ingredients.value = ingredients.value.filterNot { it.recipeId == recipeId }
        }
        override suspend fun updateFavorite(id: Long, isFavorite: Boolean, updatedAt: Long) {}
        override suspend fun updateInLibrary(id: Long, isInLibrary: Boolean, updatedAt: Long) {}
        override suspend fun updateCachedTips(id: Long, tipsJson: String, updatedAt: Long) {}
    }

    private class InMemoryMealLogDao : MealLogDao {
        private var nextId = 1L
        private val entries = MutableStateFlow<List<MealLogEntryEntity>>(emptyList())
        override fun observeByDate(date: String): Flow<List<MealLogEntryEntity>> =
            entries.map { list -> list.filter { it.date == date } }
        override fun observeByDateRange(startDate: String, endDate: String): Flow<List<MealLogEntryEntity>> =
            entries.map { list -> list.filter { it.date in startDate..endDate } }
        override suspend fun getByDate(date: String): List<MealLogEntryEntity> =
            entries.value.filter { it.date == date }
        override suspend fun getRecentForMealType(mealType: MealType, limit: Int): List<MealLogEntryEntity> =
            entries.value.filter { it.mealType == mealType }
                .sortedWith(compareByDescending<MealLogEntryEntity> { it.loggedAt }.thenByDescending { it.id })
                .take(limit)
        override suspend fun getById(id: Long): MealLogEntryEntity? =
            entries.value.firstOrNull { it.id == id }
        override suspend fun insert(entry: MealLogEntryEntity): Long {
            val id = if (entry.id == 0L) nextId++ else entry.id
            entries.value = entries.value + entry.copy(id = id)
            return id
        }
        override suspend fun update(entry: MealLogEntryEntity) {
            entries.value = entries.value.map { if (it.id == entry.id) entry else it }
        }
        override suspend fun deleteById(id: Long) {
            entries.value = entries.value.filterNot { it.id == id }
        }
        override suspend fun deleteByDate(date: String) {
            entries.value = entries.value.filterNot { it.date == date }
        }
    }
}
