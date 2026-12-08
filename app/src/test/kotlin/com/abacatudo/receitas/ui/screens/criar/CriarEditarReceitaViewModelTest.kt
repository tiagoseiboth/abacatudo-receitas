package com.abacatudo.receitas.ui.screens.criar

import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class CriarEditarReceitaViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var recipeDao: InMemoryRecipeDao
    private lateinit var foodDao: InMemoryFoodItemDao
    private lateinit var recipeRepository: RecipeRepository
    private lateinit var foodRepository: FoodRepository
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Before
    fun setup() {
        recipeDao = InMemoryRecipeDao()
        foodDao = InMemoryFoodItemDao()
        recipeRepository = RecipeRepository(recipeDao)
        foodRepository = FoodRepository(foodDao, json)
    }

    private fun createViewModel(recipeId: Long? = null): CriarEditarReceitaViewModel =
        CriarEditarReceitaViewModel(
            recipeId = recipeId,
            recipeRepository = recipeRepository,
            foodRepository = foodRepository,
            clockProvider = { 9000L },
        )

    @Test
    fun `updates nutrition breakdown in real time when adding editing removing ingredients and changing servingsYield`() = runTest {
        val aveiaId = insertFood(
            name = "Aveia em flocos",
            kcalPer100g = 400.0,
            proteinPer100g = 14.0,
            carbsPer100g = 66.0,
            fatPer100g = 8.0,
            measures = listOf(HouseholdMeasure("colher de sopa", 15.0)),
        )
        val bananaId = insertFood(
            name = "Banana prata",
            kcalPer100g = 100.0,
            proteinPer100g = 1.0,
            carbsPer100g = 25.0,
            fatPer100g = 0.0,
            measures = listOf(HouseholdMeasure("unidade", 80.0)),
        )

        val viewModel = createViewModel()
        advanceUntilIdle()

        val aveia = foodDao.getById(aveiaId)!!
        val banana = foodDao.getById(bananaId)!!
        val colher = HouseholdMeasure("colher de sopa", 15.0)

        assertTrue(viewModel.addFoodIngredient(aveia, quantity = 2.0, selectedMeasure = colher)) // 30g = 120 kcal
        assertTrue(viewModel.addFoodIngredient(banana, quantity = 100.0, selectedMeasure = null)) // 100g = 100 kcal

        var state = viewModel.uiState.value
        assertEquals(2, state.ingredients.size)
        assertEquals(220.0, state.nutritionBreakdown.total.kcal, 0.01)
        assertEquals(220.0, state.nutritionBreakdown.perServing.kcal, 0.01)

        viewModel.onServingsYieldChange("2")
        state = viewModel.uiState.value
        assertEquals(220.0, state.nutritionBreakdown.total.kcal, 0.01)
        assertEquals(110.0, state.nutritionBreakdown.perServing.kcal, 0.01)

        val bananaKey = state.ingredients.last().localKey
        assertTrue(viewModel.updateIngredientAmount(bananaKey, newQuantity = 2.0, selectedMeasure = HouseholdMeasure("unidade", 80.0))) // 160g = 160 kcal
        state = viewModel.uiState.value
        assertEquals(280.0, state.nutritionBreakdown.total.kcal, 0.01)
        assertEquals(140.0, state.nutritionBreakdown.perServing.kcal, 0.01)

        viewModel.removeIngredient(bananaKey)
        state = viewModel.uiState.value
        assertEquals(120.0, state.nutritionBreakdown.total.kcal, 0.01)
        assertEquals(60.0, state.nutritionBreakdown.perServing.kcal, 0.01)
    }

    @Test
    fun `validates title servings and at least one positive ingredient before saving`() = runTest {
        val foodId = insertFood("Ovo de galinha", 146.0, 13.3, 0.6, 9.5)
        val food = foodDao.getById(foodId)!!

        val viewModel = createViewModel()
        advanceUntilIdle()

        // Blank title
        assertFalse(viewModel.saveRecipe())
        assertNotNull(viewModel.uiState.value.validationError)

        viewModel.onTitleChange("Omelete Simples")
        // Missing ingredients
        assertFalse(viewModel.saveRecipe())
        assertNotNull(viewModel.uiState.value.validationError)

        // Invalid ingredient quantity
        assertFalse(viewModel.addFoodIngredient(food, 0.0))
        assertNotNull(viewModel.uiState.value.validationError)

        assertTrue(viewModel.addFoodIngredient(food, 100.0))
        viewModel.onServingsYieldChange("0")
        assertFalse(viewModel.saveRecipe())
        assertNotNull(viewModel.uiState.value.validationError)

        viewModel.onServingsYieldChange("2")
        viewModel.onPrepInstructionsChange("Bata e grelhe.")
        assertTrue(viewModel.saveRecipe())
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNull(state.validationError)
        assertNotNull(state.savedRecipeId)
        val saved = recipeRepository.getRecipe(state.savedRecipeId!!)!!
        assertEquals("Omelete Simples", saved.recipe.title)
        assertEquals(2.0, saved.recipe.servingsYield, 0.01)
        assertEquals(RecipeSource.MANUAL, saved.recipe.source)
        assertTrue(saved.recipe.isInLibrary)
        assertEquals(1, saved.ingredients.size)
    }

    @Test
    fun `createCustomFood persists food and makes it available for ingredient autocomplete`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.createCustomFood(
            name = "Pasta de Amendoim",
            kcalPer100g = 588.0,
            proteinPer100g = 25.0,
            carbsPer100g = 20.0,
            fatPer100g = 50.0,
            fiberPer100g = 8.0,
            unitName = "colher de sopa",
            unitGrams = 15.0,
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.newlyCreatedFood)
        assertEquals("Pasta de Amendoim", state.newlyCreatedFood?.food?.name)
        assertEquals(1, state.filteredFoods.size)
        assertEquals(1, state.newlyCreatedFood?.householdMeasures?.size)
    }

    @Test
    fun `editing BUILTIN recipe saves an editable copy to preserve catalog while editing MANUAL updates in place`() = runTest {
        val builtinId = insertSampleRecipe("Receita Catálogo", RecipeSource.BUILTIN)
        val manualId = insertSampleRecipe("Minha Receita", RecipeSource.MANUAL)

        val builtinVm = createViewModel(recipeId = builtinId)
        advanceUntilIdle()
        assertTrue(builtinVm.uiState.value.isEditMode)
        assertTrue(builtinVm.uiState.value.isCloningBuiltin)

        builtinVm.onTitleChange("Receita Catálogo Adaptada")
        assertTrue(builtinVm.saveRecipe())
        advanceUntilIdle()

        val clonedId = builtinVm.uiState.value.savedRecipeId!!
        assertNotEquals(builtinId, clonedId)
        assertEquals("Receita Catálogo", recipeRepository.getRecipe(builtinId)!!.recipe.title)
        assertEquals("Receita Catálogo Adaptada", recipeRepository.getRecipe(clonedId)!!.recipe.title)
        assertEquals(RecipeSource.MANUAL, recipeRepository.getRecipe(clonedId)!!.recipe.source)

        val manualVm = createViewModel(recipeId = manualId)
        advanceUntilIdle()
        assertTrue(manualVm.uiState.value.isEditMode)
        assertFalse(manualVm.uiState.value.isCloningBuiltin)

        manualVm.onTitleChange("Minha Receita Editada")
        assertTrue(manualVm.saveRecipe())
        advanceUntilIdle()

        assertEquals(manualId, manualVm.uiState.value.savedRecipeId)
        assertEquals("Minha Receita Editada", recipeRepository.getRecipe(manualId)!!.recipe.title)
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

    private suspend fun insertSampleRecipe(title: String, source: RecipeSource): Long {
        val id = recipeDao.insertRecipe(
            RecipeEntity(
                title = title,
                normalizedTitle = TextNormalizer.normalize(title),
                servingsYield = 2.0,
                prepInstructions = "Preparo",
                source = source,
                isInLibrary = true,
                isFavorite = true,
                createdAt = 1000L,
                updatedAt = 2000L,
            ),
        )
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(
                    recipeId = id,
                    foodItemId = null,
                    displayName = "Ingrediente base",
                    amountInGrams = 100.0,
                    displayUnit = "g",
                    displayQuantity = 100.0,
                    kcalTotal = 200.0,
                    proteinTotalG = 10.0,
                    carbsTotalG = 20.0,
                    fatTotalG = 8.0,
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
