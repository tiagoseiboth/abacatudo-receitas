package com.abacatudo.receitas.ui.screens.cardapios

import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.MealLogDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.MealPlanRepository
import com.abacatudo.receitas.domain.model.BuiltinMealPlan
import com.abacatudo.receitas.domain.model.BuiltinMealPlanEntry
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealPlanApplyMode
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.ProteinType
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
class CardapiosViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var recipeDao: InMemoryRecipeDao
    private lateinit var foodDao: InMemoryFoodItemDao
    private lateinit var mealLogDao: InMemoryMealLogDao
    private lateinit var diaryRepository: DiaryRepository
    private lateinit var samplePlans: List<BuiltinMealPlan>

    private val fixedToday = LocalDate.of(2026, 12, 7)

    @Before
    fun setup() {
        recipeDao = InMemoryRecipeDao()
        foodDao = InMemoryFoodItemDao()
        mealLogDao = InMemoryMealLogDao()
        diaryRepository = DiaryRepository(mealLogDao, recipeDao, foodDao)

        samplePlans = listOf(
            BuiltinMealPlan(
                id = "plan_aves",
                title = "Dia com Frango",
                description = "Foco em aves.",
                primaryProteinType = ProteinType.AVES.name,
                targetKcalLabel = "~1600 kcal",
                entries = listOf(
                    BuiltinMealPlanEntry(MealType.BREAKFAST, LogEntryType.FOOD, "Ovo cozido", amountInGrams = 100.0),
                    BuiltinMealPlanEntry(MealType.LUNCH, LogEntryType.RECIPE, "Frango Grelhado", servings = 1.0),
                ),
            ),
            BuiltinMealPlan(
                id = "plan_peixe",
                title = "Dia com Peixe",
                description = "Foco em peixe.",
                primaryProteinType = ProteinType.PEIXE.name,
                targetKcalLabel = "~1700 kcal",
                entries = listOf(
                    BuiltinMealPlanEntry(MealType.DINNER, LogEntryType.FOOD, "Filé de tilápia", amountInGrams = 150.0),
                ),
            ),
        )
    }

    private suspend fun seedCatalogItems() {
        foodDao.insert(
            FoodItemEntity(
                name = "Ovo cozido",
                normalizedName = TextNormalizer.normalize("Ovo cozido"),
                kcalPer100g = 146.0,
                proteinPer100g = 13.3,
                carbsPer100g = 0.6,
                fatPer100g = 9.5,
                fiberPer100g = 0.0,
                householdMeasuresJson = "[]",
                isCustom = false,
                createdAt = 1000L,
            ),
        )
        foodDao.insert(
            FoodItemEntity(
                name = "Filé de tilápia",
                normalizedName = TextNormalizer.normalize("Filé de tilápia"),
                kcalPer100g = 128.0,
                proteinPer100g = 26.0,
                carbsPer100g = 0.0,
                fatPer100g = 2.7,
                fiberPer100g = 0.0,
                householdMeasuresJson = "[]",
                isCustom = false,
                createdAt = 1000L,
            ),
        )
        val rid = recipeDao.insertRecipe(
            RecipeEntity(
                title = "Frango Grelhado",
                normalizedTitle = TextNormalizer.normalize("Frango Grelhado"),
                servingsYield = 1.0,
                prepInstructions = "Grelhe.",
                source = RecipeSource.BUILTIN,
                isInLibrary = true,
                isFavorite = false,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(
                    recipeId = rid,
                    foodItemId = null,
                    displayName = "Peito de frango",
                    amountInGrams = 150.0,
                    displayUnit = "g",
                    displayQuantity = 150.0,
                    kcalTotal = 250.0,
                    proteinTotalG = 45.0,
                    carbsTotalG = 0.0,
                    fatTotalG = 5.0,
                    fiberTotalG = 0.0,
                    resolutionStatus = IngredientResolutionStatus.MATCHED_TACO,
                ),
            ),
        )
    }

    private fun createViewModel(initialDate: String? = null): CardapiosViewModel = CardapiosViewModel(
        mealPlanRepository = MealPlanRepository(
            loadPlans = { samplePlans },
            recipeDao = recipeDao,
            foodItemDao = foodDao,
            diaryRepository = diaryRepository,
        ),
        diaryRepository = diaryRepository,
        initialDate = initialDate,
        todayProvider = { fixedToday },
    )

    @Test
    fun `loads plans with nutrition previews and filters by protein type`() = runTest {
        seedCatalogItems()
        val viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(2, state.allPreviews.size)
        val avesPreview = state.allPreviews.first { it.plan.id == "plan_aves" }
        assertEquals(396.0, avesPreview.totalNutrition.kcal, 0.01)

        viewModel.onProteinFilterSelected(ProteinType.PEIXE)
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.filteredPreviews.size)
        assertEquals("plan_peixe", viewModel.uiState.value.filteredPreviews.single().plan.id)
    }

    @Test
    fun `applies directly on empty day and prompts append vs replace on populated day`() = runTest {
        seedCatalogItems()
        val viewModel = createViewModel()
        advanceUntilIdle()

        // Empty day -> applies immediately
        viewModel.requestApplyPlan(samplePlans.first { it.id == "plan_aves" })
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingApplyPlan)
        assertNotNull(viewModel.uiState.value.feedbackMessage)
        assertEquals(2, diaryRepository.getEntriesForDate("2026-12-07").size)

        // Populated day -> prompts user choice
        viewModel.clearMessages()
        viewModel.requestApplyPlan(samplePlans.first { it.id == "plan_peixe" })
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.pendingApplyPlan)
        assertEquals(2, viewModel.uiState.value.existingEntriesCountOnTargetDate)

        // Choose APPEND -> 2 + 1 = 3 entries
        viewModel.confirmApplyPlan(MealPlanApplyMode.APPEND)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.pendingApplyPlan)
        assertEquals(3, diaryRepository.getEntriesForDate("2026-12-07").size)

        // Request again and choose REPLACE -> only 1 entry
        viewModel.requestApplyPlan(samplePlans.first { it.id == "plan_peixe" })
        advanceUntilIdle()
        viewModel.confirmApplyPlan(MealPlanApplyMode.REPLACE)
        advanceUntilIdle()
        val finalEntries = diaryRepository.getEntriesForDate("2026-12-07")
        assertEquals(1, finalEntries.size)
        assertEquals("Filé de tilápia", finalEntries.single().titleSnapshot)
        assertTrue(viewModel.uiState.value.feedbackMessage!!.contains("Dia com Peixe"))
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

    private class InMemoryRecipeDao : RecipeDao {
        private var nextRecipeId = 1L
        private var nextIngredientId = 1L
        private val recipes = MutableStateFlow<List<RecipeEntity>>(emptyList())
        private val ingredients = MutableStateFlow<List<RecipeIngredientEntity>>(emptyList())
        override fun observeLibraryRecipes(): Flow<List<RecipeWithIngredients>> =
            observeAllWithIngredients().map { list -> list.filter { it.recipe.isInLibrary } }
        override fun observeFavoriteRecipes(): Flow<List<RecipeWithIngredients>> =
            observeAllWithIngredients().map { list -> list.filter { it.recipe.isFavorite } }
        override fun observeAllWithIngredients(): Flow<List<RecipeWithIngredients>> =
            combine(recipes, ingredients) { rList, iList ->
                rList.map { r -> RecipeWithIngredients(r, iList.filter { it.recipeId == r.id }) }
            }
        override fun observeByIdWithIngredients(id: Long): Flow<RecipeWithIngredients?> =
            observeAllWithIngredients().map { it.firstOrNull() }
        override suspend fun getByIdWithIngredients(id: Long): RecipeWithIngredients? {
            val r = recipes.value.firstOrNull { it.id == id } ?: return null
            return RecipeWithIngredients(r, ingredients.value.filter { it.recipeId == id })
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
        override suspend fun updateRecipe(recipe: RecipeEntity) {}
        override suspend fun deleteRecipeById(id: Long) {}
        override suspend fun insertIngredients(items: List<RecipeIngredientEntity>) {
            val assigned = items.map { it.copy(id = if (it.id == 0L) nextIngredientId++ else it.id) }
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
        override suspend fun deleteById(id: Long) {
            entries.value = entries.value.filterNot { it.id == id }
        }
        override suspend fun deleteByDate(date: String) {
            entries.value = entries.value.filterNot { it.date == date }
        }
    }
}
