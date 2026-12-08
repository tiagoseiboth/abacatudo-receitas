package com.abacatudo.receitas.ui.screens.perfil

import com.abacatudo.receitas.data.local.ThemePreference
import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.GoalHistoryDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.dao.UserProfileDao
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.GoalHistoryEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.local.entity.UserProfileEntity
import com.abacatudo.receitas.data.remote.AiDetectedFoodItem
import com.abacatudo.receitas.data.remote.AiMealSuggestion
import com.abacatudo.receitas.data.remote.AiNutritionLabelResult
import com.abacatudo.receitas.data.remote.AiNutritionService
import com.abacatudo.receitas.data.remote.AiPlateAnalysisResult
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.data.remote.AiRecipeCandidate
import com.abacatudo.receitas.data.remote.AiRefinedIngredient
import com.abacatudo.receitas.data.remote.HealthyTipsResult
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.BodyMetricsRepository
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.testutil.InMemoryBodyMetricDao
import java.time.LocalDate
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

@OptIn(ExperimentalCoroutinesApi::class)
class PerfilViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var profileDao: InMemoryUserProfileDao
    private lateinit var goalHistoryDao: InMemoryGoalHistoryDao
    private lateinit var foodDao: InMemoryFoodItemDao
    private lateinit var recipeDao: InMemoryRecipeDao
    private lateinit var bodyMetricDao: InMemoryBodyMetricDao
    private lateinit var themeFlow: MutableStateFlow<ThemePreference>
    private lateinit var apiKeyFlow: MutableStateFlow<String>
    private lateinit var fakeAiService: FakeAiNutritionService
    private lateinit var viewModel: PerfilViewModel

    private val fixedToday = LocalDate.of(2026, 12, 7)

    @Before
    fun setup() {
        profileDao = InMemoryUserProfileDao(
            UserProfileEntity(
                id = 1,
                sex = BiologicalSex.FEMALE,
                age = 30,
                heightCm = 165,
                weightKg = 68.0,
                activityLevel = ActivityLevel.MODERATE,
                goalPace = GoalPace.MODERATE_500,
                useAutoGoal = true,
                calorieGoal = 1711,
                proteinGoalG = 128,
                carbsGoalG = 171,
                fatGoalG = 57,
                onboardingCompleted = true,
            ),
        )
        goalHistoryDao = InMemoryGoalHistoryDao()
        foodDao = InMemoryFoodItemDao()
        recipeDao = InMemoryRecipeDao()
        bodyMetricDao = InMemoryBodyMetricDao()
        themeFlow = MutableStateFlow(ThemePreference.SYSTEM)
        apiKeyFlow = MutableStateFlow("")
        fakeAiService = FakeAiNutritionService()

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        viewModel = PerfilViewModel(
            profileRepository = ProfileRepository(profileDao, goalHistoryDao),
            foodRepository = FoodRepository(foodDao, json),
            recipeRepository = RecipeRepository(recipeDao),
            aiNutritionService = fakeAiService,
            themePreferenceFlow = themeFlow,
            geminiApiKeyFlow = apiKeyFlow,
            saveThemePreference = { pref -> themeFlow.value = pref },
            saveGeminiApiKey = { key -> apiKeyFlow.value = key.trim() },
            bodyMetricsRepository = BodyMetricsRepository(bodyMetricDao, profileDao),
            todayProvider = { fixedToday },
        )
    }

    @Test
    fun `loads existing profile and food or recipe counts`() = runTest {
        foodDao.insert(sampleFood("Arroz cozido", isCustom = false))
        foodDao.insert(sampleFood("Feijão carioca", isCustom = false))
        foodDao.insert(sampleFood("Meu Shake", isCustom = true))
        recipeDao.insertRecipe(sampleRecipe("Abacate com ovo"))

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.useAutoGoal)
        assertEquals("30", state.ageText)
        assertEquals(2, state.tacoFoodCount)
        assertEquals(1, state.customFoodCount)
        assertEquals(1, state.recipeCount)
    }

    @Test
    fun `switches to manual goal mode and saves custom goals`() = runTest {
        advanceUntilIdle()
        viewModel.onUseAutoGoalChange(false)
        viewModel.onManualKcalChange("2250")
        viewModel.onManualProteinChange("180")
        viewModel.onManualCarbsChange("210")
        viewModel.onManualFatChange("75")
        viewModel.saveGoals()
        advanceUntilIdle()

        val saved = profileDao.getProfile()!!
        assertFalse(saved.useAutoGoal)
        assertEquals(2250, saved.calorieGoal)
        assertEquals(180, saved.proteinGoalG)
        assertEquals(210, saved.carbsGoalG)
        assertEquals(75, saved.fatGoalG)
        assertNull(viewModel.uiState.value.goalValidationError)
        assertNotNull(viewModel.uiState.value.goalSaveMessage)
    }

    @Test
    fun `updates theme preference and saves gemini api key`() = runTest {
        advanceUntilIdle()
        viewModel.onThemePreferenceChange(ThemePreference.DARK)
        viewModel.onGeminiApiKeyChange("  AIza-test-123  ")
        viewModel.saveGeminiApiKey()
        advanceUntilIdle()

        assertEquals(ThemePreference.DARK, themeFlow.value)
        assertEquals("AIza-test-123", apiKeyFlow.value)
        assertNotNull(viewModel.uiState.value.apiKeySaveMessage)
    }

    @Test
    fun `testGeminiConnection reflects success and error states in pt-BR`() = runTest {
        advanceUntilIdle()
        viewModel.onGeminiApiKeyChange("valid-key")
        fakeAiService.nextPingResult = RemoteResult.Success(Unit)

        viewModel.testGeminiConnection()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.connectionTestState is ConnectionTestState.Success)

        fakeAiService.nextPingResult = RemoteResult.Error(
            kind = RemoteErrorKind.INVALID_API_KEY,
            messagePtBr = "Chave da API do Gemini inválida.",
        )
        viewModel.testGeminiConnection()
        advanceUntilIdle()

        val errorState = viewModel.uiState.value.connectionTestState
        assertTrue(errorState is ConnectionTestState.Error)
        assertEquals("Chave da API do Gemini inválida.", (errorState as ConnectionTestState.Error).message)
    }

    @Test
    fun `createCustomFood inserts food and updates custom food count`() = runTest {
        advanceUntilIdle()
        viewModel.createCustomFood(
            name = "Pasta de Amendoim Integral",
            kcalPer100g = 590.0,
            proteinPer100g = 26.0,
            carbsPer100g = 20.0,
            fatPer100g = 48.0,
            fiberPer100g = 7.0,
            unitName = "colher de sopa",
            unitGrams = 15.0,
        )
        advanceUntilIdle()

        val foods = foodDao.getAll()
        assertEquals(1, foods.size)
        assertTrue(foods.first().isCustom)
        assertEquals("Pasta de Amendoim Integral", foods.first().name)
        assertEquals(1, viewModel.uiState.value.customFoodCount)
        assertNotNull(viewModel.uiState.value.customFoodMessage)
    }

    @Test
    fun `saves manual water goal, resets to auto when cleared and syncs weight with body fat to body_metrics`() = runTest {
        advanceUntilIdle()
        assertEquals(2400, viewModel.uiState.value.autoWaterGoalMl) // 68 * 35 = 2380 -> rounded to 2400

        viewModel.onWeightChange("70")
        viewModel.onBodyFatPercentChange("21,5")
        viewModel.onWaterGoalChange("2800")
        viewModel.saveGoals()
        advanceUntilIdle()

        val saved1 = profileDao.getProfile()!!
        assertEquals(2800, saved1.waterGoalMl)
        assertEquals(70.0, saved1.weightKg, 0.01)
        val latestMetric = bodyMetricDao.getByDate("2026-12-07")
        assertNotNull(latestMetric)
        assertEquals(70.0, latestMetric!!.weightKg, 0.01)
        assertEquals(21.5, latestMetric.bodyFatPercent ?: 0.0, 0.01)

        viewModel.onWaterGoalChange("")
        viewModel.saveGoals()
        advanceUntilIdle()

        val saved2 = profileDao.getProfile()!!
        assertNull(saved2.waterGoalMl)
        assertEquals(2450, viewModel.uiState.value.autoWaterGoalMl)
    }

    @Test
    fun `exposes customFoods list and deleteCustomFood removes item`() = runTest {
        val customId = foodDao.insert(sampleFood("Barra Proteica", isCustom = true))
        foodDao.insert(sampleFood("Arroz integral", isCustom = false))
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.customFoodCount)
        assertEquals(listOf("Barra Proteica"), viewModel.uiState.value.customFoods.map { it.name })

        viewModel.deleteCustomFood(customId)
        advanceUntilIdle()

        assertEquals(0, viewModel.uiState.value.customFoodCount)
        assertTrue(viewModel.uiState.value.customFoods.isEmpty())
    }

    @Test
    fun `updateCustomFood updates macros and preserves barcode and brand`() = runTest {
        val foodId = foodDao.insert(
            FoodItemEntity(
                name = "Produto Original",
                normalizedName = "produto original",
                kcalPer100g = 400.0,
                proteinPer100g = 10.0,
                carbsPer100g = 50.0,
                fatPer100g = 15.0,
                fiberPer100g = 2.0,
                householdMeasuresJson = "[]",
                isCustom = true,
                createdAt = 1000L,
                barcode = "7891234567890",
                brand = "Marca Teste",
                category = "Industrializados",
            ),
        )
        advanceUntilIdle()

        viewModel.updateCustomFood(
            foodId = foodId,
            name = "Produto Corrigido",
            kcalPer100g = 250.0,
            proteinPer100g = 12.5,
            carbsPer100g = 32.0,
            fatPer100g = 7.5,
            fiberPer100g = 4.0,
            unitName = "porção",
            unitGrams = 30.0,
        )
        advanceUntilIdle()

        val updated = foodDao.getById(foodId)!!
        assertEquals("Produto Corrigido", updated.name)
        assertEquals(250.0, updated.kcalPer100g, 0.01)
        assertEquals(12.5, updated.proteinPer100g, 0.01)
        assertEquals("7891234567890", updated.barcode)
        assertEquals("Marca Teste", updated.brand)
        assertTrue(updated.householdMeasuresJson.contains("porção"))
    }

    private fun sampleFood(name: String, isCustom: Boolean) = FoodItemEntity(
        name = name,
        normalizedName = name.lowercase(),
        kcalPer100g = 100.0,
        proteinPer100g = 5.0,
        carbsPer100g = 15.0,
        fatPer100g = 2.0,
        fiberPer100g = 1.0,
        householdMeasuresJson = "[]",
        isCustom = isCustom,
        createdAt = 1000L,
    )

    private fun sampleRecipe(title: String) = RecipeEntity(
        title = title,
        normalizedTitle = title.lowercase(),
        servingsYield = 1.0,
        prepInstructions = "Misture tudo.",
        source = RecipeSource.MANUAL,
        isInLibrary = true,
        isFavorite = false,
        createdAt = 1000L,
        updatedAt = 1000L,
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

    private class FakeAiNutritionService : AiNutritionService {
        var nextPingResult: RemoteResult<Unit> = RemoteResult.Success(Unit)

        override suspend fun testConnection(apiKey: String): RemoteResult<Unit> = nextPingResult

        override suspend fun searchRecipes(query: String): RemoteResult<List<AiRecipeCandidate>> =
            RemoteResult.Success(emptyList())

        override suspend fun refineImportedIngredients(
            title: String,
            rawIngredients: List<String>,
        ): RemoteResult<List<AiRefinedIngredient>> = RemoteResult.Success(emptyList())

        override suspend fun generateHealthyTips(
            recipeTitle: String,
            servingsYield: Double,
            perServing: NutritionSummary,
            ingredientSummaries: List<String>,
            dailyGoal: DailyGoal,
        ): RemoteResult<HealthyTipsResult> = RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")

        override suspend fun analyzePlatePhoto(
            imageBytes: ByteArray,
            mealType: MealType?,
            hint: String?,
        ): RemoteResult<AiPlateAnalysisResult> = RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")

        override suspend fun extractNutritionLabel(
            imageBytes: ByteArray,
            barcode: String?,
        ): RemoteResult<AiNutritionLabelResult> = RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")

        override suspend fun parseNaturalMealText(
            text: String,
            mealType: MealType?,
        ): RemoteResult<List<AiDetectedFoodItem>> = RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")

        override suspend fun suggestForRemainingMacros(
            remaining: NutritionSummary,
            mealType: MealType,
            proteinPreference: ProteinType?,
        ): RemoteResult<List<AiMealSuggestion>> = RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")

        override suspend fun suggestRecipesFromFridge(
            ingredientsText: String,
            imageBytes: ByteArray?,
        ): RemoteResult<List<AiRecipeCandidate>> = RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")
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
        override suspend fun upsert(entry: GoalHistoryEntity) {
            entries.value = entries.value.filterNot { it.effectiveDate == entry.effectiveDate } + entry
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
        override suspend fun getByExactName(name: String): FoodItemEntity? =
            items.value.firstOrNull { it.name == name }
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
        private var nextId = 1L
        private val recipes = MutableStateFlow<List<RecipeEntity>>(emptyList())
        override fun observeLibraryRecipes(): Flow<List<RecipeWithIngredients>> =
            recipes.map { list ->
                list.filter { it.isInLibrary }.map { RecipeWithIngredients(it, emptyList()) }
            }
        override fun observeFavoriteRecipes(): Flow<List<RecipeWithIngredients>> =
            recipes.map { list ->
                list.filter { it.isFavorite && it.isInLibrary }.map { RecipeWithIngredients(it, emptyList()) }
            }
        override fun observeAllWithIngredients(): Flow<List<RecipeWithIngredients>> =
            recipes.map { list -> list.map { RecipeWithIngredients(it, emptyList()) } }
        override fun observeByIdWithIngredients(id: Long): Flow<RecipeWithIngredients?> =
            recipes.map { list -> list.firstOrNull { it.id == id }?.let { RecipeWithIngredients(it, emptyList()) } }
        override suspend fun getByIdWithIngredients(id: Long): RecipeWithIngredients? = null
        override suspend fun getById(id: Long): RecipeEntity? = recipes.value.firstOrNull { it.id == id }
        override suspend fun getByNormalizedTitle(normalizedTitle: String): RecipeEntity? =
            recipes.value.firstOrNull { it.normalizedTitle == normalizedTitle }
        override suspend fun getBuiltinRecipes(): List<RecipeEntity> =
            recipes.value.filter { it.source == RecipeSource.BUILTIN }
        override suspend fun getIngredientsForRecipe(recipeId: Long): List<RecipeIngredientEntity> = emptyList()
        override suspend fun count(): Int = recipes.value.size
        override suspend fun insertRecipe(recipe: RecipeEntity): Long {
            val id = if (recipe.id == 0L) nextId++ else recipe.id
            recipes.value = recipes.value + recipe.copy(id = id)
            return id
        }
        override suspend fun updateRecipe(recipe: RecipeEntity) {}
        override suspend fun deleteRecipeById(id: Long) {}
        override suspend fun insertIngredients(items: List<RecipeIngredientEntity>) {}
        override suspend fun deleteIngredientsForRecipe(recipeId: Long) {}
        override suspend fun updateFavorite(id: Long, isFavorite: Boolean, updatedAt: Long) {}
        override suspend fun updateInLibrary(id: Long, isInLibrary: Boolean, updatedAt: Long) {}
        override suspend fun updateCachedTips(id: Long, tipsJson: String, updatedAt: Long) {}
    }
}
