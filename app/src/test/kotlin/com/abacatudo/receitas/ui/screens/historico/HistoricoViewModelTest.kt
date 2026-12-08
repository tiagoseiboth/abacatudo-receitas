package com.abacatudo.receitas.ui.screens.historico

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
import com.abacatudo.receitas.data.repository.BodyMetricsRepository
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.WaterRepository
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.testutil.InMemoryBodyMetricDao
import com.abacatudo.receitas.testutil.InMemoryWaterLogDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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
class HistoricoViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var mealLogDao: InMemoryMealLogDao
    private lateinit var profileDao: InMemoryUserProfileDao
    private lateinit var goalHistoryDao: InMemoryGoalHistoryDao
    private lateinit var waterLogDao: InMemoryWaterLogDao
    private lateinit var bodyMetricDao: InMemoryBodyMetricDao
    private lateinit var diaryRepository: DiaryRepository
    private lateinit var profileRepository: ProfileRepository
    private lateinit var waterRepository: WaterRepository
    private lateinit var bodyMetricsRepository: BodyMetricsRepository
    private lateinit var viewModel: HistoricoViewModel

    private val fixedToday = LocalDate.of(2026, 12, 2)

    @Before
    fun setup() {
        mealLogDao = InMemoryMealLogDao()
        profileDao = InMemoryUserProfileDao(
            UserProfileEntity(
                id = 1,
                sex = BiologicalSex.MALE,
                age = 32,
                heightCm = 178,
                weightKg = 80.0,
                activityLevel = ActivityLevel.MODERATE,
                goalPace = GoalPace.MODERATE_500,
                useAutoGoal = false,
                calorieGoal = 1750,
                proteinGoalG = 140,
                carbsGoalG = 175,
                fatGoalG = 55,
                onboardingCompleted = true,
            ),
        )
        goalHistoryDao = InMemoryGoalHistoryDao(
            listOf(
                GoalHistoryEntity("2026-11-01", 2000, 150, 200, 65),
                GoalHistoryEntity("2026-12-01", 1750, 140, 175, 55),
            ),
        )
        diaryRepository = DiaryRepository(mealLogDao, DummyRecipeDao(), DummyFoodItemDao())
        profileRepository = ProfileRepository(profileDao, goalHistoryDao)
        waterLogDao = InMemoryWaterLogDao()
        bodyMetricDao = InMemoryBodyMetricDao()
        waterRepository = WaterRepository(waterLogDao)
        bodyMetricsRepository = BodyMetricsRepository(bodyMetricDao, profileDao)

        viewModel = HistoricoViewModel(
            diaryRepository = diaryRepository,
            profileRepository = profileRepository,
            todayProvider = { fixedToday },
            waterRepository = waterRepository,
            bodyMetricsRepository = bodyMetricsRepository,
        )
    }

    @Test
    fun `seven days period builds 7 days and resolves historical goal per day`() = runTest {
        mealLogDao.insert(sampleEntry(date = "2026-11-28", kcal = 1900.0, protein = 130.0, carbs = 180.0, fat = 60.0))
        mealLogDao.insert(sampleEntry(date = "2026-12-02", kcal = 1850.0, protein = 150.0, carbs = 160.0, fat = 62.0))

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(HistoryPeriod.SEVEN_DAYS, state.selectedPeriod)
        assertEquals(7, state.daysForChart.size)
        assertEquals(7, state.daysForList.size)
        assertEquals("2026-11-26", state.daysForChart.first().date)
        assertEquals("2026-12-02", state.daysForChart.last().date)
        assertEquals("2026-12-02", state.daysForList.first().date)

        val nov28 = state.daysForChart.first { it.date == "2026-11-28" }
        assertEquals(2000, nov28.goal.calorieGoal)
        assertEquals(1900, nov28.consumedKcal)
        assertFalse(nov28.isOverGoal)

        val dec02 = state.daysForChart.first { it.date == "2026-12-02" }
        assertEquals(1750, dec02.goal.calorieGoal)
        assertEquals(1850, dec02.consumedKcal)
        assertTrue(dec02.isOverGoal)
        assertTrue(dec02.displayLabel.contains("Hoje"))
    }

    @Test
    fun `calculates daily averages across logged days in selected period`() = runTest {
        mealLogDao.insert(sampleEntry(date = "2026-11-30", kcal = 1200.0, protein = 100.0, carbs = 120.0, fat = 30.0))
        mealLogDao.insert(sampleEntry(date = "2026-12-02", kcal = 1800.0, protein = 140.0, carbs = 180.0, fat = 50.0))

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(2, state.loggedDaysCount)
        assertEquals(1500, state.averageKcal)
        assertEquals(120, state.averageProteinG)
        assertEquals(150, state.averageCarbsG)
        assertEquals(40, state.averageFatG)
    }

    @Test
    fun `switching between 7 dias and 30 dias updates day range and averages`() = runTest {
        mealLogDao.insert(sampleEntry(date = "2026-11-17", kcal = 2100.0, protein = 160.0, carbs = 210.0, fat = 70.0))
        mealLogDao.insert(sampleEntry(date = "2026-12-02", kcal = 1500.0, protein = 120.0, carbs = 150.0, fat = 50.0))

        advanceUntilIdle()
        assertEquals(7, viewModel.uiState.value.daysForChart.size)
        assertEquals(1, viewModel.uiState.value.loggedDaysCount)
        assertEquals(1500, viewModel.uiState.value.averageKcal)

        viewModel.selectPeriod(HistoryPeriod.THIRTY_DAYS)
        advanceUntilIdle()

        val state30 = viewModel.uiState.value
        assertEquals(HistoryPeriod.THIRTY_DAYS, state30.selectedPeriod)
        assertEquals(30, state30.daysForChart.size)
        assertEquals("2026-11-03", state30.daysForChart.first().date)
        assertEquals(2, state30.loggedDaysCount)
        assertEquals(1800, state30.averageKcal)
        assertEquals(140, state30.averageProteinG)
    }

    @Test
    fun `empty diary produces zero averages and zero logged days`() = runTest {
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals(0, state.loggedDaysCount)
        assertEquals(0, state.averageKcal)
        assertEquals(0, state.averageProteinG)
        assertEquals(0, state.averageCarbsG)
        assertEquals(0, state.averageFatG)
    }

    @Test
    fun `ninety days period builds 90 days and aggregates water averages and goal hits`() = runTest {
        // Profile weight = 80 kg -> auto water goal = 2800 ml
        waterRepository.addWater("2026-10-05", 3000)
        waterRepository.addWater("2026-12-01", 2900)
        waterRepository.addWater("2026-12-02", 1500)

        viewModel.selectPeriod(HistoryPeriod.NINETY_DAYS)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(HistoryPeriod.NINETY_DAYS, state.selectedPeriod)
        assertEquals(90, state.daysForChart.size)
        assertEquals(2800, state.waterGoalMl)
        assertEquals(3, state.waterLoggedDaysCount)
        assertEquals(2, state.waterGoalMetDaysCount)
        assertEquals(2467, state.averageWaterMl)
    }

    @Test
    fun `recording significant weight drop with auto goal triggers recalc suggestion and preserves past goals on confirm`() = runTest {
        val currentAutoProfile = profileRepository.calculateAutoGoal(
            sex = BiologicalSex.MALE,
            age = 32,
            heightCm = 178,
            weightKg = 80.0,
            activityLevel = ActivityLevel.MODERATE,
            goalPace = GoalPace.MODERATE_500,
        )
        profileDao.upsert(
            profileDao.getProfile()!!.copy(
                useAutoGoal = true,
                weightKg = 80.0,
                calorieGoal = currentAutoProfile.calorieGoal,
                proteinGoalG = currentAutoProfile.proteinGoalG,
                carbsGoalG = currentAutoProfile.carbsGoalG,
                fatGoalG = currentAutoProfile.fatGoalG,
            ),
        )
        advanceUntilIdle()

        assertTrue(viewModel.recordBodyMetric("2026-12-02", weightKg = 75.0, bodyFatPercent = 18.5))
        advanceUntilIdle()

        val suggestion = viewModel.uiState.value.recalcSuggestion
        assertNotNull(suggestion)
        assertEquals(80.0, suggestion!!.previousWeightKg, 0.01)
        assertEquals(75.0, suggestion.newWeightKg, 0.01)
        assertTrue(suggestion.suggestedGoal.calorieGoal < suggestion.currentGoal.calorieGoal)

        viewModel.confirmGoalRecalculation()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.recalcSuggestion)
        assertEquals(suggestion.suggestedGoal.calorieGoal, profileDao.getProfile()!!.calorieGoal)

        // Past goal stays intact while today receives the new goal
        val dec01 = viewModel.uiState.value.daysForChart.first { it.date == "2026-12-01" }
        val dec02 = viewModel.uiState.value.daysForChart.first { it.date == "2026-12-02" }
        assertEquals(1750, dec01.goal.calorieGoal)
        assertEquals(suggestion.suggestedGoal.calorieGoal, dec02.goal.calorieGoal)
    }

    @Test
    fun `minor weight change or manual goal mode does not suggest recalculation`() = runTest {
        // Setup default has useAutoGoal = false
        advanceUntilIdle()
        assertTrue(viewModel.recordBodyMetric("2026-12-02", weightKg = 76.0))
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.recalcSuggestion)

        profileDao.upsert(profileDao.getProfile()!!.copy(useAutoGoal = true, weightKg = 76.0))
        advanceUntilIdle()
        assertTrue(viewModel.recordBodyMetric("2026-12-02", weightKg = 75.5))
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.recalcSuggestion)
    }

    private fun sampleEntry(
        date: String,
        kcal: Double,
        protein: Double,
        carbs: Double,
        fat: Double,
    ) = MealLogEntryEntity(
        date = date,
        mealType = MealType.LUNCH,
        entryType = LogEntryType.FOOD,
        recipeId = null,
        foodItemId = 1L,
        titleSnapshot = "Refeição teste",
        servingsConsumed = null,
        amountInGrams = 100.0,
        displayUnit = "g",
        displayQuantity = 100.0,
        kcalConsumed = kcal,
        proteinConsumedG = protein,
        carbsConsumedG = carbs,
        fatConsumedG = fat,
        fiberConsumedG = 5.0,
        loggedAt = 1000L,
    )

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
            entries.value = entries.value + entry
        }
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

    private class DummyRecipeDao : RecipeDao {
        override fun observeLibraryRecipes(): Flow<List<RecipeWithIngredients>> = MutableStateFlow(emptyList())
        override fun observeFavoriteRecipes(): Flow<List<RecipeWithIngredients>> = MutableStateFlow(emptyList())
        override fun observeAllWithIngredients(): Flow<List<RecipeWithIngredients>> = MutableStateFlow(emptyList())
        override fun observeByIdWithIngredients(id: Long): Flow<RecipeWithIngredients?> = MutableStateFlow(null)
        override suspend fun getByIdWithIngredients(id: Long): RecipeWithIngredients? = null
        override suspend fun getById(id: Long): RecipeEntity? = null
        override suspend fun getByNormalizedTitle(normalizedTitle: String): RecipeEntity? = null
        override suspend fun getBuiltinRecipes(): List<RecipeEntity> = emptyList()
        override suspend fun getIngredientsForRecipe(recipeId: Long): List<RecipeIngredientEntity> = emptyList()
        override suspend fun count(): Int = 0
        override suspend fun insertRecipe(recipe: RecipeEntity): Long = 0L
        override suspend fun updateRecipe(recipe: RecipeEntity) {}
        override suspend fun deleteRecipeById(id: Long) {}
        override suspend fun insertIngredients(items: List<RecipeIngredientEntity>) {}
        override suspend fun deleteIngredientsForRecipe(recipeId: Long) {}
        override suspend fun updateFavorite(id: Long, isFavorite: Boolean, updatedAt: Long) {}
        override suspend fun updateInLibrary(id: Long, isInLibrary: Boolean, updatedAt: Long) {}
        override suspend fun updateCachedTips(id: Long, tipsJson: String, updatedAt: Long) {}
    }

    private class DummyFoodItemDao : FoodItemDao {
        override fun observeAll(): Flow<List<FoodItemEntity>> = MutableStateFlow(emptyList())
        override fun searchByNormalizedName(query: String): Flow<List<FoodItemEntity>> = MutableStateFlow(emptyList())
        override suspend fun getAll(): List<FoodItemEntity> = emptyList()
        override suspend fun getById(id: Long): FoodItemEntity? = null
        override suspend fun getByExactName(name: String): FoodItemEntity? = null
        override suspend fun getByNormalizedName(normalizedName: String): FoodItemEntity? = null
        override suspend fun getByBarcode(barcode: String): FoodItemEntity? = null
        override suspend fun count(): Int = 0
        override suspend fun insert(food: FoodItemEntity): Long = 0L
        override suspend fun insertAll(foods: List<FoodItemEntity>): List<Long> = emptyList()
        override suspend fun update(food: FoodItemEntity) {}
        override suspend fun deleteById(id: Long) {}
    }
}
