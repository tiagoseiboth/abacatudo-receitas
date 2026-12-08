package com.abacatudo.receitas.ui.screens.detalhe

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
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.data.remote.AiRecipeCandidate
import com.abacatudo.receitas.data.remote.AiRefinedIngredient
import com.abacatudo.receitas.data.remote.HealthyTipSwap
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
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.domain.parser.TextNormalizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
class DetalheReceitaViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var recipeDao: InMemoryRecipeDao
    private lateinit var mealLogDao: InMemoryMealLogDao
    private lateinit var foodDao: InMemoryFoodItemDao
    private lateinit var profileDao: InMemoryUserProfileDao
    private lateinit var goalHistoryDao: InMemoryGoalHistoryDao
    private lateinit var recipeRepository: RecipeRepository
    private lateinit var diaryRepository: DiaryRepository
    private lateinit var profileRepository: ProfileRepository
    private lateinit var fakeAiService: FakeAiNutritionService
    private lateinit var isOnlineFlow: MutableStateFlow<Boolean>

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }
    private val fixedToday = LocalDate.of(2026, 12, 2)
    private var currentClock = 10_000L

    @Before
    fun setup() {
        recipeDao = InMemoryRecipeDao()
        mealLogDao = InMemoryMealLogDao()
        foodDao = InMemoryFoodItemDao()
        profileDao = InMemoryUserProfileDao()
        goalHistoryDao = InMemoryGoalHistoryDao()
        recipeRepository = RecipeRepository(recipeDao)
        diaryRepository = DiaryRepository(mealLogDao, recipeDao, foodDao)
        profileRepository = ProfileRepository(profileDao, goalHistoryDao)
        fakeAiService = FakeAiNutritionService()
        isOnlineFlow = MutableStateFlow(true)
        currentClock = 10_000L
    }

    private fun createViewModel(recipeId: Long): DetalheReceitaViewModel = DetalheReceitaViewModel(
        recipeId = recipeId,
        recipeRepository = recipeRepository,
        diaryRepository = diaryRepository,
        profileRepository = profileRepository,
        aiNutritionService = fakeAiService,
        isOnlineFlow = isOnlineFlow,
        json = json,
        todayProvider = { fixedToday },
        clockProvider = { currentClock },
    )

    @Test
    fun `toggle between Por Porcao and Receita Inteira scales nutrition summary and ingredients proportionally`() = runTest {
        val recipeId = insertSampleRecipe(servingsYield = 2.0)

        val viewModel = createViewModel(recipeId)
        advanceUntilIdle()

        val perServingState = viewModel.uiState.value
        assertEquals(NutritionDisplayMode.PER_SERVING, perServingState.displayMode)
        assertEquals(200.0, perServingState.displayedNutrition.kcal, 0.01)
        assertEquals(15.0, perServingState.displayedNutrition.proteinG, 0.01)
        assertEquals(20.0, perServingState.displayedNutrition.carbsG, 0.01)
        assertEquals(6.0, perServingState.displayedNutrition.fatG, 0.01)
        assertEquals(4.0, perServingState.displayedNutrition.fiberG, 0.01)

        // Ingredient 1 (200g total / 2 = 100g per portion, 2 unid / 2 = 1 unid)
        val firstIngPerServing = perServingState.displayIngredients[0]
        assertEquals(100.0, firstIngPerServing.amountInGrams, 0.01)
        assertEquals(1.0, firstIngPerServing.displayQuantity, 0.01)
        assertEquals(150.0, firstIngPerServing.kcal, 0.01)

        // Switch to Receita Inteira
        viewModel.onDisplayModeChange(NutritionDisplayMode.WHOLE_RECIPE)
        advanceUntilIdle()

        val wholeState = viewModel.uiState.value
        assertEquals(NutritionDisplayMode.WHOLE_RECIPE, wholeState.displayMode)
        assertEquals(400.0, wholeState.displayedNutrition.kcal, 0.01)
        assertEquals(30.0, wholeState.displayedNutrition.proteinG, 0.01)
        assertEquals(40.0, wholeState.displayedNutrition.carbsG, 0.01)
        assertEquals(12.0, wholeState.displayedNutrition.fatG, 0.01)
        assertEquals(8.0, wholeState.displayedNutrition.fiberG, 0.01)

        val firstIngWhole = wholeState.displayIngredients[0]
        assertEquals(200.0, firstIngWhole.amountInGrams, 0.01)
        assertEquals(2.0, firstIngWhole.displayQuantity, 0.01)
        assertEquals(300.0, firstIngWhole.kcal, 0.01)
    }

    @Test
    fun `generateOrRefreshTips calls Gemini and persists cachedTipsJson and updatedAt in Room`() = runTest {
        profileDao.upsert(
            UserProfileEntity(
                sex = BiologicalSex.FEMALE,
                age = 28,
                heightCm = 165,
                weightKg = 62.0,
                activityLevel = ActivityLevel.MODERATE,
                goalPace = GoalPace.LIGHT_250,
                useAutoGoal = true,
                calorieGoal = 1800,
                proteinGoalG = 130,
                carbsGoalG = 190,
                fatGoalG = 58,
                onboardingCompleted = true,
            ),
        )
        val recipeId = insertSampleRecipe(servingsYield = 2.0)
        val expectedTips = HealthyTipsResult(
            resumoEquilibrio = "Boa opção equilibrada em proteínas para o seu dia.",
            sugestoesMaisSaudavel = listOf(
                HealthyTipSwap(
                    suggestion = "Troque o óleo por spray de azeite",
                    calorieImpact = "-45 kcal por porção",
                ),
            ),
            combinacoesSaudaveis = listOf("Salada de folhas verdes com limão"),
        )
        fakeAiService.tipsResult = RemoteResult.Success(expectedTips)
        currentClock = 98_765L

        val viewModel = createViewModel(recipeId)
        advanceUntilIdle()

        viewModel.toggleAssistantBubble()
        assertTrue(viewModel.uiState.value.assistantState.isExpanded)
        assertNull(viewModel.uiState.value.assistantState.tips)

        viewModel.generateOrRefreshTips()
        advanceUntilIdle()

        assertEquals(1, fakeAiService.tipsCalls)
        assertEquals(1800, fakeAiService.lastDailyGoal?.calorieGoal)
        val assistant = viewModel.uiState.value.assistantState
        assertFalse(assistant.isLoading)
        assertNull(assistant.errorMessage)
        assertEquals(expectedTips, assistant.tips)
        assertEquals(98_765L, assistant.cachedUpdatedAt)

        // Verify persisted in DAO
        val persisted = recipeDao.getById(recipeId)!!
        assertNotNull(persisted.cachedTipsJson)
        assertEquals(98_765L, persisted.cachedTipsUpdatedAt)
        assertEquals(expectedTips, json.decodeFromString<HealthyTipsResult>(persisted.cachedTipsJson!!))
    }

    @Test
    fun `loads existing cached tips offline without calling Gemini`() = runTest {
        val cachedTips = HealthyTipsResult(
            resumoEquilibrio = "Receita rica em fibras e gorduras boas do abacate.",
            sugestoesMaisSaudavel = listOf(
                HealthyTipSwap("Reduza o mel pela metade", "-30 kcal por porção"),
            ),
            combinacoesSaudaveis = listOf("Chá verde sem açúcar"),
        )
        isOnlineFlow.value = false
        val recipeId = insertSampleRecipe(
            servingsYield = 2.0,
            cachedTipsJson = json.encodeToString(cachedTips),
            cachedTipsUpdatedAt = 55_000L,
        )

        val viewModel = createViewModel(recipeId)
        advanceUntilIdle()

        val assistant = viewModel.uiState.value.assistantState
        assertFalse(viewModel.uiState.value.isOnline)
        assertEquals(cachedTips, assistant.tips)
        assertEquals(55_000L, assistant.cachedUpdatedAt)
        assertNull(assistant.errorMessage)
        assertEquals(0, fakeAiService.tipsCalls)
    }

    @Test
    fun `offline or missing api key shows friendly pt-Br error without losing existing cache`() = runTest {
        // Case 1: Offline without cache -> friendly error, zero AI calls
        isOnlineFlow.value = false
        val recipeNoCacheId = insertSampleRecipe(servingsYield = 2.0)
        val vmOffline = createViewModel(recipeNoCacheId)
        advanceUntilIdle()

        vmOffline.generateOrRefreshTips()
        advanceUntilIdle()

        assertEquals(0, fakeAiService.tipsCalls)
        assertNull(vmOffline.uiState.value.assistantState.tips)
        assertEquals(RemoteErrorKind.OFFLINE, vmOffline.uiState.value.assistantState.errorKind)
        assertNotNull(vmOffline.uiState.value.assistantState.errorMessage)

        // Case 2: Online with missing API key -> friendly error from service, cache preserved when refreshing
        isOnlineFlow.value = true
        val existingTips = HealthyTipsResult(
            resumoEquilibrio = "Cache prévio preservado.",
            sugestoesMaisSaudavel = emptyList(),
            combinacoesSaudaveis = listOf("Iogurte natural"),
        )
        val recipeWithCacheId = insertSampleRecipe(
            servingsYield = 2.0,
            cachedTipsJson = json.encodeToString(existingTips),
            cachedTipsUpdatedAt = 44_000L,
        )
        fakeAiService.tipsResult = RemoteResult.Error(
            kind = RemoteErrorKind.MISSING_API_KEY,
            messagePtBr = "Chave da API do Gemini não configurada. Adicione sua chave na aba Perfil para usar os recursos de IA.",
        )

        val vmMissingKey = createViewModel(recipeWithCacheId)
        advanceUntilIdle()

        vmMissingKey.generateOrRefreshTips()
        advanceUntilIdle()

        val assistant = vmMissingKey.uiState.value.assistantState
        assertEquals(1, fakeAiService.tipsCalls)
        assertEquals(RemoteErrorKind.MISSING_API_KEY, assistant.errorKind)
        assertTrue(assistant.errorMessage!!.contains("Perfil"))
        assertEquals(existingTips, assistant.tips)
        assertEquals(44_000L, assistant.cachedUpdatedAt)
    }

    @Test
    fun `logToMeal validates servings and records scaled snapshot in DiaryRepository`() = runTest {
        val recipeId = insertSampleRecipe(servingsYield = 2.0) // 200 kcal per serving
        val viewModel = createViewModel(recipeId)
        advanceUntilIdle()

        assertFalse(viewModel.logToMeal(MealType.LUNCH, servingsConsumed = 0.0))
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertTrue(diaryRepository.getEntriesForDate("2026-12-02").isEmpty())

        assertTrue(viewModel.logToMeal(MealType.DINNER, servingsConsumed = 1.5, date = fixedToday))
        advanceUntilIdle()

        val entries = diaryRepository.getEntriesForDate("2026-12-02")
        assertEquals(1, entries.size)
        val entry = entries.single()
        assertEquals(LogEntryType.RECIPE, entry.entryType)
        assertEquals(MealType.DINNER, entry.mealType)
        assertEquals(recipeId, entry.recipeId)
        assertEquals(1.5, entry.servingsConsumed!!, 0.01)
        assertEquals(300.0, entry.kcalConsumed, 0.01)
        assertNotNull(viewModel.uiState.value.feedbackMessage)
    }

    @Test
    fun `duplicateRecipe, toggleFavorite, saveToLibrary and deleteRecipe update repository state`() = runTest {
        val recipeId = insertSampleRecipe(
            title = "Creme de Abacate",
            source = RecipeSource.GEMINI_SEARCH,
            isInLibrary = false,
            isFavorite = false,
        )
        val viewModel = createViewModel(recipeId)
        advanceUntilIdle()

        // Favorite & save to library
        viewModel.toggleFavorite()
        viewModel.saveToLibrary()
        advanceUntilIdle()

        val updated = recipeDao.getById(recipeId)!!
        assertTrue(updated.isFavorite)
        assertTrue(updated.isInLibrary)

        // Duplicate
        viewModel.duplicateRecipe()
        advanceUntilIdle()

        val duplicatedId = viewModel.uiState.value.duplicatedRecipeId
        assertNotNull(duplicatedId)
        val duplicated = recipeDao.getByIdWithIngredients(duplicatedId!!)!!
        assertEquals("Creme de Abacate (Cópia)", duplicated.recipe.title)
        assertEquals(RecipeSource.MANUAL, duplicated.recipe.source)
        assertTrue(duplicated.recipe.isInLibrary)
        assertFalse(duplicated.recipe.isFavorite)
        assertEquals(2, duplicated.ingredients.size)

        // Delete original (non-builtin)
        viewModel.deleteRecipe()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isDeleted)
        assertNull(recipeDao.getById(recipeId))
    }

    @Test
    fun `deleteRecipe keeps notFound false while deleting and sets isDeleted only after deletion completes`() = runTest {
        val recipeId = insertSampleRecipe(title = "Sopa Verde", source = RecipeSource.MANUAL)
        val deleteGate = CompletableDeferred<Unit>()
        recipeDao.beforeDeleteHook = { deleteGate.await() }

        val viewModel = createViewModel(recipeId)
        advanceUntilIdle()

        viewModel.deleteRecipe()
        runCurrent()

        // Deletion is still suspended: must NOT trigger navigation yet and must NOT flash notFound
        assertFalse(viewModel.uiState.value.isDeleted)
        assertFalse(viewModel.uiState.value.notFound)

        deleteGate.complete(Unit)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isDeleted)
        assertFalse(viewModel.uiState.value.notFound)
        assertNull(recipeDao.getById(recipeId))
    }

    @Test
    fun `deleteRecipe blocks deleting a BUILTIN recipe, keeps it in repository, and sets errorMessage`() = runTest {
        val recipeId = insertSampleRecipe(
            title = "Receita Padrão do Catálogo",
            source = RecipeSource.BUILTIN,
        )

        val viewModel = createViewModel(recipeId)
        advanceUntilIdle()

        viewModel.deleteRecipe()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isDeleted)
        assertFalse(viewModel.uiState.value.notFound)
        assertEquals(
            "Receitas do catálogo inicial não podem ser excluídas.",
            viewModel.uiState.value.errorMessage,
        )
        assertNotNull(recipeDao.getById(recipeId))
    }

    @Test
    fun `stale OFFLINE error clears automatically when isOnlineFlow transitions back to true`() = runTest {
        // Without cache
        isOnlineFlow.value = false
        val recipeNoCacheId = insertSampleRecipe(servingsYield = 2.0)
        val vmNoCache = createViewModel(recipeNoCacheId)
        advanceUntilIdle()

        vmNoCache.generateOrRefreshTips()
        advanceUntilIdle()
        assertEquals(RemoteErrorKind.OFFLINE, vmNoCache.uiState.value.assistantState.errorKind)
        assertNotNull(vmNoCache.uiState.value.assistantState.errorMessage)

        isOnlineFlow.value = true
        advanceUntilIdle()
        assertNull(vmNoCache.uiState.value.assistantState.errorKind)
        assertNull(vmNoCache.uiState.value.assistantState.errorMessage)

        // With existing cache
        isOnlineFlow.value = false
        val cachedTips = HealthyTipsResult(
            resumoEquilibrio = "Equilíbrio adequado.",
            sugestoesMaisSaudavel = emptyList(),
            combinacoesSaudaveis = listOf("Salada verde"),
        )
        val recipeWithCacheId = insertSampleRecipe(
            servingsYield = 2.0,
            cachedTipsJson = json.encodeToString(cachedTips),
            cachedTipsUpdatedAt = 77_000L,
        )
        val vmWithCache = createViewModel(recipeWithCacheId)
        advanceUntilIdle()

        vmWithCache.generateOrRefreshTips()
        advanceUntilIdle()
        assertEquals(RemoteErrorKind.OFFLINE, vmWithCache.uiState.value.assistantState.errorKind)
        assertNotNull(vmWithCache.uiState.value.assistantState.errorMessage)

        isOnlineFlow.value = true
        advanceUntilIdle()
        assertEquals(cachedTips, vmWithCache.uiState.value.assistantState.tips)
        assertNull(vmWithCache.uiState.value.assistantState.errorKind)
        assertNull(vmWithCache.uiState.value.assistantState.errorMessage)
    }

    private suspend fun insertSampleRecipe(
        title: String = "Tigela de Abacate e Frango",
        servingsYield: Double = 2.0,
        source: RecipeSource = RecipeSource.MANUAL,
        isInLibrary: Boolean = true,
        isFavorite: Boolean = false,
        cachedTipsJson: String? = null,
        cachedTipsUpdatedAt: Long? = null,
    ): Long {
        val id = recipeDao.insertRecipe(
            RecipeEntity(
                title = title,
                normalizedTitle = TextNormalizer.normalize(title),
                servingsYield = servingsYield,
                prepInstructions = "1. Misture tudo.\n2. Sirva fresco.",
                source = source,
                isInLibrary = isInLibrary,
                isFavorite = isFavorite,
                cachedTipsJson = cachedTipsJson,
                cachedTipsUpdatedAt = cachedTipsUpdatedAt,
                createdAt = 1000L,
                updatedAt = 2000L,
            ),
        )
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(
                    recipeId = id,
                    foodItemId = null,
                    displayName = "Abacate",
                    amountInGrams = 200.0,
                    displayUnit = "unid",
                    displayQuantity = 2.0,
                    kcalTotal = 300.0,
                    proteinTotalG = 4.0,
                    carbsTotalG = 16.0,
                    fatTotalG = 10.0,
                    fiberTotalG = 6.0,
                    resolutionStatus = IngredientResolutionStatus.MATCHED_TACO,
                ),
                RecipeIngredientEntity(
                    recipeId = id,
                    foodItemId = null,
                    displayName = "Peito de frango",
                    amountInGrams = 100.0,
                    displayUnit = "g",
                    displayQuantity = 100.0,
                    kcalTotal = 100.0,
                    proteinTotalG = 26.0,
                    carbsTotalG = 24.0,
                    fatTotalG = 2.0,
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

    private class FakeAiNutritionService : AiNutritionService {
        var tipsCalls = 0
        var lastDailyGoal: DailyGoal? = null
        var tipsResult: RemoteResult<HealthyTipsResult> = RemoteResult.Error(
            kind = RemoteErrorKind.NETWORK_ERROR,
            messagePtBr = "Erro padrão de teste",
        )

        override suspend fun testConnection(apiKey: String): RemoteResult<Unit> = RemoteResult.Success(Unit)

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
        ): RemoteResult<HealthyTipsResult> {
            tipsCalls++
            lastDailyGoal = dailyGoal
            return tipsResult
        }

        override suspend fun analyzePlatePhoto(
            imageBytes: ByteArray,
            mealType: MealType?,
            hint: String?,
        ): RemoteResult<AiPlateAnalysisResult> = RemoteResult.Error(RemoteErrorKind.NETWORK_ERROR, "Não usado")

        override suspend fun extractNutritionLabel(
            imageBytes: ByteArray,
            barcode: String?,
        ): RemoteResult<AiNutritionLabelResult> = RemoteResult.Error(RemoteErrorKind.NETWORK_ERROR, "Não usado")

        override suspend fun parseNaturalMealText(
            text: String,
            mealType: MealType?,
        ): RemoteResult<List<AiDetectedFoodItem>> = RemoteResult.Error(RemoteErrorKind.NETWORK_ERROR, "Não usado")

        override suspend fun suggestForRemainingMacros(
            remaining: NutritionSummary,
            mealType: MealType,
            proteinPreference: ProteinType?,
        ): RemoteResult<List<AiMealSuggestion>> = RemoteResult.Error(RemoteErrorKind.NETWORK_ERROR, "Não usado")

        override suspend fun suggestRecipesFromFridge(
            ingredientsText: String,
            imageBytes: ByteArray?,
        ): RemoteResult<List<AiRecipeCandidate>> = RemoteResult.Error(RemoteErrorKind.NETWORK_ERROR, "Não usado")
    }

    private class InMemoryUserProfileDao : UserProfileDao {
        private val profile = MutableStateFlow<UserProfileEntity?>(null)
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
        private val items = MutableStateFlow<List<FoodItemEntity>>(emptyList())
        override fun observeAll(): Flow<List<FoodItemEntity>> = items
        override fun searchByNormalizedName(query: String): Flow<List<FoodItemEntity>> = items
        override suspend fun getAll(): List<FoodItemEntity> = items.value
        override suspend fun getById(id: Long): FoodItemEntity? = items.value.firstOrNull { it.id == id }
        override suspend fun getByExactName(name: String): FoodItemEntity? = items.value.firstOrNull { it.name == name }
        override suspend fun getByNormalizedName(normalizedName: String): FoodItemEntity? =
            items.value.firstOrNull { it.normalizedName == normalizedName }
        override suspend fun getByBarcode(barcode: String): FoodItemEntity? =
            items.value.firstOrNull { it.barcode == barcode }
        override suspend fun count(): Int = items.value.size
        override suspend fun insert(food: FoodItemEntity): Long = 1L
        override suspend fun insertAll(foods: List<FoodItemEntity>): List<Long> = emptyList()
        override suspend fun update(food: FoodItemEntity) {}
        override suspend fun deleteById(id: Long) {}
    }

    private class InMemoryRecipeDao : RecipeDao {
        private var nextRecipeId = 1L
        private var nextIngredientId = 1L
        private val recipes = MutableStateFlow<List<RecipeEntity>>(emptyList())
        private val ingredients = MutableStateFlow<List<RecipeIngredientEntity>>(emptyList())
        var beforeDeleteHook: (suspend () -> Unit)? = null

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
            beforeDeleteHook?.invoke()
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
        override suspend fun updateFavorite(id: Long, isFavorite: Boolean, updatedAt: Long) {
            recipes.value = recipes.value.map {
                if (it.id == id) it.copy(isFavorite = isFavorite, updatedAt = updatedAt) else it
            }
        }
        override suspend fun updateInLibrary(id: Long, isInLibrary: Boolean, updatedAt: Long) {
            recipes.value = recipes.value.map {
                if (it.id == id) it.copy(isInLibrary = isInLibrary, updatedAt = updatedAt) else it
            }
        }
        override suspend fun updateCachedTips(id: Long, tipsJson: String, updatedAt: Long) {
            recipes.value = recipes.value.map {
                if (it.id == id) {
                    it.copy(cachedTipsJson = tipsJson, cachedTipsUpdatedAt = updatedAt)
                } else {
                    it
                }
            }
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
}
