package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeNutritionBreakdown

/** Calcula os valores nutricionais de ingredientes, receitas completas e porções consumidas. */
object RecipeNutritionCalculator {

    /** Calcula os nutrientes de um ingrediente a partir da tabela por 100 g e do peso em gramas. */
    fun calculateIngredient(
        foodPer100g: NutritionSummary,
        amountInGrams: Double,
    ): NutritionSummary {
        val factor = sanitizeNonNegative(amountInGrams) / 100.0
        return mapSanitized(foodPer100g) { it * factor }
    }

    /** Soma os ingredientes e calcula o total e o valor por porção conforme [servingsYield]. */
    fun calculateRecipe(
        ingredients: List<NutritionSummary>,
        servingsYield: Double,
    ): RecipeNutritionBreakdown {
        var totalKcal = 0.0
        var totalProteinG = 0.0
        var totalCarbsG = 0.0
        var totalFatG = 0.0
        var totalFiberG = 0.0

        for (ingredient in ingredients) {
            totalKcal += sanitizeNonNegative(ingredient.kcal)
            totalProteinG += sanitizeNonNegative(ingredient.proteinG)
            totalCarbsG += sanitizeNonNegative(ingredient.carbsG)
            totalFatG += sanitizeNonNegative(ingredient.fatG)
            totalFiberG += sanitizeNonNegative(ingredient.fiberG)
        }

        val total = NutritionSummary(
            kcal = sanitizeNonNegative(totalKcal),
            proteinG = sanitizeNonNegative(totalProteinG),
            carbsG = sanitizeNonNegative(totalCarbsG),
            fatG = sanitizeNonNegative(totalFatG),
            fiberG = sanitizeNonNegative(totalFiberG),
        )
        val safeServingsYield = if (servingsYield.isFinite()) {
            servingsYield.coerceAtLeast(1.0)
        } else {
            1.0
        }
        val perServing = mapSanitized(total) { it / safeServingsYield }

        return RecipeNutritionBreakdown(
            total = total,
            perServing = perServing,
            servingsYield = safeServingsYield,
        )
    }

    /** Escala o resumo nutricional de uma porção pela quantidade [servingsConsumed]. */
    fun scaleByServings(
        perServing: NutritionSummary,
        servingsConsumed: Double,
    ): NutritionSummary {
        val safeServings = sanitizeNonNegative(servingsConsumed)
        return mapSanitized(perServing) { it * safeServings }
    }

    private fun sanitizeNonNegative(value: Double): Double =
        if (value.isFinite()) value.coerceAtLeast(0.0) else 0.0

    private fun mapSanitized(
        summary: NutritionSummary,
        transform: (Double) -> Double,
    ): NutritionSummary = NutritionSummary(
        kcal = sanitizeNonNegative(transform(sanitizeNonNegative(summary.kcal))),
        proteinG = sanitizeNonNegative(transform(sanitizeNonNegative(summary.proteinG))),
        carbsG = sanitizeNonNegative(transform(sanitizeNonNegative(summary.carbsG))),
        fatG = sanitizeNonNegative(transform(sanitizeNonNegative(summary.fatG))),
        fiberG = sanitizeNonNegative(transform(sanitizeNonNegative(summary.fiberG))),
    )
}
