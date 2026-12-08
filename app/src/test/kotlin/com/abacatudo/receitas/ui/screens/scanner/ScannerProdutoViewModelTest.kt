package com.abacatudo.receitas.ui.screens.scanner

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
import com.abacatudo.receitas.data.remote.AiRefinedIngredient
import com.abacatudo.receitas.data.remote.HealthyTipsResult
import com.abacatudo.receitas.data.remote.OpenFoodFactsProduct
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.domain.parser.TextNormalizer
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class ScannerProdutoViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var foodDao: InMemoryFoodItemDao
    private lateinit var mealLogDao: InMemoryMealLogDao
    private lateinit var foodRepository: FoodRepository
    private lateinit var diaryRepository: DiaryRepository
    private lateinit var fakeAiService: FakeAiNutritionService
    private lateinit var isOnlineFlow: MutableStateFlow<Boolean>

    private var remoteFetchCalls = 0
    private var nextOffResult: RemoteResult<OpenFoodFactsProduct> =
        RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Não encontrado")

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Before
    fun setup() {
        foodDao = InMemoryFoodItemDao()
        mealLogDao = InMemoryMealLogDao()
        foodRepository = FoodRepository(foodDao, json)
        diaryRepository = DiaryRepository(mealLogDao, DummyRecipeDao(), foodDao)
        fakeAiService = FakeAiNutritionService()
        isOnlineFlow = MutableStateFlow(true)
        remoteFetchCalls = 0
    }

    private fun createViewModel(
        returnToDate: String? = "2026-12-07",
        returnToMealType: MealType? = MealType.SNACKS,
        checkIsOnline: () -> Boolean = { isOnlineFlow.value },
    ): ScannerProdutoViewModel = ScannerProdutoViewModel(
        returnToDate = returnToDate,
        returnToMealType = returnToMealType,
        foodRepository = foodRepository,
        diaryRepository = diaryRepository,
        fetchOpenFoodFacts = { ean ->
            remoteFetchCalls++
            nextOffResult
        },
        aiNutritionService = fakeAiService,
        isOnlineFlow = isOnlineFlow,
        checkIsOnline = checkIsOnline,
    )

    @Test
    fun `local barcode cache hits before calling Open Food Facts`() = runTest {
        foodDao.insert(
            FoodItemEntity(
                name = "Iogurte Natural Nestlé",
                normalizedName = TextNormalizer.normalize("Iogurte Natural Nestlé"),
                kcalPer100g = 62.0,
                proteinPer100g = 4.1,
                carbsPer100g = 5.4,
                fatPer100g = 2.6,
                fiberPer100g = 0.0,
                householdMeasuresJson = "[]",
                isCustom = true,
                createdAt = 1000L,
                barcode = "7891000100103",
                brand = "Nestlé",
            ),
        )
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.lookupBarcode("7891000100103")
        advanceUntilIdle()

        assertEquals(0, remoteFetchCalls)
        val state = viewModel.uiState.value
        assertEquals(ProductLookupSource.LOCAL_CACHE, state.lookupSource)
        assertEquals("Iogurte Natural Nestlé", state.nameText)
        assertEquals("Nestlé", state.brandText)
        assertFalse(state.showLabelFallbackCta)
    }

    @Test
    fun `open food facts lookup fills form, NOT_FOUND shows label CTA and Gemini label saves plus logs`() = runTest {
        nextOffResult = RemoteResult.Success(
            OpenFoodFactsProduct(
                barcode = "7890001112223",
                name = "Barra Proteica Crisp",
                brand = "Abacatudo Labs",
                servingSize = "45 g",
                kcalPer100g = 380.0,
                proteinPer100g = 32.0,
                carbsPer100g = 35.0,
                fatPer100g = 11.0,
                fiberPer100g = 5.0,
            ),
        )
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.lookupBarcode("7890001112223")
        advanceUntilIdle()

        assertEquals(1, remoteFetchCalls)
        assertEquals(ProductLookupSource.OPEN_FOOD_FACTS, viewModel.uiState.value.lookupSource)
        assertEquals("Barra Proteica Crisp", viewModel.uiState.value.nameText)

        // Missing EAN triggers label fallback CTA
        nextOffResult = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Produto não encontrado.")
        viewModel.lookupBarcode("7899998887776")
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.showLabelFallbackCta)

        // Gemini label extraction populates 100 g values and clears CTA
        fakeAiService.labelResult = RemoteResult.Success(
            AiNutritionLabelResult(
                productName = "Biscoito Integral Cacau",
                brand = "Integralíssimo",
                servingSizeDescription = "30 g (4 unidades)",
                kcalPer100g = 420.0,
                proteinPer100g = 9.0,
                carbsPer100g = 62.0,
                fatPer100g = 14.0,
                fiberPer100g = 6.0,
                barcode = "7899998887776",
            ),
        )
        viewModel.analyzeNutritionLabel(byteArrayOf(10, 20, 30))
        advanceUntilIdle()

        assertEquals(ProductLookupSource.GEMINI_LABEL, viewModel.uiState.value.lookupSource)
        assertFalse(viewModel.uiState.value.showLabelFallbackCta)

        viewModel.onConsumedGramsChange("30")
        viewModel.saveProduct(alsoLogToDiary = true)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.savedSuccessfully)
        val storedFood = foodRepository.findByBarcode("7899998887776")
        assertEquals("Biscoito Integral Cacau", storedFood?.name)
        assertEquals("Integralíssimo", storedFood?.brand)

        val logged = diaryRepository.getEntriesForDate("2026-12-07")
        assertEquals(1, logged.size)
        assertEquals(126.0, logged.single().kcalConsumed, 0.01) // 420 * 0.30
        assertEquals(MealType.SNACKS, logged.single().mealType)
    }

    @Test
    fun `save only normalizes barcode, sets savedSuccessfully true and savedAndLogged false`() = runTest {
        val viewModel = createViewModel(returnToDate = null, returnToMealType = null)
        advanceUntilIdle()

        viewModel.onBarcodeInputChange("789-999 8887776")
        viewModel.onNameChange("Leite Desnatado")
        viewModel.onBrandChange("Italac")
        viewModel.onKcalChange("32")
        viewModel.onProteinChange("3,2")
        viewModel.onCarbsChange("4,8")
        viewModel.onFatChange("0")

        viewModel.saveProduct(alsoLogToDiary = false)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.savedSuccessfully)
        assertFalse(state.savedAndLogged)
        assertTrue(diaryRepository.getEntriesForDate("2026-12-07").isEmpty())

        val stored = foodRepository.findByBarcode("7899998887776")
        assertEquals("Leite Desnatado", stored?.name)
        assertEquals("Italac", stored?.brand)
        assertEquals("7899998887776", stored?.barcode)
    }

    @Test
    fun `per serving basis normalizes nutrition to 100g and saves porcao household measure`() = runTest {
        val viewModel = createViewModel(returnToDate = null, returnToMealType = null)
        advanceUntilIdle()

        viewModel.onBarcodeInputChange("7891112223334")
        viewModel.onNameChange("Biscoito Integral Cacau")
        viewModel.onInputBasisChange(NutritionInputBasis.PER_SERVING)
        viewModel.onServingSizeGramsChange("30")
        viewModel.onKcalChange("126")
        viewModel.onProteinChange("2,7")
        viewModel.onCarbsChange("18,6")
        viewModel.onFatChange("4,2")
        viewModel.onFiberChange("1,8")

        viewModel.saveProduct(alsoLogToDiary = false)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.savedSuccessfully)
        val stored = foodRepository.findByBarcode("7891112223334")!!
        assertEquals(420.0, stored.kcalPer100g, 0.01)
        assertEquals(9.0, stored.proteinPer100g, 0.01)
        assertEquals(62.0, stored.carbsPer100g, 0.01)
        assertEquals(14.0, stored.fatPer100g, 0.01)
        assertEquals(6.0, stored.fiberPer100g, 0.01)

        val measures = foodRepository.decodeMeasures(stored.householdMeasuresJson)
        assertEquals(1, measures.size)
        assertEquals("porção", measures.single().name)
        assertEquals(30.0, measures.single().grams, 0.01)
    }

    @Test
    fun `open food facts product with quality warning activates label CTA and exposes warning`() = runTest {
        nextOffResult = RemoteResult.Success(
            OpenFoodFactsProduct(
                barcode = "7890009998881",
                name = "Granola Duvidosa",
                brand = "Marca X",
                servingSize = "40 g",
                kcalPer100g = 850.0,
                proteinPer100g = 8.0,
                carbsPer100g = 60.0,
                fatPer100g = 12.0,
                fiberPer100g = 5.0,
                servingQuantityGrams = 40.0,
                nutritionDataPer = "100g",
                dataQualityWarningPtBr = "Atenção: as calorias divergem dos macros.",
            ),
        )
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.lookupBarcode("7890009998881")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(ProductLookupSource.OPEN_FOOD_FACTS, state.lookupSource)
        assertTrue(state.showLabelFallbackCta)
        assertEquals("Atenção: as calorias divergem dos macros.", state.dataQualityWarning)
        assertEquals("40", state.servingSizeGramsText)
    }

    @Test
    fun `analyzeNutritionLabel uses live checkIsOnline instead of stale isOnlineFlow value`() = runTest {
        isOnlineFlow.value = false
        fakeAiService.labelResult = RemoteResult.Success(
            AiNutritionLabelResult(
                productName = "Biscoito Sem Açúcar",
                brand = "Marca Real",
                servingSizeDescription = "30 g",
                kcalPer100g = 410.0,
                proteinPer100g = 8.0,
                carbsPer100g = 64.0,
                fatPer100g = 12.0,
                fiberPer100g = 5.0,
            ),
        )
        val onlineVm = createViewModel(checkIsOnline = { true })
        advanceUntilIdle()

        onlineVm.analyzeNutritionLabel(byteArrayOf(1, 2, 3))
        advanceUntilIdle()

        assertEquals(ProductLookupSource.GEMINI_LABEL, onlineVm.uiState.value.lookupSource)
        assertEquals("Biscoito Sem Açúcar", onlineVm.uiState.value.nameText)

        val offlineVm = createViewModel(checkIsOnline = { false })
        advanceUntilIdle()
        offlineVm.analyzeNutritionLabel(byteArrayOf(1, 2, 3))
        advanceUntilIdle()
        assertEquals("Sem conexão com a internet para ler o rótulo com o Gemini.", offlineVm.uiState.value.lookupError)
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
        var labelResult: RemoteResult<AiNutritionLabelResult> =
            RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Não identificado")

        override suspend fun testConnection(apiKey: String): RemoteResult<Unit> = RemoteResult.Success(Unit)
        override suspend fun searchRecipes(query: String): RemoteResult<List<AiRecipeCandidate>> = RemoteResult.Success(emptyList())
        override suspend fun refineImportedIngredients(title: String, rawIngredients: List<String>): RemoteResult<List<AiRefinedIngredient>> = RemoteResult.Success(emptyList())
        override suspend fun generateHealthyTips(recipeTitle: String, servingsYield: Double, perServing: NutritionSummary, ingredientSummaries: List<String>, dailyGoal: DailyGoal): RemoteResult<HealthyTipsResult> =
            RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")
        override suspend fun analyzePlatePhoto(imageBytes: ByteArray, mealType: MealType?, hint: String?): RemoteResult<AiPlateAnalysisResult> =
            RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")
        override suspend fun extractNutritionLabel(imageBytes: ByteArray, barcode: String?): RemoteResult<AiNutritionLabelResult> = labelResult
        override suspend fun parseNaturalMealText(text: String, mealType: MealType?): RemoteResult<List<AiDetectedFoodItem>> = RemoteResult.Success(emptyList())
        override suspend fun suggestForRemainingMacros(remaining: NutritionSummary, mealType: MealType, proteinPreference: ProteinType?): RemoteResult<List<AiMealSuggestion>> = RemoteResult.Success(emptyList())
        override suspend fun suggestRecipesFromFridge(ingredientsText: String, imageBytes: ByteArray?): RemoteResult<List<AiRecipeCandidate>> = RemoteResult.Success(emptyList())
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
        override suspend fun deleteById(id: Long) {}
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
}
