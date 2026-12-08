package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.MealLogDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.domain.model.BuiltinMealPlan
import com.abacatudo.receitas.domain.model.BuiltinMealPlanEntry
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealPlanApplyMode
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.RecipeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class MealPlanRepositoryTest {

    @Test
    fun `applyMealPlan supports APPEND and REPLACE modes and buildPlanPreview totals nutrition`() = runTest {
        val foodDao = FakeFoodDao()
        val recipeDao = FakeRecipeDao()
        val mealLogDao = FakeMealLogDao()
        val diaryRepo = DiaryRepository(mealLogDao, recipeDao, foodDao)

        val appleId = foodDao.insert(
            FoodItemEntity(
                name = "Maçã fuji com casca",
                normalizedName = "maca fuji com casca",
                kcalPer100g = 56.0,
                proteinPer100g = 0.3,
                carbsPer100g = 14.8,
                fatPer100g = 0.1,
                fiberPer100g = 2.4,
                householdMeasuresJson = "[]",
                isCustom = false,
                createdAt = 1L,
            ),
        )
        val recipeId = recipeDao.insertRecipe(
            RecipeEntity(
                title = "Frango Grelhado",
                normalizedTitle = "frango grelhado",
                servingsYield = 1.0,
                prepInstructions = "Grelhar",
                source = RecipeSource.BUILTIN,
                isInLibrary = true,
                isFavorite = false,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(
                    recipeId = recipeId,
                    foodItemId = null,
                    displayName = "Peito de frango",
                    amountInGrams = 150.0,
                    displayUnit = "g",
                    displayQuantity = 150.0,
                    kcalTotal = 240.0,
                    proteinTotalG = 45.0,
                    carbsTotalG = 0.0,
                    fatTotalG = 5.0,
                    fiberTotalG = 0.0,
                    resolutionStatus = IngredientResolutionStatus.MATCHED_TACO,
                ),
            ),
        )

        val plan = BuiltinMealPlan(
            id = "p1",
            title = "Plano Teste",
            description = "Teste",
            primaryProteinType = "AVES",
            targetKcalLabel = "~300 kcal",
            entries = listOf(
                BuiltinMealPlanEntry(MealType.LUNCH, LogEntryType.RECIPE, "Frango Grelhado", servings = 1.0),
                BuiltinMealPlanEntry(MealType.SNACKS, LogEntryType.FOOD, "Maçã fuji com casca", amountInGrams = 100.0, displayUnit = "g", displayQuantity = 100.0),
            ),
        )

        val repo = MealPlanRepository(
            loadPlans = { listOf(plan) },
            recipeDao = recipeDao,
            foodItemDao = foodDao,
            diaryRepository = diaryRepo,
        )

        val preview = repo.buildPlanPreview(plan)
        assertEquals(2, preview.resolvedCount)
        assertEquals(0, preview.missingCount)
        assertEquals(296.0, preview.totalNutrition.kcal, 0.01)

        // Lançamento prévio no dia
        diaryRepo.logFood("2026-12-07", MealType.BREAKFAST, appleId, 100.0)
        assertEquals(1, diaryRepo.getEntriesForDate("2026-12-07").size)

        // APPEND soma
        repo.applyMealPlan(plan, "2026-12-07", MealPlanApplyMode.APPEND)
        assertEquals(3, diaryRepo.getEntriesForDate("2026-12-07").size)

        // REPLACE substitui
        repo.applyMealPlan(plan, "2026-12-07", MealPlanApplyMode.REPLACE)
        assertEquals(2, diaryRepo.getEntriesForDate("2026-12-07").size)
    }

    private class FakeFoodDao : FoodItemDao {
        private var nextId = 1L
        private val items = MutableStateFlow<List<FoodItemEntity>>(emptyList())
        override fun observeAll(): Flow<List<FoodItemEntity>> = items
        override fun searchByNormalizedName(query: String): Flow<List<FoodItemEntity>> = items
        override suspend fun getAll(): List<FoodItemEntity> = items.value
        override suspend fun getById(id: Long): FoodItemEntity? = items.value.firstOrNull { it.id == id }
        override suspend fun getByExactName(name: String): FoodItemEntity? = items.value.firstOrNull { it.name == name }
        override suspend fun getByNormalizedName(normalizedName: String): FoodItemEntity? = items.value.firstOrNull { it.normalizedName == normalizedName }
        override suspend fun getByBarcode(barcode: String): FoodItemEntity? = items.value.firstOrNull { it.barcode == barcode }
        override suspend fun count(): Int = items.value.size
        override suspend fun insert(food: FoodItemEntity): Long {
            val id = nextId++
            items.value = items.value + food.copy(id = id)
            return id
        }
        override suspend fun insertAll(foods: List<FoodItemEntity>): List<Long> = foods.map { insert(it) }
        override suspend fun update(food: FoodItemEntity) {}
        override suspend fun deleteById(id: Long) {}
    }

    private class FakeRecipeDao : RecipeDao {
        private var nextId = 1L
        private val recipes = MutableStateFlow<List<RecipeEntity>>(emptyList())
        private val ingredients = MutableStateFlow<List<RecipeIngredientEntity>>(emptyList())
        override fun observeLibraryRecipes(): Flow<List<RecipeWithIngredients>> = observeAllWithIngredients()
        override fun observeFavoriteRecipes(): Flow<List<RecipeWithIngredients>> = observeAllWithIngredients()
        override fun observeAllWithIngredients(): Flow<List<RecipeWithIngredients>> =
            combine(recipes, ingredients) { r, i -> r.map { rec -> RecipeWithIngredients(rec, i.filter { it.recipeId == rec.id }) } }
        override fun observeByIdWithIngredients(id: Long): Flow<RecipeWithIngredients?> =
            observeAllWithIngredients().map { l -> l.firstOrNull { it.recipe.id == id } }
        override suspend fun getByIdWithIngredients(id: Long): RecipeWithIngredients? =
            recipes.value.firstOrNull { it.id == id }?.let { r -> RecipeWithIngredients(r, ingredients.value.filter { it.recipeId == id }) }
        override suspend fun getById(id: Long): RecipeEntity? = recipes.value.firstOrNull { it.id == id }
        override suspend fun getByNormalizedTitle(normalizedTitle: String): RecipeEntity? = recipes.value.firstOrNull { it.normalizedTitle == normalizedTitle }
        override suspend fun getBuiltinRecipes(): List<RecipeEntity> = recipes.value.filter { it.source == RecipeSource.BUILTIN }
        override suspend fun getIngredientsForRecipe(recipeId: Long): List<RecipeIngredientEntity> = ingredients.value.filter { it.recipeId == recipeId }
        override suspend fun count(): Int = recipes.value.size
        override suspend fun insertRecipe(recipe: RecipeEntity): Long {
            val id = nextId++
            recipes.value = recipes.value + recipe.copy(id = id)
            return id
        }
        override suspend fun updateRecipe(recipe: RecipeEntity) {}
        override suspend fun deleteRecipeById(id: Long) {}
        override suspend fun insertIngredients(items: List<RecipeIngredientEntity>) { ingredients.value = ingredients.value + items }
        override suspend fun deleteIngredientsForRecipe(recipeId: Long) {}
        override suspend fun updateFavorite(id: Long, isFavorite: Boolean, updatedAt: Long) {}
        override suspend fun updateInLibrary(id: Long, isInLibrary: Boolean, updatedAt: Long) {}
        override suspend fun updateCachedTips(id: Long, tipsJson: String, updatedAt: Long) {}
    }

    private class FakeMealLogDao : MealLogDao {
        private var nextId = 1L
        private val entries = MutableStateFlow<List<MealLogEntryEntity>>(emptyList())
        override fun observeByDate(date: String): Flow<List<MealLogEntryEntity>> = entries.map { l -> l.filter { it.date == date } }
        override fun observeByDateRange(startDate: String, endDate: String): Flow<List<MealLogEntryEntity>> = entries
        override suspend fun getByDate(date: String): List<MealLogEntryEntity> = entries.value.filter { it.date == date }
        override suspend fun getRecentForMealType(mealType: MealType, limit: Int): List<MealLogEntryEntity> = emptyList()
        override suspend fun getById(id: Long): MealLogEntryEntity? = entries.value.firstOrNull { it.id == id }
        override suspend fun insert(entry: MealLogEntryEntity): Long {
            val id = nextId++
            entries.value = entries.value + entry.copy(id = id)
            return id
        }
        override suspend fun update(entry: MealLogEntryEntity) {}
        override suspend fun deleteById(id: Long) { entries.value = entries.value.filterNot { it.id == id } }
        override suspend fun deleteByDate(date: String) { entries.value = entries.value.filterNot { it.date == date } }
    }
}
