package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeNutritionBreakdown
import com.abacatudo.receitas.domain.parser.TextNormalizer
import kotlinx.coroutines.flow.Flow

/** Repositório de receitas e ingredientes com cálculo nutricional integrado. */
class RecipeRepository(
    private val recipeDao: RecipeDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
) {
    fun observeLibraryRecipes(): Flow<List<RecipeWithIngredients>> = recipeDao.observeLibraryRecipes()

    fun observeFavoriteRecipes(): Flow<List<RecipeWithIngredients>> = recipeDao.observeFavoriteRecipes()

    fun observeAllRecipes(): Flow<List<RecipeWithIngredients>> = recipeDao.observeAllWithIngredients()

    fun observeRecipe(id: Long): Flow<RecipeWithIngredients?> = recipeDao.observeByIdWithIngredients(id)

    suspend fun getRecipe(id: Long): RecipeWithIngredients? = recipeDao.getByIdWithIngredients(id)

    fun calculateNutrition(recipe: RecipeWithIngredients): RecipeNutritionBreakdown =
        RecipeNutritionCalculator.calculateRecipe(
            ingredients = recipe.ingredients.map { ingredient ->
                NutritionSummary(
                    kcal = ingredient.kcalTotal,
                    proteinG = ingredient.proteinTotalG,
                    carbsG = ingredient.carbsTotalG,
                    fatG = ingredient.fatTotalG,
                    fiberG = ingredient.fiberTotalG,
                )
            },
            servingsYield = recipe.recipe.servingsYield,
        )

    suspend fun saveRecipe(
        recipe: RecipeEntity,
        ingredients: List<RecipeIngredientEntity>,
    ): Long {
        var savedId = 0L
        val cleanTitle = recipe.title.trim()
        val normalizedRecipe = recipe.copy(
            title = cleanTitle,
            normalizedTitle = TextNormalizer.normalize(cleanTitle),
            servingsYield = recipe.servingsYield.coerceAtLeast(1.0),
        )
        runInTransaction {
            savedId = recipeDao.insertRecipe(normalizedRecipe)
            if (ingredients.isNotEmpty()) {
                recipeDao.insertIngredients(ingredients.map { it.copy(id = 0, recipeId = savedId) })
            }
        }
        return savedId
    }

    suspend fun updateRecipe(
        recipe: RecipeEntity,
        ingredients: List<RecipeIngredientEntity>,
    ) {
        val cleanTitle = recipe.title.trim()
        val normalizedRecipe = recipe.copy(
            title = cleanTitle,
            normalizedTitle = TextNormalizer.normalize(cleanTitle),
            servingsYield = recipe.servingsYield.coerceAtLeast(1.0),
        )
        runInTransaction {
            recipeDao.updateRecipe(normalizedRecipe)
            recipeDao.deleteIngredientsForRecipe(normalizedRecipe.id)
            if (ingredients.isNotEmpty()) {
                recipeDao.insertIngredients(
                    ingredients.map { it.copy(id = 0, recipeId = normalizedRecipe.id) },
                )
            }
        }
    }

    suspend fun deleteRecipe(id: Long) {
        recipeDao.deleteRecipeById(id)
    }

    suspend fun setFavorite(
        id: Long,
        isFavorite: Boolean,
        updatedAt: Long = System.currentTimeMillis(),
    ) {
        recipeDao.updateFavorite(id = id, isFavorite = isFavorite, updatedAt = updatedAt)
    }

    suspend fun setInLibrary(
        id: Long,
        isInLibrary: Boolean,
        updatedAt: Long = System.currentTimeMillis(),
    ) {
        recipeDao.updateInLibrary(id = id, isInLibrary = isInLibrary, updatedAt = updatedAt)
    }

    suspend fun updateCachedTips(
        id: Long,
        tipsJson: String,
        updatedAt: Long = System.currentTimeMillis(),
    ) {
        recipeDao.updateCachedTips(id = id, tipsJson = tipsJson, updatedAt = updatedAt)
    }
}
