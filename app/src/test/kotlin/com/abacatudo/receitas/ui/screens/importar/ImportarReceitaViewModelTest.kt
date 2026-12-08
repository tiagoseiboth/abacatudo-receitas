package com.abacatudo.receitas.ui.screens.importar

import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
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
import com.abacatudo.receitas.data.remote.RecipeWebScraper
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.domain.parser.TextNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.concurrent.TimeUnit
import org.junit.After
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
class ImportarReceitaViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var server: MockWebServer
    private lateinit var foodDao: InMemoryFoodItemDao
    private lateinit var recipeDao: InMemoryRecipeDao
    private lateinit var foodRepository: FoodRepository
    private lateinit var recipeRepository: RecipeRepository
    private lateinit var fakeAiService: FakeAiNutritionService
    private lateinit var isOnlineFlow: MutableStateFlow<Boolean>
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        foodDao = InMemoryFoodItemDao()
        recipeDao = InMemoryRecipeDao()
        foodRepository = FoodRepository(foodDao, json)
        recipeRepository = RecipeRepository(recipeDao)
        fakeAiService = FakeAiNutritionService()
        isOnlineFlow = MutableStateFlow(true)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun createViewModel(): ImportarReceitaViewModel = ImportarReceitaViewModel(
        recipeWebScraper = RecipeWebScraper(
            okHttpClient = OkHttpClient(),
            isOnline = { isOnlineFlow.value },
            allowCleartextHttp = true,
        ),
        foodRepository = foodRepository,
        recipeRepository = recipeRepository,
        aiNutritionService = fakeAiService,
        isOnlineFlow = isOnlineFlow,
        clockProvider = { 7000L },
    )

    @Test
    fun `parses pasted text offline into review step refines unresolved with Gemini and blocks save until valid`() = runTest {
        insertFood(
            name = "Aveia em flocos",
            kcalPer100g = 400.0,
            proteinPer100g = 14.0,
            carbsPer100g = 66.0,
            fatPer100g = 8.0,
            measures = listOf(HouseholdMeasure("colher de sopa", 15.0)),
        )
        val melId = insertFood(
            name = "Mel de abelha",
            kcalPer100g = 300.0,
            proteinPer100g = 0.0,
            carbsPer100g = 80.0,
            fatPer100g = 0.0,
            measures = listOf(HouseholdMeasure("colher de sopa", 20.0)),
        )

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onTabSelected(ImportTab.TEXT)
        viewModel.onPastedTextInputChange(
            """
            Mingau Proteico
            Rendimento: 2 porções
            Ingredientes:
            - 2 colheres de sopa de aveia em flocos
            - 1 scoop de whey isolado baunilha
            Modo de preparo:
            Misture tudo e aqueça.
            """.trimIndent(),
        )
        viewModel.parsePastedText()
        advanceUntilIdle()

        var state = viewModel.uiState.value
        assertEquals(ImportStep.REVIEW, state.step)
        assertEquals(RecipeSource.IMPORTED_TEXT, state.importedSource)
        assertEquals("Mingau Proteico", state.reviewTitle)
        assertEquals("2", state.reviewServingsYieldText)
        assertEquals(2, state.reviewIngredients.size)

        val aveiaItem = state.reviewIngredients[0]
        assertEquals(IngredientResolutionStatus.MATCHED_TACO, aveiaItem.status)
        assertEquals(30.0, aveiaItem.amountInGrams, 0.01)
        assertEquals(120.0, aveiaItem.kcalTotal, 0.01)

        val wheyItem = state.reviewIngredients[1]
        assertEquals(IngredientResolutionStatus.UNRESOLVED, wheyItem.status)

        // Mandatory review: cannot save while UNRESOLVED exists
        assertFalse(viewModel.saveImportedRecipe())
        assertNotNull(viewModel.uiState.value.validationError)

        // Refine unresolved with Gemini
        fakeAiService.refineResult = RemoteResult.Success(
            listOf(
                AiRefinedIngredient(
                    rawLine = wheyItem.rawLine,
                    name = "Whey protein isolado",
                    amountInGrams = 30.0,
                    displayUnit = "scoop",
                    displayQuantity = 1.0,
                    kcal = 110.0,
                    proteinG = 25.0,
                    carbsG = 1.5,
                    fatG = 0.5,
                    fiberG = 0.0,
                ),
            ),
        )
        viewModel.refineWithGemini()
        advanceUntilIdle()

        state = viewModel.uiState.value
        assertEquals(1, fakeAiService.refineCalls)
        assertEquals(IngredientResolutionStatus.GEMINI_ESTIMATED, state.reviewIngredients[1].status)
        assertEquals(230.0, state.nutritionBreakdown.total.kcal, 0.01)
        assertEquals(115.0, state.nutritionBreakdown.perServing.kcal, 0.01)

        // Also allow swapping to local catalog and editing grams
        val mel = foodDao.getById(melId)!!
        viewModel.replaceIngredientFood(state.reviewIngredients[1].localKey, mel)
        assertTrue(viewModel.updateIngredientGrams(state.reviewIngredients[1].localKey, 20.0))
        state = viewModel.uiState.value
        assertEquals(IngredientResolutionStatus.MATCHED_TACO, state.reviewIngredients[1].status)
        assertEquals(180.0, state.nutritionBreakdown.total.kcal, 0.01)

        assertTrue(viewModel.saveImportedRecipe())
        advanceUntilIdle()

        state = viewModel.uiState.value
        assertNull(state.validationError)
        assertNotNull(state.savedRecipeId)
        val saved = recipeRepository.getRecipe(state.savedRecipeId!!)!!
        assertEquals("Mingau Proteico", saved.recipe.title)
        assertEquals(RecipeSource.IMPORTED_TEXT, saved.recipe.source)
        assertTrue(saved.recipe.isInLibrary)
    }

    @Test
    fun `fetchFromUrl handles SCRAPE_BLOCKED keeping state and suggesting paste tab`() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("Forbidden"))
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onPastedTextInputChange("texto já digitado")
        viewModel.onUrlInputChange(server.url("/receita-bloqueada").toString())
        viewModel.fetchFromUrl()
        awaitUrlFetch(viewModel)

        val state = viewModel.uiState.value
        assertEquals(ImportStep.INPUT, state.step)
        assertNotNull(state.urlErrorMessage)
        assertTrue(state.suggestPasteFallback)
        assertEquals("texto já digitado", state.pastedTextInput)

        viewModel.switchToPasteTabWithFallback()
        assertEquals(ImportTab.TEXT, viewModel.uiState.value.activeTab)
        assertEquals("texto já digitado", viewModel.uiState.value.pastedTextInput)
    }

    @Test
    fun `fetchFromUrl extracts JSON-LD recipe into review step with IMPORTED_URL source`() = runTest {
        insertFood("Abacate", 96.0, 1.2, 6.0, 8.4)
        val html = """
            <html><head>
            <script type="application/ld+json">
            {
              "@context": "https://schema.org",
              "@type": "Recipe",
              "name": "Creme de Abacate",
              "recipeYield": "2 porções",
              "recipeIngredient": ["200 g de abacate"],
              "recipeInstructions": ["Bata até ficar cremoso."]
            }
            </script>
            </head><body></body></html>
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(html))

        val url = server.url("/creme-de-abacate").toString()
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onUrlInputChange(url)
        viewModel.fetchFromUrl()
        awaitUrlFetch(viewModel)

        val state = viewModel.uiState.value
        assertEquals(ImportStep.REVIEW, state.step)
        assertEquals(RecipeSource.IMPORTED_URL, state.importedSource)
        assertEquals(url, state.importedSourceUrl)
        assertEquals("Creme de Abacate", state.reviewTitle)
        assertEquals(1, state.reviewIngredients.size)
        assertEquals(IngredientResolutionStatus.MATCHED_TACO, state.reviewIngredients.first().status)
        assertEquals(192.0, state.nutritionBreakdown.total.kcal, 0.01)
    }

    @Test
    fun `switching tab and parsing pasted text cancels slow fetchFromUrl so stale URL result cannot overwrite review state`() = runTest {
        insertFood("Aveia em flocos", 400.0, 14.0, 66.0, 8.0)
        insertFood("Abacate", 96.0, 1.2, 6.0, 8.4)
        val slowHtml = """
            <html><head>
            <script type="application/ld+json">
            {
              "@context": "https://schema.org",
              "@type": "Recipe",
              "name": "Receita Lenta da URL",
              "recipeYield": "4 porções",
              "recipeIngredient": ["200 g de abacate", "100 g de aveia"],
              "recipeInstructions": ["Misture tudo."]
            }
            </script>
            </head><body></body></html>
        """.trimIndent()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(slowHtml)
                .setBodyDelay(350, TimeUnit.MILLISECONDS),
        )

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onUrlInputChange(server.url("/lenta").toString())
        viewModel.fetchFromUrl()
        assertTrue(viewModel.uiState.value.isLoadingUrl)

        // User switches to Texto Colado while URL fetch is still in flight and parses offline text
        viewModel.onTabSelected(ImportTab.TEXT)
        assertFalse(viewModel.uiState.value.isLoadingUrl)

        viewModel.onPastedTextInputChange(
            """
            Mingau Rápido Offline
            Rendimento: 1 porção
            Ingredientes:
            - 50 g de aveia em flocos
            """.trimIndent(),
        )
        viewModel.parsePastedText()
        advanceUntilIdle()

        // Allow enough real time for the delayed MockWebServer response if it wasn't cancelled
        withContext(Dispatchers.Default) { delay(500) }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoadingUrl)
        assertEquals(ImportStep.REVIEW, state.step)
        assertEquals(RecipeSource.IMPORTED_TEXT, state.importedSource)
        assertEquals("Mingau Rápido Offline", state.reviewTitle)
        assertEquals(1, state.reviewIngredients.size)
        assertEquals("Aveia em flocos", state.reviewIngredients.single().displayName)
    }

    @Test
    fun `editing ingredient during refineWithGemini cancels stale refinement`() = runTest {
        val melId = insertFood("Mel de abelha", 300.0, 0.0, 80.0, 0.0)
        fakeAiService.refineDelayMs = 200L
        fakeAiService.refineResult = RemoteResult.Success(
            listOf(
                AiRefinedIngredient(
                    rawLine = "1 scoop de whey isolado",
                    name = "Whey protein (IA)",
                    amountInGrams = 30.0,
                    displayUnit = "scoop",
                    displayQuantity = 1.0,
                    kcal = 110.0,
                    proteinG = 25.0,
                    carbsG = 1.5,
                    fatG = 0.5,
                ),
            ),
        )

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onTabSelected(ImportTab.TEXT)
        viewModel.onPastedTextInputChange(
            """
            Vitamina
            Ingredientes:
            - 1 scoop de whey isolado
            """.trimIndent(),
        )
        viewModel.parsePastedText()
        advanceUntilIdle()

        val key = viewModel.uiState.value.reviewIngredients.single().localKey
        viewModel.refineWithGemini()
        assertTrue(viewModel.uiState.value.isRefiningWithGemini)

        // User swaps to Mel de abelha manually while Gemini is still running
        val mel = foodDao.getById(melId)!!
        viewModel.replaceIngredientFood(key, mel)
        assertFalse(viewModel.uiState.value.isRefiningWithGemini)

        advanceUntilIdle()
        val item = viewModel.uiState.value.reviewIngredients.single()
        assertEquals("Mel de abelha", item.displayName)
        assertEquals(IngredientResolutionStatus.MATCHED_TACO, item.status)
    }

    private suspend fun TestScope.awaitUrlFetch(viewModel: ImportarReceitaViewModel) {
        val deadline = System.currentTimeMillis() + 5_000L
        while (viewModel.uiState.value.isLoadingUrl && System.currentTimeMillis() < deadline) {
            advanceUntilIdle()
            if (viewModel.uiState.value.isLoadingUrl) {
                withContext(Dispatchers.Default) { delay(10) }
            }
        }
        advanceUntilIdle()
    }

    private suspend fun insertFood(
        name: String,
        kcalPer100g: Double,
        proteinPer100g: Double,
        carbsPer100g: Double,
        fatPer100g: Double,
        measures: List<HouseholdMeasure> = emptyList(),
    ): Long = foodDao.insert(
        FoodItemEntity(
            name = name,
            normalizedName = TextNormalizer.normalize(name),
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
        var refineCalls = 0
        var refineDelayMs = 0L
        var refineResult: RemoteResult<List<AiRefinedIngredient>> = RemoteResult.Success(emptyList())

        override suspend fun testConnection(apiKey: String): RemoteResult<Unit> = RemoteResult.Success(Unit)

        override suspend fun searchRecipes(query: String): RemoteResult<List<AiRecipeCandidate>> =
            RemoteResult.Success(emptyList())

        override suspend fun refineImportedIngredients(
            title: String,
            rawIngredients: List<String>,
        ): RemoteResult<List<AiRefinedIngredient>> {
            refineCalls++
            if (refineDelayMs > 0L) {
                kotlinx.coroutines.delay(refineDelayMs)
            }
            return refineResult
        }

        override suspend fun generateHealthyTips(
            recipeTitle: String,
            servingsYield: Double,
            perServing: NutritionSummary,
            ingredientSummaries: List<String>,
            dailyGoal: DailyGoal,
        ): RemoteResult<HealthyTipsResult> = RemoteResult.Error(RemoteErrorKind.NETWORK_ERROR, "Não usado")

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

    private class InMemoryFoodItemDao : FoodItemDao {
        private var nextId = 1L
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
}
