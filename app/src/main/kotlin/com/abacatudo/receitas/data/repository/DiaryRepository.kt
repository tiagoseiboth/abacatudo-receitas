package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.MealLogDao
import com.abacatudo.receitas.data.local.dao.MealTemplateWithItems
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import kotlinx.coroutines.flow.Flow

/** Repositório do diário alimentar que persiste snapshots nutricionais imutáveis por lançamento. */
class DiaryRepository(
    private val mealLogDao: MealLogDao,
    private val recipeDao: RecipeDao,
    private val foodItemDao: FoodItemDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
    private val onDateDataChanged: (suspend (String) -> Unit)? = null,
) {
    fun observeEntriesForDate(date: String): Flow<List<MealLogEntryEntity>> =
        mealLogDao.observeByDate(date)

    fun observeEntriesForDateRange(startDate: String, endDate: String): Flow<List<MealLogEntryEntity>> =
        mealLogDao.observeByDateRange(startDate, endDate)

    suspend fun getEntriesForDate(date: String): List<MealLogEntryEntity> =
        mealLogDao.getByDate(date)

    suspend fun logRecipe(
        date: String,
        mealType: MealType,
        recipeId: Long,
        servingsConsumed: Double,
        loggedAt: Long = System.currentTimeMillis(),
    ): MealLogEntryEntity {
        val safeServings = servingsConsumed.coerceAtLeast(0.0)
        val recipeWithIngredients = recipeDao.getByIdWithIngredients(recipeId)
            ?: throw IllegalArgumentException("Receita não encontrada para registro: $recipeId")

        val breakdown = RecipeNutritionCalculator.calculateRecipe(
            ingredients = recipeWithIngredients.ingredients.map { ingredient ->
                NutritionSummary(
                    kcal = ingredient.kcalTotal,
                    proteinG = ingredient.proteinTotalG,
                    carbsG = ingredient.carbsTotalG,
                    fatG = ingredient.fatTotalG,
                    fiberG = ingredient.fiberTotalG,
                )
            },
            servingsYield = recipeWithIngredients.recipe.servingsYield,
        )
        val scaled = RecipeNutritionCalculator.scaleByServings(
            perServing = breakdown.perServing,
            servingsConsumed = safeServings,
        )

        val entry = MealLogEntryEntity(
            date = date,
            mealType = mealType,
            entryType = LogEntryType.RECIPE,
            recipeId = recipeId,
            foodItemId = null,
            titleSnapshot = recipeWithIngredients.recipe.title,
            servingsConsumed = safeServings,
            amountInGrams = null,
            displayUnit = "porção",
            displayQuantity = safeServings,
            kcalConsumed = scaled.kcal,
            proteinConsumedG = scaled.proteinG,
            carbsConsumedG = scaled.carbsG,
            fatConsumedG = scaled.fatG,
            fiberConsumedG = scaled.fiberG,
            loggedAt = loggedAt,
        )
        val insertedId = mealLogDao.insert(entry)
        notifyDateChanged(date)
        return entry.copy(id = insertedId)
    }

    suspend fun logFood(
        date: String,
        mealType: MealType,
        foodItemId: Long,
        amountInGrams: Double,
        displayUnit: String? = null,
        displayQuantity: Double? = null,
        loggedAt: Long = System.currentTimeMillis(),
    ): MealLogEntryEntity {
        val safeGrams = amountInGrams.coerceAtLeast(0.0)
        val food = foodItemDao.getById(foodItemId)
            ?: throw IllegalArgumentException("Alimento não encontrado para registro: $foodItemId")

        val consumed = RecipeNutritionCalculator.calculateIngredient(
            foodPer100g = NutritionSummary(
                kcal = food.kcalPer100g,
                proteinG = food.proteinPer100g,
                carbsG = food.carbsPer100g,
                fatG = food.fatPer100g,
                fiberG = food.fiberPer100g,
            ),
            amountInGrams = safeGrams,
        )

        val entry = MealLogEntryEntity(
            date = date,
            mealType = mealType,
            entryType = LogEntryType.FOOD,
            recipeId = null,
            foodItemId = foodItemId,
            titleSnapshot = food.name,
            servingsConsumed = null,
            amountInGrams = safeGrams,
            displayUnit = displayUnit,
            displayQuantity = displayQuantity,
            kcalConsumed = consumed.kcal,
            proteinConsumedG = consumed.proteinG,
            carbsConsumedG = consumed.carbsG,
            fatConsumedG = consumed.fatG,
            fiberConsumedG = consumed.fiberG,
            loggedAt = loggedAt,
        )
        val insertedId = mealLogDao.insert(entry)
        notifyDateChanged(date)
        return entry.copy(id = insertedId)
    }

    suspend fun logDirectSnapshot(
        date: String,
        mealType: MealType,
        title: String,
        nutrition: NutritionSummary,
        amountInGrams: Double? = null,
        displayUnit: String? = null,
        displayQuantity: Double? = null,
        foodItemId: Long? = null,
        recipeId: Long? = null,
        servingsConsumed: Double? = null,
        entryType: LogEntryType = if (recipeId != null) LogEntryType.RECIPE else LogEntryType.FOOD,
        loggedAt: Long = System.currentTimeMillis(),
    ): MealLogEntryEntity {
        val entry = MealLogEntryEntity(
            date = date,
            mealType = mealType,
            entryType = entryType,
            recipeId = recipeId,
            foodItemId = foodItemId,
            titleSnapshot = title.trim(),
            servingsConsumed = servingsConsumed,
            amountInGrams = amountInGrams,
            displayUnit = displayUnit,
            displayQuantity = displayQuantity,
            kcalConsumed = nutrition.kcal.coerceAtLeast(0.0),
            proteinConsumedG = nutrition.proteinG.coerceAtLeast(0.0),
            carbsConsumedG = nutrition.carbsG.coerceAtLeast(0.0),
            fatConsumedG = nutrition.fatG.coerceAtLeast(0.0),
            fiberConsumedG = nutrition.fiberG.coerceAtLeast(0.0),
            loggedAt = loggedAt,
        )
        val insertedId = mealLogDao.insert(entry)
        notifyDateChanged(date)
        return entry.copy(id = insertedId)
    }

    suspend fun copyMeal(
        sourceDate: String,
        sourceMealType: MealType,
        targetDate: String,
        targetMealType: MealType,
        loggedAt: Long = System.currentTimeMillis(),
    ): Int {
        val sourceEntries = mealLogDao.getByDate(sourceDate).filter { it.mealType == sourceMealType }
        if (sourceEntries.isEmpty()) return 0

        runInTransaction {
            sourceEntries.forEachIndexed { index, entry ->
                mealLogDao.insert(
                    entry.copy(
                        id = 0,
                        date = targetDate,
                        mealType = targetMealType,
                        loggedAt = loggedAt + index,
                    ),
                )
            }
        }
        notifyDateChanged(targetDate)
        return sourceEntries.size
    }

    suspend fun applyTemplate(
        template: MealTemplateWithItems,
        targetDate: String,
        targetMealType: MealType,
        loggedAt: Long = System.currentTimeMillis(),
    ): Int {
        if (template.items.isEmpty()) return 0
        runInTransaction {
            template.items.forEachIndexed { index, item ->
                mealLogDao.insert(
                    MealLogEntryEntity(
                        date = targetDate,
                        mealType = targetMealType,
                        entryType = item.entryType,
                        recipeId = item.recipeId,
                        foodItemId = item.foodItemId,
                        titleSnapshot = item.titleSnapshot,
                        servingsConsumed = item.servings,
                        amountInGrams = item.amountInGrams,
                        displayUnit = item.displayUnit,
                        displayQuantity = item.displayQuantity,
                        kcalConsumed = item.kcalSnapshot,
                        proteinConsumedG = item.proteinSnapshotG,
                        carbsConsumedG = item.carbsSnapshotG,
                        fatConsumedG = item.fatSnapshotG,
                        fiberConsumedG = item.fiberSnapshotG,
                        loggedAt = loggedAt + index,
                    ),
                )
            }
        }
        notifyDateChanged(targetDate)
        return template.items.size
    }

    suspend fun getRecentEntriesForMeal(
        mealType: MealType,
        limit: Int = 10,
    ): List<MealLogEntryEntity> {
        val raw = mealLogDao.getRecentForMealType(mealType, limit = (limit * 4).coerceAtLeast(20))
        val seenKeys = HashSet<String>()
        val result = mutableListOf<MealLogEntryEntity>()
        for (entry in raw) {
            val key = "${entry.entryType.name}:${entry.recipeId ?: ""}:${entry.foodItemId ?: ""}:${entry.titleSnapshot}"
            if (seenKeys.add(key)) {
                result += entry
                if (result.size >= limit) break
            }
        }
        return result
    }

    suspend fun clearEntriesForDate(date: String) {
        mealLogDao.deleteByDate(date)
        notifyDateChanged(date)
    }

    suspend fun updateEntryPortion(
        entryId: Long,
        servingsConsumed: Double? = null,
        amountInGrams: Double? = null,
        displayUnit: String? = null,
        displayQuantity: Double? = null,
    ) {
        val existing = mealLogDao.getById(entryId) ?: return
        val ratio = when (existing.entryType) {
            LogEntryType.RECIPE -> {
                val oldServings = existing.servingsConsumed ?: 0.0
                val newServings = (servingsConsumed ?: oldServings).coerceAtLeast(0.0)
                if (oldServings > 0.0) newServings / oldServings else 0.0
            }
            LogEntryType.FOOD -> {
                val oldGrams = existing.amountInGrams ?: 0.0
                val newGrams = (amountInGrams ?: oldGrams).coerceAtLeast(0.0)
                if (oldGrams > 0.0) newGrams / oldGrams else 0.0
            }
        }

        val updated = existing.copy(
            servingsConsumed = if (existing.entryType == LogEntryType.RECIPE) {
                (servingsConsumed ?: existing.servingsConsumed ?: 0.0).coerceAtLeast(0.0)
            } else {
                existing.servingsConsumed
            },
            amountInGrams = if (existing.entryType == LogEntryType.FOOD) {
                (amountInGrams ?: existing.amountInGrams ?: 0.0).coerceAtLeast(0.0)
            } else {
                existing.amountInGrams
            },
            displayUnit = displayUnit ?: existing.displayUnit,
            displayQuantity = displayQuantity ?: existing.displayQuantity,
            kcalConsumed = existing.kcalConsumed * ratio,
            proteinConsumedG = existing.proteinConsumedG * ratio,
            carbsConsumedG = existing.carbsConsumedG * ratio,
            fatConsumedG = existing.fatConsumedG * ratio,
            fiberConsumedG = existing.fiberConsumedG * ratio,
        )
        mealLogDao.update(updated)
        notifyDateChanged(updated.date)
    }

    suspend fun deleteEntry(entryId: Long) {
        val date = mealLogDao.getById(entryId)?.date
        mealLogDao.deleteById(entryId)
        if (date != null) {
            notifyDateChanged(date)
        }
    }

    private suspend fun notifyDateChanged(date: String) {
        runCatching { onDateDataChanged?.invoke(date) }
    }
}
