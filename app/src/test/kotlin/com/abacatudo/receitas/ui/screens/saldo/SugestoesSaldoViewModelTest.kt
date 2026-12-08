package com.abacatudo.receitas.ui.screens.saldo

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
import com.abacatudo.receitas.data.remote.AiDetectedFoodItem
import com.abacatudo.receitas.data.remote.AiMealSuggestion
import com.abacatudo.receitas.data.remote.AiNutritionLabelResult
import com.abacatudo.receitas.data.remote.AiNutritionService
import com.abacatudo.receitas.data.remote.AiPlateAnalysisResult
import com.abacatudo.receitas.data.remote.AiRecipeCandidate
import com.abacatudo.receitas.data.remote.AiRecipeIngredient
import com.abacatudo.receitas.data.remote.AiRefinedIngredient
import com.abacatudo.receitas.data.remote.HealthyTipsResult
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.domain.model.RecipeSource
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class SugestoesSaldoViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var mealLogDao: InMemoryMealLogDao
    private lateinit var recipeDao: InMemoryRecipeDao
    private lateinit var profileDao: InMemoryUserProfileDao
    private lateinit var goalHistoryDao: InMemoryGoalHistoryDao
    private lateinit var diaryRepository: DiaryRepository
    private lateinit var profileRepository: ProfileRepository
    private lateinit var recipeRepository: RecipeRepository
    private lateinit var fakeAiService: FakeAiNutritionService
    private lateinit var isOnlineFlow: MutableStateFlow<Boolean>

    @Before
    fun setup() {
        mealLogDao = InMemoryMealLogDao()
        recipeDao = InMemoryRecipeDao()
        profileDao = InMemoryUserProfileDao(
            UserProfileEntity(
                id = 1,
                sex = BiologicalSex.MALE,
                age = 30,
                heightCm = 175,
                weightKg = 75.0,
                activityLevel = ActivityLevel.MODERATE,
                goalPace = GoalPace.MAINTAIN,
                useAutoGoal = false,
                calorieGoal = 2000,
                proteinGoalG = 150,
                carbsGoalG = 200,
                fatGoalG = 67,
                onboardingCompleted = true,
            ),
        )
        goalHistoryDao = InMemoryGoalHistoryDao()
        diaryRepository = DiaryRepository(mealLogDao, recipeDao, DummyFoodItemDao())
        profileRepository = ProfileRepository(profileDao, goalHistoryDao)
        recipeRepository = RecipeRepository(recipeDao)
        fakeAiService = FakeAiNutritionService()
        isOnlineFlow = MutableStateFlow(true)
    }

    @Test
    fun `computes remaining balance, calls AI service and logs directly with isInLibrary false`() = runTest {
        diaryRepository.logDirectSnapshot(
            date = "2026-12-07",
            mealType = MealType.LUNCH,
            title = "Almoço base",
            nutrition = NutritionSummary(kcal = 1300.0, proteinG = 90.0, carbsG = 140.0, fatG = 40.0),
        )

        val suggestion = AiMealSuggestion(
            title = "Omelete Leve com Atum",
            reason = "Fecha o saldo de proteína mantendo calorias baixas.",
            servingsYield = 1.0,
            prepInstructions = "Misture tudo e grelhe.",
            ingredients = listOf(
                AiRecipeIngredient("Atum em água", 120.0, "g", 120.0, 140.0, 30.0, 0.0, 1.5),
                AiRecipeIngredient("Ovos", 100.0, "g", 2.0, 146.0, 13.0, 1.0, 9.5),
            ),
        )
        fakeAiService.suggestionsResult = RemoteResult.Success(listOf(suggestion))

        val viewModel = SugestoesSaldoViewModel(
            date = "2026-12-07",
            initialMealType = MealType.DINNER,
            diaryRepository = diaryRepository,
            profileRepository = profileRepository,
            recipeRepository = recipeRepository,
            aiNutritionService = fakeAiService,
            isOnlineFlow = isOnlineFlow,
            clockProvider = { 5000L },
        )
        advanceUntilIdle()

        val stateBefore = viewModel.uiState.value
        assertEquals(700.0, stateBefore.remaining.kcal, 0.01)
        assertEquals(60.0, stateBefore.remaining.proteinG, 0.01)
        assertEquals(60.0, stateBefore.remaining.carbsG, 0.01)
        assertEquals(27.0, stateBefore.remaining.fatG, 0.01)
        assertFalse(stateBefore.isOverKcalGoal)

        viewModel.onProteinPreferenceSelected(ProteinType.PEIXE)
        viewModel.generateSuggestions()
        advanceUntilIdle()

        assertEquals(ProteinType.PEIXE, fakeAiService.lastProteinPreference)
        assertEquals(1, viewModel.uiState.value.suggestions.size)
        assertEquals(286.0, viewModel.uiState.value.suggestions.single().breakdown.perServing.kcal, 0.01)

        // Log directly with isInLibrary = false
        assertTrue(viewModel.logSuggestionToDiary(index = 0, servings = 1.0, alsoSaveToLibrary = false))
        advanceUntilIdle()

        val savedRecipes = recipeDao.allRecipesSnapshot()
        assertEquals(1, savedRecipes.size)
        assertFalse(savedRecipes.single().isInLibrary)

        val entries = diaryRepository.getEntriesForDate("2026-12-07").filter { it.mealType == MealType.DINNER }
        assertEquals(1, entries.size)
        assertEquals("Omelete Leve com Atum", entries.single().titleSnapshot)
        assertEquals(286.0, entries.single().kcalConsumed, 0.01)
    }

    @Test
    fun `saveSuggestionToLibrary persists recipe in library and prevents duplicates`() = runTest {
        fakeAiService.suggestionsResult = RemoteResult.Success(
            listOf(
                AiMealSuggestion(
                    title = "Salada de Frango",
                    reason = "Leve e proteica.",
                    servingsYield = 1.0,
                    prepInstructions = "Misture.",
                    ingredients = listOf(AiRecipeIngredient("Peito de frango", 150.0, "g", 150.0, 240.0, 48.0, 0.0, 3.8)),
                ),
            ),
        )
        val viewModel = SugestoesSaldoViewModel(
            date = "2026-12-07",
            initialMealType = MealType.LUNCH,
            diaryRepository = diaryRepository,
            profileRepository = profileRepository,
            recipeRepository = recipeRepository,
            aiNutritionService = fakeAiService,
            isOnlineFlow = isOnlineFlow,
        )
        advanceUntilIdle()

        viewModel.generateSuggestions()
        advanceUntilIdle()

        viewModel.saveSuggestionToLibrary(0)
        viewModel.saveSuggestionToLibrary(0)
        advanceUntilIdle()

        val saved = recipeDao.allRecipesSnapshot()
        assertEquals(1, saved.size)
        assertTrue(saved.single().isInLibrary)
        assertTrue(0 in viewModel.uiState.value.savedRecipeIds)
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

    private class FakeAiNutritionService : AiNutritionService {
        var lastProteinPreference: ProteinType? = null
        var suggestionsResult: RemoteResult<List<AiMealSuggestion>> = RemoteResult.Success(emptyList())

        override suspend fun testConnection(apiKey: String): RemoteResult<Unit> = RemoteResult.Success(Unit)
        override suspend fun searchRecipes(query: String): RemoteResult<List<AiRecipeCandidate>> = RemoteResult.Success(emptyList())
        override suspend fun refineImportedIngredients(title: String, rawIngredients: List<String>): RemoteResult<List<AiRefinedIngredient>> = RemoteResult.Success(emptyList())
        override suspend fun generateHealthyTips(recipeTitle: String, servingsYield: Double, perServing: NutritionSummary, ingredientSummaries: List<String>, dailyGoal: DailyGoal): RemoteResult<HealthyTipsResult> =
            RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")
        override suspend fun analyzePlatePhoto(imageBytes: ByteArray, mealType: MealType?, hint: String?): RemoteResult<AiPlateAnalysisResult> =
            RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")
        override suspend fun extractNutritionLabel(imageBytes: ByteArray, barcode: String?): RemoteResult<AiNutritionLabelResult> =
            RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")
        override suspend fun parseNaturalMealText(text: String, mealType: MealType?): RemoteResult<List<AiDetectedFoodItem>> = RemoteResult.Success(emptyList())
        override suspend fun suggestForRemainingMacros(remaining: NutritionSummary, mealType: MealType, proteinPreference: ProteinType?): RemoteResult<List<AiMealSuggestion>> {
            lastProteinPreference = proteinPreference
            return suggestionsResult
        }
        override suspend fun suggestRecipesFromFridge(ingredientsText: String, imageBytes: ByteArray?): RemoteResult<List<AiRecipeCandidate>> = RemoteResult.Success(emptyList())
    }

    private class InMemoryUserProfileDao(initial: UserProfileEntity?) : UserProfileDao {
        private val profile = MutableStateFlow(initial)
        override fun observeProfile(): Flow<UserProfileEntity?> = profile
        override suspend fun getProfile(): UserProfileEntity? = profile.value
        override suspend fun upsert(profile: UserProfileEntity) {
            this.profile.value = profile
        }
    }

    private class InMemoryGoalHistoryDao : GoalHistoryDao {
        private val entries = MutableStateFlow<List<GoalHistoryEntity>>(emptyList())
        override fun observeAll(): Flow<List<GoalHistoryEntity>> = entries
        override suspend fun getAll(): List<GoalHistoryEntity> = entries.value
        override suspend fun upsert(entry: GoalHistoryEntity) {}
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
        override suspend fun getRecentForMealType(mealType: MealType, limit: Int): List<MealLogEntryEntity> = emptyList()
        override suspend fun getById(id: Long): MealLogEntryEntity? = entries.value.firstOrNull { it.id == id }
        override suspend fun insert(entry: MealLogEntryEntity): Long {
            val id = if (entry.id == 0L) nextId++ else entry.id
            entries.value = entries.value + entry.copy(id = id)
            return id
        }
        override suspend fun update(entry: MealLogEntryEntity) {}
        override suspend fun deleteById(id: Long) {}
        override suspend fun deleteByDate(date: String) {}
    }

    private class InMemoryRecipeDao : RecipeDao {
        private var nextRecipeId = 1L
        private var nextIngId = 1L
        private val recipes = MutableStateFlow<List<RecipeEntity>>(emptyList())
        private val ingredients = MutableStateFlow<List<RecipeIngredientEntity>>(emptyList())
        fun allRecipesSnapshot(): List<RecipeEntity> = recipes.value
        override fun observeLibraryRecipes(): Flow<List<RecipeWithIngredients>> =
            observeAllWithIngredients().map { l -> l.filter { it.recipe.isInLibrary } }
        override fun observeFavoriteRecipes(): Flow<List<RecipeWithIngredients>> =
            observeAllWithIngredients().map { l -> l.filter { it.recipe.isFavorite } }
        override fun observeAllWithIngredients(): Flow<List<RecipeWithIngredients>> =
            combine(recipes, ingredients) { r, i -> r.map { rec -> RecipeWithIngredients(rec, i.filter { it.recipeId == rec.id }) } }
        override fun observeByIdWithIngredients(id: Long): Flow<RecipeWithIngredients?> =
            observeAllWithIngredients().map { it.firstOrNull { x -> x.recipe.id == id } }
        override suspend fun getByIdWithIngredients(id: Long): RecipeWithIngredients? {
            val rec = recipes.value.firstOrNull { it.id == id } ?: return null
            return RecipeWithIngredients(rec, ingredients.value.filter { it.recipeId == id })
        }
        override suspend fun getById(id: Long): RecipeEntity? = recipes.value.firstOrNull { it.id == id }
        override suspend fun getByNormalizedTitle(normalizedTitle: String): RecipeEntity? = null
        override suspend fun getBuiltinRecipes(): List<RecipeEntity> = emptyList()
        override suspend fun getIngredientsForRecipe(recipeId: Long): List<RecipeIngredientEntity> = emptyList()
        override suspend fun count(): Int = recipes.value.size
        override suspend fun insertRecipe(recipe: RecipeEntity): Long {
            val id = if (recipe.id == 0L) nextRecipeId++ else recipe.id
            recipes.value = recipes.value + recipe.copy(id = id)
            return id
        }
        override suspend fun updateRecipe(recipe: RecipeEntity) {}
        override suspend fun deleteRecipeById(id: Long) {}
        override suspend fun insertIngredients(items: List<RecipeIngredientEntity>) {
            val assigned = items.map { it.copy(id = if (it.id == 0L) nextIngId++ else it.id) }
            ingredients.value = ingredients.value + assigned
        }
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
