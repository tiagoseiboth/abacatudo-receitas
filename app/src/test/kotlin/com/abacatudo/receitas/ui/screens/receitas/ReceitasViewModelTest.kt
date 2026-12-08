package com.abacatudo.receitas.ui.screens.receitas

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
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.data.remote.AiRecipeCandidate
import com.abacatudo.receitas.data.remote.AiRecipeIngredient
import com.abacatudo.receitas.data.remote.AiRefinedIngredient
import com.abacatudo.receitas.data.remote.HealthyTipsResult
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.domain.parser.TextNormalizer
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
class ReceitasViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var recipeDao: InMemoryRecipeDao
    private lateinit var mealLogDao: InMemoryMealLogDao
    private lateinit var foodDao: InMemoryFoodItemDao
    private lateinit var recipeRepository: RecipeRepository
    private lateinit var diaryRepository: DiaryRepository
    private lateinit var fakeAiService: FakeAiNutritionService
    private lateinit var isOnlineFlow: MutableStateFlow<Boolean>

    private val fixedToday = LocalDate.of(2026, 12, 2)

    @Before
    fun setup() {
        recipeDao = InMemoryRecipeDao()
        mealLogDao = InMemoryMealLogDao()
        foodDao = InMemoryFoodItemDao()
        recipeRepository = RecipeRepository(recipeDao)
        diaryRepository = DiaryRepository(mealLogDao, recipeDao, foodDao)
        fakeAiService = FakeAiNutritionService()
        isOnlineFlow = MutableStateFlow(true)
    }

    private fun createViewModel(): ReceitasViewModel = ReceitasViewModel(
        recipeRepository = recipeRepository,
        diaryRepository = diaryRepository,
        aiNutritionService = fakeAiService,
        isOnlineFlow = isOnlineFlow,
        todayProvider = { fixedToday },
        clockProvider = { 5000L },
    )

    @Test
    fun `filters by chip Todas Favoritas Minhas and Catalogo and searches title and ingredients ignoring accents`() = runTest {
        insertSampleRecipe(
            title = "Vitamina de Abacate",
            ingredientNames = listOf("Abacate", "Leite desnatado"),
            source = RecipeSource.BUILTIN,
            isFavorite = true,
        )
        insertSampleRecipe(
            title = "Frango com Batata Doce",
            ingredientNames = listOf("Peito de frango", "Limão tahiti"),
            source = RecipeSource.MANUAL,
            isFavorite = false,
        )
        insertSampleRecipe(
            title = "Receita Só do Diário",
            ingredientNames = listOf("Ovo"),
            source = RecipeSource.GEMINI_SEARCH,
            isInLibrary = false,
            isFavorite = false,
        )

        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(2, viewModel.uiState.value.recipes.size)

        viewModel.onFilterSelected(RecipeLibraryFilter.FAVORITAS)
        advanceUntilIdle()
        assertEquals(listOf("Vitamina de Abacate"), viewModel.uiState.value.recipes.map { it.recipeWithIngredients.recipe.title })

        viewModel.onFilterSelected(RecipeLibraryFilter.MINHAS)
        advanceUntilIdle()
        assertEquals(listOf("Frango com Batata Doce"), viewModel.uiState.value.recipes.map { it.recipeWithIngredients.recipe.title })

        viewModel.onFilterSelected(RecipeLibraryFilter.CATALOGO)
        advanceUntilIdle()
        assertEquals(listOf("Vitamina de Abacate"), viewModel.uiState.value.recipes.map { it.recipeWithIngredients.recipe.title })

        viewModel.onFilterSelected(RecipeLibraryFilter.TODAS)
        viewModel.onSearchQueryChange("limao")
        advanceUntilIdle()
        assertEquals(listOf("Frango com Batata Doce"), viewModel.uiState.value.recipes.map { it.recipeWithIngredients.recipe.title })
    }

    @Test
    fun `filters recipes by proteinType and category`() = runTest {
        insertSampleRecipe(
            title = "Tilápia Assada com Ervas",
            ingredientNames = listOf("Filé de tilápia"),
            source = RecipeSource.BUILTIN,
            category = "Almoço",
            proteinType = ProteinType.PEIXE.name,
        )
        insertSampleRecipe(
            title = "Salmão ao Limão",
            ingredientNames = listOf("Salmão"),
            source = RecipeSource.BUILTIN,
            category = "Jantar",
            proteinType = ProteinType.PEIXE.name,
        )
        insertSampleRecipe(
            title = "Frango Grelhado",
            ingredientNames = listOf("Peito de frango"),
            source = RecipeSource.BUILTIN,
            category = "Almoço",
            proteinType = ProteinType.AVES.name,
        )

        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(listOf("Almoço", "Jantar"), viewModel.uiState.value.availableCategories)

        viewModel.onProteinTypeSelected(ProteinType.PEIXE)
        advanceUntilIdle()
        assertEquals(
            listOf("Tilápia Assada com Ervas", "Salmão ao Limão"),
            viewModel.uiState.value.recipes.map { it.recipeWithIngredients.recipe.title },
        )

        viewModel.onCategorySelected("Jantar")
        advanceUntilIdle()
        assertEquals(
            listOf("Salmão ao Limão"),
            viewModel.uiState.value.recipes.map { it.recipeWithIngredients.recipe.title },
        )

        viewModel.onProteinTypeSelected(null)
        viewModel.onCategorySelected(null)
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.recipes.size)
    }

    @Test
    fun `toggleFavorite updates recipe favorite state in repository`() = runTest {
        val recipeId = insertSampleRecipe(
            title = "Bowl de Aveia",
            ingredientNames = listOf("Aveia"),
            source = RecipeSource.MANUAL,
            isFavorite = false,
        )
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.toggleFavorite(recipeId, currentIsFavorite = false)
        advanceUntilIdle()
        assertTrue(recipeDao.getById(recipeId)!!.isFavorite)

        viewModel.toggleFavorite(recipeId, currentIsFavorite = true)
        advanceUntilIdle()
        assertFalse(recipeDao.getById(recipeId)!!.isFavorite)
    }

    @Test
    fun `searchWithGemini handles offline gracefully without losing local state`() = runTest {
        insertSampleRecipe("Salada Verde", listOf("Alface"), RecipeSource.BUILTIN)
        isOnlineFlow.value = false
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onSearchQueryChange("panqueca de banana")
        viewModel.searchWithGemini()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.showGeminiSheet)
        assertTrue(state.geminiResults.isEmpty())
        assertNotNull(state.geminiErrorMessage)
        assertEquals("panqueca de banana", state.searchQuery)
        assertEquals(0, fakeAiService.searchCalls)
    }

    @Test
    fun `searchWithGemini saves candidate to library or logs directly with isInLibrary false`() = runTest {
        val candidateA = AiRecipeCandidate(
            title = "Panqueca Proteica de Banana",
            servingsYield = 2.0,
            prepInstructions = "Amasse a banana, misture com ovo e aveia e grelhe.",
            ingredients = listOf(
                AiRecipeIngredient("Banana prata", 100.0, "unid", 1.0, 98.0, 1.3, 26.0, 0.1, 2.0),
                AiRecipeIngredient("Ovo de galinha", 100.0, "unid", 2.0, 146.0, 13.3, 0.6, 9.5, 0.0),
            ),
        )
        val candidateB = AiRecipeCandidate(
            title = "Mousse Fit de Abacate",
            servingsYield = 1.0,
            prepInstructions = "Bata tudo no liquidificador.",
            ingredients = listOf(
                AiRecipeIngredient("Abacate", 150.0, "g", 150.0, 240.0, 3.0, 12.0, 21.0, 9.0),
            ),
        )
        fakeAiService.searchResult = RemoteResult.Success(listOf(candidateA, candidateB))

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onSearchQueryChange("fit")
        viewModel.searchWithGemini()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.showGeminiSheet)
        assertEquals(2, viewModel.uiState.value.geminiResults.size)
        assertEquals(122.0, viewModel.uiState.value.geminiResults.first().breakdown.perServing.kcal, 0.01)

        // Save candidateA to library (isInLibrary = true)
        viewModel.saveGeminiRecipeToLibrary(candidateA)
        advanceUntilIdle()
        val libraryRecipes = recipeDao.allRecipesSnapshot().filter { it.isInLibrary }
        assertEquals(1, libraryRecipes.size)
        assertEquals("Panqueca Proteica de Banana", libraryRecipes.first().title)
        assertEquals(RecipeSource.GEMINI_SEARCH, libraryRecipes.first().source)

        // Reject invalid servings for direct log
        assertFalse(viewModel.logGeminiRecipeDirectly(candidateB, MealType.SNACKS, servings = 0.0))
        assertNotNull(viewModel.uiState.value.validationError)

        // Direct log without saving to library (isInLibrary = false)
        assertTrue(viewModel.logGeminiRecipeDirectly(candidateB, MealType.SNACKS, servings = 1.5, alsoSaveToLibrary = false))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.validationError)
        assertFalse(viewModel.uiState.value.showGeminiSheet)

        val directRecipe = recipeDao.allRecipesSnapshot().first { it.title == "Mousse Fit de Abacate" }
        assertFalse(directRecipe.isInLibrary)
        assertEquals(RecipeSource.GEMINI_SEARCH, directRecipe.source)

        // Must NOT appear in library list
        viewModel.onSearchQueryChange("")
        advanceUntilIdle()
        assertEquals(listOf("Panqueca Proteica de Banana"), viewModel.uiState.value.recipes.map { it.recipeWithIngredients.recipe.title })

        val diaryEntries = diaryRepository.getEntriesForDate("2026-12-02")
        assertEquals(1, diaryEntries.size)
        val entry = diaryEntries.single()
        assertEquals(LogEntryType.RECIPE, entry.entryType)
        assertEquals(MealType.SNACKS, entry.mealType)
        assertEquals(directRecipe.id, entry.recipeId)
        assertEquals(360.0, entry.kcalConsumed, 0.01)
    }

    @Test
    fun `saveGeminiRecipeToLibrary tracks savedCandidateIndices and prevents duplicate saves`() = runTest {
        val candidate = AiRecipeCandidate(
            title = "Bolo de Abacate Fit",
            servingsYield = 4.0,
            prepInstructions = "Asse por 30 minutos.",
            ingredients = listOf(
                AiRecipeIngredient("Abacate", 200.0, "g", 200.0, 192.0, 2.4, 12.0, 16.8, 6.0),
            ),
        )
        fakeAiService.searchResult = RemoteResult.Success(listOf(candidate))

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onSearchQueryChange("bolo")
        viewModel.searchWithGemini()
        advanceUntilIdle()

        // Rapid double-tap before coroutine settles, then another tap after settling
        viewModel.saveGeminiRecipeToLibrary(candidate, candidateIndex = 0)
        viewModel.saveGeminiRecipeToLibrary(candidate, candidateIndex = 0)
        advanceUntilIdle()
        viewModel.saveGeminiRecipeToLibrary(candidate, candidateIndex = 0)
        advanceUntilIdle()

        val savedRecipes = recipeDao.allRecipesSnapshot().filter { it.title == "Bolo de Abacate Fit" }
        assertEquals(1, savedRecipes.size)
        assertTrue(0 in viewModel.uiState.value.savedCandidateIndices)
        assertFalse(0 in viewModel.uiState.value.savingCandidateIndices)
        assertNotNull(viewModel.uiState.value.geminiSheetFeedbackMessage)
        assertNull(viewModel.uiState.value.feedbackMessage)
    }

    @Test
    fun `favorites filter excludes hidden recipes with isInLibrary false`() = runTest {
        insertSampleRecipe(
            title = "Receita Favorita da Biblioteca",
            ingredientNames = listOf("Abacate"),
            source = RecipeSource.MANUAL,
            isInLibrary = true,
            isFavorite = true,
        )
        insertSampleRecipe(
            title = "Receita Oculta Favoritada",
            ingredientNames = listOf("Ovo"),
            source = RecipeSource.GEMINI_SEARCH,
            isInLibrary = false,
            isFavorite = true,
        )

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onFilterSelected(RecipeLibraryFilter.FAVORITAS)
        advanceUntilIdle()

        assertEquals(
            listOf("Receita Favorita da Biblioteca"),
            viewModel.uiState.value.recipes.map { it.recipeWithIngredients.recipe.title },
        )
    }

    @Test
    fun `saveGeminiRecipeToLibrary then logGeminiRecipeDirectly reuses saved recipeId without duplicate RecipeEntity`() = runTest {
        val candidate = AiRecipeCandidate(
            title = "Omelete Proteica de Abacate",
            servingsYield = 2.0,
            prepInstructions = "Bata os ovos e grelhe com abacate.",
            ingredients = listOf(
                AiRecipeIngredient("Ovo de galinha", 100.0, "unid", 2.0, 146.0, 13.3, 0.6, 9.5, 0.0),
                AiRecipeIngredient("Abacate", 100.0, "g", 100.0, 160.0, 2.0, 8.0, 14.0, 6.0),
            ),
        )
        fakeAiService.searchResult = RemoteResult.Success(listOf(candidate))

        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.onSearchQueryChange("omelete")
        viewModel.searchWithGemini()
        advanceUntilIdle()

        viewModel.saveGeminiRecipeToLibrary(candidate, candidateIndex = 0)
        advanceUntilIdle()

        val savedRecipesAfterSave = recipeDao.allRecipesSnapshot()
        assertEquals(1, savedRecipesAfterSave.size)
        val savedRecipeId = savedRecipesAfterSave.single().id
        assertEquals(savedRecipeId, viewModel.uiState.value.savedCandidateRecipeIds[0])

        assertTrue(
            viewModel.logGeminiRecipeDirectly(
                candidate = candidate,
                mealType = MealType.LUNCH,
                servings = 1.5,
                alsoSaveToLibrary = false,
                candidateIndex = 0,
            ),
        )
        advanceUntilIdle()

        val allRecipesAfterLog = recipeDao.allRecipesSnapshot()
        assertEquals(1, allRecipesAfterLog.size)
        assertTrue(allRecipesAfterLog.single().isInLibrary)
        val diaryEntries = diaryRepository.getEntriesForDate("2026-12-02")
        assertEquals(1, diaryEntries.size)
        assertEquals(savedRecipeId, diaryEntries.single().recipeId)
        assertEquals(229.5, diaryEntries.single().kcalConsumed, 0.01)

        // Starting a new Gemini search resets savedCandidateRecipeIds & savedCandidateIndices
        viewModel.searchWithGemini()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.savedCandidateRecipeIds.isEmpty())
        assertTrue(viewModel.uiState.value.savedCandidateIndices.isEmpty())
    }

    private suspend fun insertSampleRecipe(
        title: String,
        ingredientNames: List<String>,
        source: RecipeSource,
        isInLibrary: Boolean = true,
        isFavorite: Boolean = false,
        category: String = "",
        proteinType: String? = null,
    ): Long {
        val recipeId = recipeDao.insertRecipe(
            RecipeEntity(
                title = title,
                normalizedTitle = TextNormalizer.normalize(title),
                servingsYield = 2.0,
                prepInstructions = "Misture e sirva.",
                source = source,
                isInLibrary = isInLibrary,
                isFavorite = isFavorite,
                createdAt = 1000L,
                updatedAt = 2000L,
                category = category,
                proteinType = proteinType,
            ),
        )
        recipeDao.insertIngredients(
            ingredientNames.map { name ->
                RecipeIngredientEntity(
                    recipeId = recipeId,
                    foodItemId = null,
                    displayName = name,
                    amountInGrams = 100.0,
                    displayUnit = "g",
                    displayQuantity = 100.0,
                    kcalTotal = 150.0,
                    proteinTotalG = 10.0,
                    carbsTotalG = 15.0,
                    fatTotalG = 5.0,
                    fiberTotalG = 2.0,
                    resolutionStatus = IngredientResolutionStatus.MATCHED_TACO,
                )
            },
        )
        return recipeId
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
        var searchCalls = 0
        var searchResult: RemoteResult<List<AiRecipeCandidate>> = RemoteResult.Success(emptyList())

        override suspend fun testConnection(apiKey: String): RemoteResult<Unit> = RemoteResult.Success(Unit)

        override suspend fun searchRecipes(query: String): RemoteResult<List<AiRecipeCandidate>> {
            searchCalls++
            return searchResult
        }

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

        fun allRecipesSnapshot(): List<RecipeEntity> = recipes.value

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
