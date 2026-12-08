package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.domain.model.NutritionSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeNutritionCalculatorTest {

    @Test
    fun `calculateIngredient scales per 100g values by amount in grams`() {
        val chickenPer100g = NutritionSummary(
            kcal = 165.0,
            proteinG = 31.0,
            carbsG = 0.0,
            fatG = 3.6,
            fiberG = 0.0,
        )

        val result = RecipeNutritionCalculator.calculateIngredient(chickenPer100g, 150.0)

        assertEquals(247.5, result.kcal, 0.001)
        assertEquals(46.5, result.proteinG, 0.001)
        assertEquals(0.0, result.carbsG, 0.001)
        assertEquals(5.4, result.fatG, 0.001)
        assertEquals(0.0, result.fiberG, 0.001)
    }

    @Test
    fun `calculateRecipe sums all ingredients and divides by servingsYield`() {
        val ingredients = listOf(
            NutritionSummary(kcal = 300.0, proteinG = 20.0, carbsG = 30.0, fatG = 10.0, fiberG = 4.0),
            NutritionSummary(kcal = 500.0, proteinG = 40.0, carbsG = 50.0, fatG = 14.0, fiberG = 8.0),
        )

        val breakdown = RecipeNutritionCalculator.calculateRecipe(ingredients, servingsYield = 4.0)

        assertEquals(800.0, breakdown.total.kcal, 0.001)
        assertEquals(60.0, breakdown.total.proteinG, 0.001)
        assertEquals(80.0, breakdown.total.carbsG, 0.001)
        assertEquals(24.0, breakdown.total.fatG, 0.001)
        assertEquals(12.0, breakdown.total.fiberG, 0.001)

        assertEquals(200.0, breakdown.perServing.kcal, 0.001)
        assertEquals(15.0, breakdown.perServing.proteinG, 0.001)
        assertEquals(20.0, breakdown.perServing.carbsG, 0.001)
        assertEquals(6.0, breakdown.perServing.fatG, 0.001)
        assertEquals(3.0, breakdown.perServing.fiberG, 0.001)
        assertEquals(4.0, breakdown.servingsYield, 0.001)
    }

    @Test
    fun `scaleByServings scales perServing for half and one and a half portions`() {
        val perServing = NutritionSummary(
            kcal = 200.0,
            proteinG = 15.0,
            carbsG = 20.0,
            fatG = 6.0,
            fiberG = 3.0,
        )

        val half = RecipeNutritionCalculator.scaleByServings(perServing, 0.5)
        assertEquals(100.0, half.kcal, 0.001)
        assertEquals(7.5, half.proteinG, 0.001)
        assertEquals(10.0, half.carbsG, 0.001)
        assertEquals(3.0, half.fatG, 0.001)
        assertEquals(1.5, half.fiberG, 0.001)

        val oneAndHalf = RecipeNutritionCalculator.scaleByServings(perServing, 1.5)
        assertEquals(300.0, oneAndHalf.kcal, 0.001)
        assertEquals(22.5, oneAndHalf.proteinG, 0.001)
        assertEquals(30.0, oneAndHalf.carbsG, 0.001)
        assertEquals(9.0, oneAndHalf.fatG, 0.001)
        assertEquals(4.5, oneAndHalf.fiberG, 0.001)
    }

    @Test
    fun `guards against non-positive and non-finite quantities prevent NaN Infinity and negatives`() {
        val food = NutritionSummary(kcal = 200.0, proteinG = 10.0, carbsG = 25.0, fatG = 5.0, fiberG = 2.0)

        listOf(0.0, -50.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { badGrams ->
            val ingredient = RecipeNutritionCalculator.calculateIngredient(food, badGrams)
            assertFiniteZero(ingredient)
        }

        listOf(0.0, -2.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { badYield ->
            val breakdown = RecipeNutritionCalculator.calculateRecipe(listOf(food), badYield)
            assertTrue(breakdown.servingsYield.isFinite() && breakdown.servingsYield >= 1.0)
            assertFiniteNonNegative(breakdown.total)
            assertFiniteNonNegative(breakdown.perServing)
            assertEquals(200.0, breakdown.perServing.kcal, 0.001)
        }

        listOf(0.0, -1.5, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { badServings ->
            val scaled = RecipeNutritionCalculator.scaleByServings(food, badServings)
            assertFiniteZero(scaled)
        }
    }

    private fun assertFiniteNonNegative(summary: NutritionSummary) {
        listOf(summary.kcal, summary.proteinG, summary.carbsG, summary.fatG, summary.fiberG).forEach { value ->
            assertTrue("Expected finite non-negative value, got $value", value.isFinite() && value >= 0.0)
        }
    }

    private fun assertFiniteZero(summary: NutritionSummary) {
        assertFiniteNonNegative(summary)
        assertEquals(0.0, summary.kcal, 0.0001)
        assertEquals(0.0, summary.proteinG, 0.0001)
        assertEquals(0.0, summary.carbsG, 0.0001)
        assertEquals(0.0, summary.fatG, 0.0001)
        assertEquals(0.0, summary.fiberG, 0.0001)
    }
}
