package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.BuiltinMealPlan
import com.abacatudo.receitas.domain.model.BuiltinMealPlanEntry
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealPlanApplyMode
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.parser.TextNormalizer

/** Prévia calculada de um modelo de cardápio diário pronto. */
data class MealPlanPreview(
    val plan: BuiltinMealPlan,
    val totalNutrition: NutritionSummary,
    val resolvedCount: Int,
    val missingCount: Int,
    val entriesByMeal: Map<MealType, List<BuiltinMealPlanEntry>>,
)

/** Repositório para visualização e aplicação de modelos de cardápio diário no diário alimentar. */
class MealPlanRepository(
    private val loadPlans: () -> List<BuiltinMealPlan>,
    private val recipeDao: RecipeDao,
    private val foodItemDao: FoodItemDao,
    private val diaryRepository: DiaryRepository,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
) {
    fun getMealPlans(): List<BuiltinMealPlan> = loadPlans()

    suspend fun buildPlanPreview(plan: BuiltinMealPlan): MealPlanPreview {
        var totalKcal = 0.0
        var totalProt = 0.0
        var totalCarbs = 0.0
        var totalFat = 0.0
        var totalFiber = 0.0
        var resolved = 0
        var missing = 0

        for (entry in plan.entries) {
            when (entry.entryType) {
                LogEntryType.RECIPE -> {
                    val recipeEntity = recipeDao.getByNormalizedTitle(TextNormalizer.normalize(entry.referenceName))
                    val full = recipeEntity?.let { recipeDao.getByIdWithIngredients(it.id) }
                    if (full == null) {
                        missing++
                    } else {
                        resolved++
                        val breakdown = RecipeNutritionCalculator.calculateRecipe(
                            ingredients = full.ingredients.map {
                                NutritionSummary(
                                    kcal = it.kcalTotal,
                                    proteinG = it.proteinTotalG,
                                    carbsG = it.carbsTotalG,
                                    fatG = it.fatTotalG,
                                    fiberG = it.fiberTotalG,
                                )
                            },
                            servingsYield = full.recipe.servingsYield,
                        )
                        val scaled = RecipeNutritionCalculator.scaleByServings(
                            perServing = breakdown.perServing,
                            servingsConsumed = (entry.servings ?: 1.0).coerceAtLeast(0.1),
                        )
                        totalKcal += scaled.kcal
                        totalProt += scaled.proteinG
                        totalCarbs += scaled.carbsG
                        totalFat += scaled.fatG
                        totalFiber += scaled.fiberG
                    }
                }
                LogEntryType.FOOD -> {
                    val food = foodItemDao.getByNormalizedName(TextNormalizer.normalize(entry.referenceName))
                    if (food == null) {
                        missing++
                    } else {
                        resolved++
                        val grams = (entry.amountInGrams ?: 100.0).coerceAtLeast(1.0)
                        val calc = RecipeNutritionCalculator.calculateIngredient(
                            foodPer100g = NutritionSummary(
                                kcal = food.kcalPer100g,
                                proteinG = food.proteinPer100g,
                                carbsG = food.carbsPer100g,
                                fatG = food.fatPer100g,
                                fiberG = food.fiberPer100g,
                            ),
                            amountInGrams = grams,
                        )
                        totalKcal += calc.kcal
                        totalProt += calc.proteinG
                        totalCarbs += calc.carbsG
                        totalFat += calc.fatG
                        totalFiber += calc.fiberG
                    }
                }
            }
        }

        return MealPlanPreview(
            plan = plan,
            totalNutrition = NutritionSummary(
                kcal = totalKcal,
                proteinG = totalProt,
                carbsG = totalCarbs,
                fatG = totalFat,
                fiberG = totalFiber,
            ),
            resolvedCount = resolved,
            missingCount = missing,
            entriesByMeal = plan.entries.groupBy { it.mealType },
        )
    }

    suspend fun applyMealPlan(
        plan: BuiltinMealPlan,
        targetDate: String,
        mode: MealPlanApplyMode,
        loggedAt: Long = System.currentTimeMillis(),
    ): Int {
        var applied = 0
        runInTransaction {
            if (mode == MealPlanApplyMode.REPLACE) {
                diaryRepository.clearEntriesForDate(targetDate)
            }
            plan.entries.forEachIndexed { index, entry ->
                val ts = loggedAt + index
                when (entry.entryType) {
                    LogEntryType.RECIPE -> {
                        val recipe = recipeDao.getByNormalizedTitle(TextNormalizer.normalize(entry.referenceName))
                        if (recipe != null) {
                            diaryRepository.logRecipe(
                                date = targetDate,
                                mealType = entry.mealType,
                                recipeId = recipe.id,
                                servingsConsumed = (entry.servings ?: 1.0).coerceAtLeast(0.1),
                                loggedAt = ts,
                            )
                            applied++
                        }
                    }
                    LogEntryType.FOOD -> {
                        val food = foodItemDao.getByNormalizedName(TextNormalizer.normalize(entry.referenceName))
                        if (food != null) {
                            diaryRepository.logFood(
                                date = targetDate,
                                mealType = entry.mealType,
                                foodItemId = food.id,
                                amountInGrams = (entry.amountInGrams ?: 100.0).coerceAtLeast(1.0),
                                displayUnit = entry.displayUnit,
                                displayQuantity = entry.displayQuantity,
                                loggedAt = ts,
                            )
                            applied++
                        }
                    }
                }
            }
        }
        return applied
    }
}
