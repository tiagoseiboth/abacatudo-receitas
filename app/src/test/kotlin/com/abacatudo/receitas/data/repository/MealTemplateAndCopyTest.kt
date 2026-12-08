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
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.testutil.InMemoryMealTemplateDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class MealTemplateAndCopyTest {

    @Test
    fun `copyMeal saveTemplate and applyTemplate preserve snapshots independently from original recipe`() = runTest {
        val foodDao = LocalFoodDao()
        val recipeDao = LocalRecipeDao()
        val mealLogDao = LocalMealLogDao()
        val templateDao = InMemoryMealTemplateDao()

        val diaryRepo = DiaryRepository(mealLogDao, recipeDao, foodDao)
        val templateRepo = MealTemplateRepository(templateDao)

        val foodId = foodDao.insert(
            FoodItemEntity(
                name = "Banana prata crua",
                normalizedName = "banana prata crua",
                kcalPer100g = 98.0,
                proteinPer100g = 1.3,
                carbsPer100g = 26.0,
                fatPer100g = 0.1,
                fiberPer100g = 2.0,
                householdMeasuresJson = "[]",
                isCustom = false,
                createdAt = 1L,
            ),
        )
        val recipeId = recipeDao.insertRecipe(
            RecipeEntity(
                title = "Omelete Simples",
                normalizedTitle = "omelete simples",
                servingsYield = 1.0,
                prepInstructions = "Mexer",
                source = RecipeSource.MANUAL,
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
                    foodItemId = foodId,
                    displayName = "Ovo",
                    amountInGrams = 100.0,
                    displayUnit = "unidade",
                    displayQuantity = 2.0,
                    kcalTotal = 150.0,
                    proteinTotalG = 12.0,
                    carbsTotalG = 1.0,
                    fatTotalG = 10.0,
                    fiberTotalG = 0.0,
                    resolutionStatus = IngredientResolutionStatus.MATCHED_TACO,
                ),
            ),
        )

        diaryRepo.logRecipe("2026-12-06", MealType.BREAKFAST, recipeId, 1.0, loggedAt = 100L)
        diaryRepo.logFood("2026-12-06", MealType.BREAKFAST, foodId, 100.0, "g", 100.0, loggedAt = 200L)

        // Copiar de ontem
        val copiedCount = diaryRepo.copyMeal("2026-12-06", MealType.BREAKFAST, "2026-12-07", MealType.BREAKFAST, loggedAt = 500L)
        assertEquals(2, copiedCount)
        assertEquals(2, diaryRepo.getEntriesForDate("2026-12-07").size)

        // Salvar padrão e excluir receita original
        val templateId = templateRepo.saveFromEntries(
            name = "Meu Café Padrão",
            defaultMealType = MealType.BREAKFAST,
            entries = diaryRepo.getEntriesForDate("2026-12-06"),
            createdAt = 600L,
        )
        recipeDao.deleteRecipeById(recipeId)

        val template = templateRepo.getTemplate(templateId)!!
        val applied = diaryRepo.applyTemplate(template, targetDate = "2026-12-08", targetMealType = MealType.BREAKFAST, loggedAt = 700L)
        assertEquals(2, applied)
        val entriesDay8 = diaryRepo.getEntriesForDate("2026-12-08")
        assertEquals(248.0, entriesDay8.sumOf { it.kcalConsumed }, 0.01)

        // Recentes deduplicam por título/tipo
        val recents = diaryRepo.getRecentEntriesForMeal(MealType.BREAKFAST)
        assertEquals(2, recents.size)

        templateRepo.deleteTemplate(templateId)
        assertEquals(0, templateRepo.observeTemplates().first().size)
    }

    private class LocalFoodDao : FoodItemDao {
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

    private class LocalRecipeDao : RecipeDao {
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
        override suspend fun deleteRecipeById(id: Long) { recipes.value = recipes.value.filterNot { it.id == id } }
        override suspend fun insertIngredients(items: List<RecipeIngredientEntity>) { ingredients.value = ingredients.value + items }
        override suspend fun deleteIngredientsForRecipe(recipeId: Long) {}
        override suspend fun updateFavorite(id: Long, isFavorite: Boolean, updatedAt: Long) {}
        override suspend fun updateInLibrary(id: Long, isInLibrary: Boolean, updatedAt: Long) {}
        override suspend fun updateCachedTips(id: Long, tipsJson: String, updatedAt: Long) {}
    }

    private class LocalMealLogDao : MealLogDao {
        private var nextId = 1L
        private val entries = MutableStateFlow<List<MealLogEntryEntity>>(emptyList())
        override fun observeByDate(date: String): Flow<List<MealLogEntryEntity>> = entries.map { l -> l.filter { it.date == date } }
        override fun observeByDateRange(startDate: String, endDate: String): Flow<List<MealLogEntryEntity>> = entries
        override suspend fun getByDate(date: String): List<MealLogEntryEntity> = entries.value.filter { it.date == date }
        override suspend fun getRecentForMealType(mealType: MealType, limit: Int): List<MealLogEntryEntity> =
            entries.value.filter { it.mealType == mealType }
                .sortedWith(compareByDescending<MealLogEntryEntity> { it.loggedAt }.thenByDescending { it.id })
                .take(limit)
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
