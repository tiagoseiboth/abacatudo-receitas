package com.abacatudo.receitas.ui.screens.geladeira

import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.MealLogDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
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
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.model.DailyGoal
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class GeladeiraViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var recipeDao: InMemoryRecipeDao
    private lateinit var mealLogDao: InMemoryMealLogDao
    private lateinit var recipeRepository: RecipeRepository
    private lateinit var diaryRepository: DiaryRepository
    private lateinit var fakeAiService: FakeAiNutritionService
    private lateinit var isOnlineFlow: MutableStateFlow<Boolean>

    private val fixedToday = LocalDate.of(2026, 12, 7)

    @Before
    fun setup() {
        recipeDao = InMemoryRecipeDao()
        mealLogDao = InMemoryMealLogDao()
        recipeRepository = RecipeRepository(recipeDao)
        diaryRepository = DiaryRepository(mealLogDao, recipeDao, DummyFoodItemDao())
        fakeAiService = FakeAiNutritionService()
        isOnlineFlow = MutableStateFlow(true)
    }

    @Test
    fun `requires text or photo, computes per-serving nutrition and saves or logs fridge recipes`() = runTest {
        val viewModel = GeladeiraViewModel(
            recipeRepository = recipeRepository,
            diaryRepository = diaryRepository,
            aiNutritionService = fakeAiService,
            isOnlineFlow = isOnlineFlow,
            todayProvider = { fixedToday },
            clockProvider = { 8000L },
        )
        advanceUntilIdle()

        // Empty input produces validation error without hitting network
        viewModel.generateRecipes()
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertEquals(0, fakeAiService.fridgeCalls)

        fakeAiService.fridgeResult = RemoteResult.Success(
            listOf(
                AiRecipeCandidate(
                    title = "Shakshuka de Geladeira",
                    servingsYield = 2.0,
                    prepInstructions = "Refogue o tomate e cozinhe os ovos.",
                    ingredients = listOf(
                        AiRecipeIngredient("Ovos", 150.0, "unid", 3.0, 219.0, 19.5, 1.5, 14.5),
                        AiRecipeIngredient("Tomate", 200.0, "unid", 2.0, 36.0, 1.8, 7.8, 0.4),
                    ),
                ),
            ),
        )

        viewModel.onIngredientsTextChange("ovos, tomate, cebola")
        viewModel.attachPhoto(byteArrayOf(1, 2, 3))
        assertTrue(viewModel.uiState.value.hasAttachedPhoto)

        viewModel.generateRecipes()
        advanceUntilIdle()

        assertEquals(1, fakeAiService.fridgeCalls)
        assertEquals(1, viewModel.uiState.value.suggestions.size)
        val perServing = viewModel.uiState.value.suggestions.single().breakdown.perServing
        assertEquals(127.5, perServing.kcal, 0.01)

        viewModel.saveRecipeToLibrary(0)
        advanceUntilIdle()

        val saved = recipeDao.allRecipesSnapshot().single()
        assertTrue(saved.isInLibrary)
        assertEquals(RecipeSource.GEMINI_SEARCH, saved.source)

        assertTrue(viewModel.logRecipeDirectly(index = 0, mealType = MealType.DINNER, servings = 2.0))
        advanceUntilIdle()

        val logged = diaryRepository.getEntriesForDate("2026-12-07").single()
        assertEquals(255.0, logged.kcalConsumed, 0.01)
        assertEquals(MealType.DINNER, logged.mealType)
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
        var fridgeCalls = 0
        var fridgeResult: RemoteResult<List<AiRecipeCandidate>> = RemoteResult.Success(emptyList())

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
        override suspend fun suggestForRemainingMacros(remaining: NutritionSummary, mealType: MealType, proteinPreference: ProteinType?): RemoteResult<List<AiMealSuggestion>> = RemoteResult.Success(emptyList())
        override suspend fun suggestRecipesFromFridge(ingredientsText: String, imageBytes: ByteArray?): RemoteResult<List<AiRecipeCandidate>> {
            fridgeCalls++
            return fridgeResult
        }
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
