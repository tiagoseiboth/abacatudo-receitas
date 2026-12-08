package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.MealLogDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.RecipeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class DiaryRepositorySnapshotTest {

    private lateinit var foodDao: InMemoryFoodItemDao
    private lateinit var recipeDao: InMemoryRecipeDao
    private lateinit var mealLogDao: InMemoryMealLogDao
    private lateinit var diaryRepository: DiaryRepository

    @Before
    fun setup() {
        foodDao = InMemoryFoodItemDao()
        recipeDao = InMemoryRecipeDao()
        mealLogDao = InMemoryMealLogDao()
        diaryRepository = DiaryRepository(
            mealLogDao = mealLogDao,
            recipeDao = recipeDao,
            foodItemDao = foodDao,
        )
    }

    @Test
    fun `logged recipe entry preserves title and macros after recipe is edited and deleted`() = runTest {
        val recipeId = recipeDao.insertRecipe(
            RecipeEntity(
                title = "Panqueca de Banana Fit",
                normalizedTitle = "panqueca de banana fit",
                servingsYield = 2.0,
                prepInstructions = "Misture e doure na frigideira.",
                source = RecipeSource.MANUAL,
                sourceUrl = null,
                isInLibrary = true,
                isFavorite = false,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(
                    recipeId = recipeId,
                    foodItemId = null,
                    displayName = "Aveia em flocos",
                    amountInGrams = 60.0,
                    displayUnit = "g",
                    displayQuantity = 60.0,
                    kcalTotal = 240.0,
                    proteinTotalG = 16.0,
                    carbsTotalG = 30.0,
                    fatTotalG = 6.0,
                    fiberTotalG = 4.0,
                    resolutionStatus = IngredientResolutionStatus.MATCHED_TACO,
                ),
                RecipeIngredientEntity(
                    recipeId = recipeId,
                    foodItemId = null,
                    displayName = "Banana prata",
                    amountInGrams = 100.0,
                    displayUnit = "g",
                    displayQuantity = 100.0,
                    kcalTotal = 160.0,
                    proteinTotalG = 8.0,
                    carbsTotalG = 20.0,
                    fatTotalG = 4.0,
                    fiberTotalG = 2.0,
                    resolutionStatus = IngredientResolutionStatus.MATCHED_TACO,
                ),
            ),
        )

        val logged = diaryRepository.logRecipe(
            date = "2026-12-01",
            mealType = MealType.BREAKFAST,
            recipeId = recipeId,
            servingsConsumed = 1.5,
            loggedAt = 2000L,
        )

        assertEquals(LogEntryType.RECIPE, logged.entryType)
        assertEquals("Panqueca de Banana Fit", logged.titleSnapshot)
        assertEquals(300.0, logged.kcalConsumed, 0.01)
        assertEquals(18.0, logged.proteinConsumedG, 0.01)
        assertEquals(37.5, logged.carbsConsumedG, 0.01)
        assertEquals(7.5, logged.fatConsumedG, 0.01)
        assertEquals(4.5, logged.fiberConsumedG, 0.01)

        // Edit original recipe
        recipeDao.updateRecipe(
            recipeDao.getById(recipeId)!!.copy(
                title = "Receita Alterada",
                normalizedTitle = "receita alterada",
                servingsYield = 1.0,
                updatedAt = 3000L,
            ),
        )
        recipeDao.deleteIngredientsForRecipe(recipeId)
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(
                    recipeId = recipeId,
                    foodItemId = null,
                    displayName = "Ingrediente Calórico",
                    amountInGrams = 200.0,
                    displayUnit = "g",
                    displayQuantity = 200.0,
                    kcalTotal = 900.0,
                    proteinTotalG = 50.0,
                    carbsTotalG = 90.0,
                    fatTotalG = 30.0,
                    fiberTotalG = 10.0,
                    resolutionStatus = IngredientResolutionStatus.CUSTOM_FOOD,
                ),
            ),
        )
        // Delete original recipe
        recipeDao.deleteRecipeById(recipeId)

        val entriesAfterMutation = diaryRepository.getEntriesForDate("2026-12-01")
        assertEquals(1, entriesAfterMutation.size)
        val preserved = entriesAfterMutation.first()
        assertEquals("Panqueca de Banana Fit", preserved.titleSnapshot)
        assertEquals(300.0, preserved.kcalConsumed, 0.01)
        assertEquals(18.0, preserved.proteinConsumedG, 0.01)
        assertEquals(37.5, preserved.carbsConsumedG, 0.01)
        assertEquals(7.5, preserved.fatConsumedG, 0.01)
        assertEquals(4.5, preserved.fiberConsumedG, 0.01)
    }

    @Test
    fun `logged food entry preserves title and macros after food is edited and deleted`() = runTest {
        val foodId = foodDao.insert(
            FoodItemEntity(
                name = "Peito de frango grelhado",
                normalizedName = "peito de frango grelhado",
                kcalPer100g = 159.0,
                proteinPer100g = 32.0,
                carbsPer100g = 0.0,
                fatPer100g = 2.5,
                fiberPer100g = 0.0,
                householdMeasuresJson = "[]",
                isCustom = false,
                createdAt = 1000L,
            ),
        )

        val logged = diaryRepository.logFood(
            date = "2026-12-01",
            mealType = MealType.LUNCH,
            foodItemId = foodId,
            amountInGrams = 150.0,
            displayUnit = "g",
            displayQuantity = 150.0,
            loggedAt = 2500L,
        )

        assertEquals(LogEntryType.FOOD, logged.entryType)
        assertEquals("Peito de frango grelhado", logged.titleSnapshot)
        assertEquals(238.5, logged.kcalConsumed, 0.01)
        assertEquals(48.0, logged.proteinConsumedG, 0.01)
        assertEquals(0.0, logged.carbsConsumedG, 0.01)
        assertEquals(3.75, logged.fatConsumedG, 0.01)

        // Edit and delete original food
        foodDao.update(
            foodDao.getById(foodId)!!.copy(
                name = "Alimento Editado",
                kcalPer100g = 500.0,
                proteinPer100g = 10.0,
            ),
        )
        foodDao.deleteById(foodId)

        val entriesAfterMutation = diaryRepository.getEntriesForDate("2026-12-01")
        assertEquals(1, entriesAfterMutation.size)
        val preserved = entriesAfterMutation.first()
        assertEquals("Peito de frango grelhado", preserved.titleSnapshot)
        assertEquals(238.5, preserved.kcalConsumed, 0.01)
        assertEquals(48.0, preserved.proteinConsumedG, 0.01)
        assertEquals(0.0, preserved.carbsConsumedG, 0.01)
        assertEquals(3.75, preserved.fatConsumedG, 0.01)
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
            val assigned = if (food.id == 0L) nextId++ else food.id
            items.value = items.value + food.copy(id = assigned)
            return assigned
        }

        override suspend fun insertAll(foods: List<FoodItemEntity>): List<Long> =
            foods.map { insert(it) }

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
            recipes.map { list ->
                list.map { recipe ->
                    RecipeWithIngredients(
                        recipe = recipe,
                        ingredients = ingredients.value.filter { it.recipeId == recipe.id },
                    )
                }
            }

        override fun observeByIdWithIngredients(id: Long): Flow<RecipeWithIngredients?> =
            observeAllWithIngredients().map { list -> list.firstOrNull { it.recipe.id == id } }

        override suspend fun getByIdWithIngredients(id: Long): RecipeWithIngredients? {
            val recipe = recipes.value.firstOrNull { it.id == id } ?: return null
            return RecipeWithIngredients(
                recipe = recipe,
                ingredients = ingredients.value.filter { it.recipeId == id },
            )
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
            val assigned = if (recipe.id == 0L) nextRecipeId++ else recipe.id
            recipes.value = recipes.value + recipe.copy(id = assigned)
            return assigned
        }

        override suspend fun updateRecipe(recipe: RecipeEntity) {
            recipes.value = recipes.value.map { if (it.id == recipe.id) recipe else it }
        }

        override suspend fun deleteRecipeById(id: Long) {
            recipes.value = recipes.value.filterNot { it.id == id }
            ingredients.value = ingredients.value.filterNot { it.recipeId == id }
        }

        override suspend fun insertIngredients(items: List<RecipeIngredientEntity>) {
            val inserted = items.map { item ->
                val assigned = if (item.id == 0L) nextIngredientId++ else item.id
                item.copy(id = assigned)
            }
            ingredients.value = ingredients.value + inserted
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
                if (it.id == id) it.copy(cachedTipsJson = tipsJson, cachedTipsUpdatedAt = updatedAt) else it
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
            val assigned = if (entry.id == 0L) nextId++ else entry.id
            entries.value = entries.value + entry.copy(id = assigned)
            return assigned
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
