package com.abacatudo.receitas.ui.screens.inteligente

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
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.DetectionConfidence
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.domain.model.SmartEntryMode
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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class RegistroInteligenteViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var foodDao: InMemoryFoodItemDao
    private lateinit var mealLogDao: InMemoryMealLogDao
    private lateinit var foodRepository: FoodRepository
    private lateinit var diaryRepository: DiaryRepository
    private lateinit var fakeAiService: FakeAiNutritionService
    private lateinit var isOnlineFlow: MutableStateFlow<Boolean>

    private val fixedToday = LocalDate.of(2026, 12, 7)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Before
    fun setup() {
        foodDao = InMemoryFoodItemDao()
        mealLogDao = InMemoryMealLogDao()
        foodRepository = FoodRepository(foodDao, json)
        diaryRepository = DiaryRepository(mealLogDao, DummyRecipeDao(), foodDao)
        fakeAiService = FakeAiNutritionService()
        isOnlineFlow = MutableStateFlow(true)
    }

    private suspend fun seedFoods() {
        foodDao.insert(
            FoodItemEntity(
                name = "Ovo de galinha cozido",
                normalizedName = TextNormalizer.normalize("Ovo de galinha cozido"),
                kcalPer100g = 146.0,
                proteinPer100g = 13.3,
                carbsPer100g = 0.6,
                fatPer100g = 9.5,
                fiberPer100g = 0.0,
                householdMeasuresJson = json.encodeToString(listOf(HouseholdMeasure("unidade", 50.0))),
                isCustom = false,
                createdAt = 1000L,
            ),
        )
        foodDao.insert(
            FoodItemEntity(
                name = "Arroz integral cozido",
                normalizedName = TextNormalizer.normalize("Arroz integral cozido"),
                kcalPer100g = 124.0,
                proteinPer100g = 2.6,
                carbsPer100g = 25.8,
                fatPer100g = 1.0,
                fiberPer100g = 2.7,
                householdMeasuresJson = json.encodeToString(listOf(HouseholdMeasure("colher de sopa", 25.0))),
                isCustom = false,
                createdAt = 1000L,
            ),
        )
    }

    private fun createViewModel(
        mode: SmartEntryMode = SmartEntryMode.TEXT_OR_VOICE,
        checkIsOnline: () -> Boolean = { isOnlineFlow.value },
    ): RegistroInteligenteViewModel = RegistroInteligenteViewModel(
        date = "2026-12-07",
        initialMealType = MealType.LUNCH,
        initialMode = mode,
        foodRepository = foodRepository,
        diaryRepository = diaryRepository,
        aiNutritionService = fakeAiService,
        isOnlineFlow = isOnlineFlow,
        todayProvider = { fixedToday },
        checkIsOnline = checkIsOnline,
    )

    @Test
    fun `offline natural text parser matches TACO items and scales nutrition on gram edit`() = runTest {
        seedFoods()
        val viewModel = createViewModel(SmartEntryMode.TEXT_OR_VOICE)
        advanceUntilIdle()

        viewModel.onNaturalTextChange("2 ovos cozidos e 100 g de arroz integral")
        viewModel.analyzeTextOffline()
        advanceUntilIdle()

        val items = viewModel.uiState.value.reviewItems
        assertEquals(2, items.size)
        assertTrue(items.all { it.origin == SmartItemOrigin.TACO_LOCAL })
        val eggItem = items.first { it.name.contains("Ovo", ignoreCase = true) }
        assertEquals(100.0, eggItem.amountInGrams, 0.01)
        assertEquals(146.0, eggItem.nutrition.kcal, 0.01)

        // Update grams to 150 g -> 146 * 1.5 = 219 kcal
        assertTrue(viewModel.updateItemGrams(eggItem.id, 150.0))
        val updatedEgg = viewModel.uiState.value.reviewItems.first { it.id == eggItem.id }
        assertEquals(219.0, updatedEgg.nutrition.kcal, 0.01)
    }

    @Test
    fun `gemini refinement and swap with TACO convert origin cleanly`() = runTest {
        seedFoods()
        fakeAiService.naturalTextResult = RemoteResult.Success(
            listOf(
                AiDetectedFoodItem(
                    name = "Arroz branco estimado",
                    amountInGrams = 150.0,
                    displayUnit = "g",
                    displayQuantity = 150.0,
                    kcal = 192.0,
                    proteinG = 3.8,
                    carbsG = 42.0,
                    fatG = 0.3,
                    confidence = "LOW",
                ),
            ),
        )
        val viewModel = createViewModel(SmartEntryMode.TEXT_OR_VOICE)
        advanceUntilIdle()

        viewModel.onNaturalTextChange("um prato de arroz")
        viewModel.refineTextWithGemini()
        advanceUntilIdle()

        val aiItem = viewModel.uiState.value.reviewItems.single()
        assertEquals(SmartItemOrigin.AI_ESTIMATED, aiItem.origin)
        assertEquals(DetectionConfidence.LOW, aiItem.confidence)

        val integralRice = foodDao.getAll().first { it.name.contains("Arroz integral") }
        viewModel.swapItemWithFood(aiItem.id, integralRice)

        val swapped = viewModel.uiState.value.reviewItems.single()
        assertEquals(SmartItemOrigin.TACO_LOCAL, swapped.origin)
        assertEquals(integralRice.id, swapped.foodItemId)
        assertEquals(150.0, swapped.amountInGrams, 0.01)
        assertEquals(186.0, swapped.nutrition.kcal, 0.01) // 124 * 1.5
    }

    @Test
    fun `plate photo populates AI items with confidence and confirmAndLogAll writes selected items`() = runTest {
        seedFoods()
        fakeAiService.plateResult = RemoteResult.Success(
            AiPlateAnalysisResult(
                mealSummary = "Prato equilibrado com frango e salada",
                items = listOf(
                    AiDetectedFoodItem("Frango grelhado", 150.0, "g", 150.0, 238.5, 48.0, 0.0, 3.8, confidence = "HIGH"),
                    AiDetectedFoodItem("Batata doce cozida", 100.0, "g", 100.0, 77.0, 0.6, 18.4, 0.1, confidence = "MEDIUM"),
                ),
            ),
        )
        val viewModel = createViewModel(SmartEntryMode.PLATE_PHOTO)
        advanceUntilIdle()

        viewModel.analyzePlatePhoto(byteArrayOf(1, 2, 3, 4))
        advanceUntilIdle()

        val stateAfterPhoto = viewModel.uiState.value
        assertEquals("Prato equilibrado com frango e salada", stateAfterPhoto.mealSummary)
        assertEquals(2, stateAfterPhoto.reviewItems.size)
        assertEquals(DetectionConfidence.HIGH, stateAfterPhoto.reviewItems[0].confidence)
        assertEquals(DetectionConfidence.MEDIUM, stateAfterPhoto.reviewItems[1].confidence)

        // Deselect second item so only first gets logged
        viewModel.toggleItemSelected(stateAfterPhoto.reviewItems[1].id)
        viewModel.confirmAndLogAll()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.didLogSuccessfully)
        val logged = diaryRepository.getEntriesForDate("2026-12-07")
        assertEquals(1, logged.size)
        assertEquals("Frango grelhado", logged.single().titleSnapshot)
        assertEquals(MealType.LUNCH, logged.single().mealType)
        assertEquals(LogEntryType.FOOD, logged.single().entryType)
    }

    @Test
    fun `analyzePlatePhoto uses live checkIsOnline even when cached isOnlineFlow is false`() = runTest {
        isOnlineFlow.value = false
        fakeAiService.plateResult = RemoteResult.Success(
            AiPlateAnalysisResult(
                mealSummary = "Prato enviado após câmera",
                items = listOf(
                    AiDetectedFoodItem("Arroz branco", 100.0, "g", 100.0, 128.0, 2.5, 28.1, 0.2, confidence = "HIGH"),
                ),
            ),
        )
        val viewModel = createViewModel(SmartEntryMode.PLATE_PHOTO, checkIsOnline = { true })
        advanceUntilIdle()

        viewModel.analyzePlatePhoto(byteArrayOf(5, 6, 7, 8))
        advanceUntilIdle()

        assertEquals("Prato enviado após câmera", viewModel.uiState.value.mealSummary)
        assertEquals(1, viewModel.uiState.value.reviewItems.size)
        assertEquals(null, viewModel.uiState.value.errorMessage)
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
        var plateResult: RemoteResult<AiPlateAnalysisResult> = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "vazio")
        var naturalTextResult: RemoteResult<List<AiDetectedFoodItem>> = RemoteResult.Success(emptyList())

        override suspend fun testConnection(apiKey: String): RemoteResult<Unit> = RemoteResult.Success(Unit)
        override suspend fun searchRecipes(query: String): RemoteResult<List<AiRecipeCandidate>> = RemoteResult.Success(emptyList())
        override suspend fun refineImportedIngredients(title: String, rawIngredients: List<String>): RemoteResult<List<AiRefinedIngredient>> = RemoteResult.Success(emptyList())
        override suspend fun generateHealthyTips(recipeTitle: String, servingsYield: Double, perServing: NutritionSummary, ingredientSummaries: List<String>, dailyGoal: DailyGoal): RemoteResult<HealthyTipsResult> =
            RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")
        override suspend fun analyzePlatePhoto(imageBytes: ByteArray, mealType: MealType?, hint: String?): RemoteResult<AiPlateAnalysisResult> = plateResult
        override suspend fun extractNutritionLabel(imageBytes: ByteArray, barcode: String?): RemoteResult<AiNutritionLabelResult> =
            RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")
        override suspend fun parseNaturalMealText(text: String, mealType: MealType?): RemoteResult<List<AiDetectedFoodItem>> = naturalTextResult
        override suspend fun suggestForRemainingMacros(remaining: NutritionSummary, mealType: MealType, proteinPreference: ProteinType?): RemoteResult<List<AiMealSuggestion>> =
            RemoteResult.Success(emptyList())
        override suspend fun suggestRecipesFromFridge(ingredientsText: String, imageBytes: ByteArray?): RemoteResult<List<AiRecipeCandidate>> =
            RemoteResult.Success(emptyList())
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
        override suspend fun update(food: FoodItemEntity) {}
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
