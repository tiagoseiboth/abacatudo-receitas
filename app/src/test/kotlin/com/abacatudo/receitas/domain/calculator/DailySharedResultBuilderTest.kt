package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailySharedResultBuilderTest {

    private fun meal(kcal: Double, protein: Double, carbs: Double = 30.0, fat: Double = 10.0) =
        MealLogEntryEntity(
            id = 1L,
            date = "2026-12-08",
            mealType = MealType.LUNCH,
            entryType = LogEntryType.FOOD,
            titleSnapshot = "Frango com arroz",
            kcalConsumed = kcal,
            proteinConsumedG = protein,
            carbsConsumedG = carbs,
            fatConsumedG = fat,
            fiberConsumedG = 5.0,
            loggedAt = 10_000L,
        )

    @Test
    fun `returns null when shareResultsEnabled is false or no real records exist`() {
        val goal = DailyGoal(calorieGoal = 2000, proteinGoalG = 150, carbsGoalG = 200, fatGoalG = 65)
        val disabled = DailySharedResultBuilder.buildForDate(
            userId = "u1",
            date = "2026-12-08",
            mealEntries = listOf(meal(1800.0, 145.0)),
            dailyGoal = goal,
            waterTotalMl = 2500,
            waterGoalMl = 2500,
            bodyMetricOnDate = BodyMetricEntity("2026-12-08", 74.0, 15.0, 12_000L),
            baselineWeightKg = 76.0,
            consent = PrivacyConsentSettings(shareResultsEnabled = false),
        )
        assertNull(disabled)

        val emptyDay = DailySharedResultBuilder.buildForDate(
            userId = "u1",
            date = "2026-12-08",
            mealEntries = emptyList(),
            dailyGoal = goal,
            waterTotalMl = 0,
            waterGoalMl = 2500,
            bodyMetricOnDate = null,
            baselineWeightKg = null,
            consent = PrivacyConsentSettings(shareResultsEnabled = true),
        )
        assertNull(emptyDay)
    }

    @Test
    fun `calculates adherence and goal hits from real entries while hiding body metrics unless opted in`() {
        val goal = DailyGoal(calorieGoal = 2000, proteinGoalG = 150, carbsGoalG = 200, fatGoalG = 65)
        val result = DailySharedResultBuilder.buildForDate(
            userId = "u1",
            date = "2026-12-08",
            mealEntries = listOf(meal(1900.0, 140.0)),
            dailyGoal = goal,
            waterTotalMl = 2000,
            waterGoalMl = 2500,
            bodyMetricOnDate = BodyMetricEntity("2026-12-08", 74.0, 15.0, 12_000L),
            baselineWeightKg = 76.0,
            consent = PrivacyConsentSettings(
                shareResultsEnabled = true,
                shareCalories = true,
                shareMacros = true,
                shareWater = true,
                shareBodyMetrics = false,
            ),
        )

        assertNotNull(result)
        val r = result!!
        assertEquals(1900, r.kcalConsumed)
        assertTrue(r.calorieGoalMet == true)
        assertTrue(r.proteinGoalMet == true) // 140 >= 150 * 0.90 (135)
        assertFalse(r.waterGoalMet == true) // 2000 < 2500
        assertEquals(2, r.goalsMetCount)
        assertEquals(3, r.goalsEvaluatedCount)
        assertEquals(66.666, r.adherencePercent!!, 0.1)
        assertNull(r.weightDeltaKg)
        assertNull(r.bodyFatPercent)
    }

    @Test
    fun `includes body metrics delta and scrubs calories or water when consent toggles disable them`() {
        val goal = DailyGoal(calorieGoal = 2000, proteinGoalG = 150, carbsGoalG = 200, fatGoalG = 65)
        val result = DailySharedResultBuilder.buildForDate(
            userId = "u1",
            date = "2026-12-08",
            mealEntries = listOf(meal(1850.0, 150.0)),
            dailyGoal = goal,
            waterTotalMl = 2600,
            waterGoalMl = 2500,
            bodyMetricOnDate = BodyMetricEntity("2026-12-08", 74.0, 14.5, 15_000L),
            baselineWeightKg = 76.0,
            consent = PrivacyConsentSettings(
                shareResultsEnabled = true,
                shareCalories = false,
                shareMacros = true,
                shareWater = false,
                shareBodyMetrics = true,
            ),
        )

        assertNotNull(result)
        val r = result!!
        assertNull(r.kcalConsumed)
        assertNull(r.calorieGoalMet)
        assertNull(r.waterConsumedMl)
        assertNull(r.waterGoalMet)
        assertTrue(r.proteinGoalMet == true)
        assertEquals(1, r.goalsMetCount)
        assertEquals(1, r.goalsEvaluatedCount)
        assertEquals(100.0, r.adherencePercent!!, 0.01)
        assertEquals(-2.0, r.weightDeltaKg!!, 0.01)
        assertEquals(14.5, r.bodyFatPercent!!, 0.01)
    }

    @Test
    fun `builds sorted shared meals with food and recipe labels and honors meal privacy toggles`() {
        val entries = listOf(
            MealLogEntryEntity(
                id = 2L,
                date = "2026-12-09",
                mealType = MealType.DINNER,
                entryType = LogEntryType.RECIPE,
                titleSnapshot = "Omelete proteico",
                servingsConsumed = 1.5,
                kcalConsumed = 340.0,
                proteinConsumedG = 28.44,
                carbsConsumedG = 4.2,
                fatConsumedG = 22.0,
                fiberConsumedG = 1.0,
                loggedAt = 20_000L,
            ),
            MealLogEntryEntity(
                id = 1L,
                date = "2026-12-09",
                mealType = MealType.BREAKFAST,
                entryType = LogEntryType.FOOD,
                titleSnapshot = "Iogurte natural",
                amountInGrams = 170.0,
                displayUnit = "pote",
                displayQuantity = 1.0,
                kcalConsumed = 110.0,
                proteinConsumedG = 8.5,
                carbsConsumedG = 9.0,
                fatConsumedG = 4.5,
                fiberConsumedG = 0.0,
                loggedAt = 8_000L,
            ),
            MealLogEntryEntity(
                id = 3L,
                date = "2026-12-09",
                mealType = MealType.LUNCH,
                entryType = LogEntryType.FOOD,
                titleSnapshot = "Arroz integral",
                amountInGrams = 150.0,
                kcalConsumed = 186.0,
                proteinConsumedG = 3.9,
                carbsConsumedG = 38.7,
                fatConsumedG = 1.5,
                fiberConsumedG = 4.0,
                loggedAt = 12_000L,
            ),
        )

        val fullMeals = DailySharedResultBuilder.buildForDate(
            userId = "u1",
            date = "2026-12-09",
            mealEntries = entries,
            dailyGoal = null,
            waterTotalMl = 0,
            waterGoalMl = null,
            bodyMetricOnDate = null,
            baselineWeightKg = null,
            consent = PrivacyConsentSettings(
                shareResultsEnabled = true,
                shareCalories = true,
                shareMacros = true,
                shareWater = false,
                shareBodyMetrics = false,
                shareMeals = true,
            ),
        )!!
        assertEquals(listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER), fullMeals.meals.map { it.mealType })
        assertEquals("1 pote (170g)", fullMeals.meals[0].quantityLabel)
        assertEquals("150 g", fullMeals.meals[1].quantityLabel)
        assertEquals("1,5 porções", fullMeals.meals[2].quantityLabel)
        assertEquals(28.4, fullMeals.meals[2].proteinG!!, 0.01)

        val onlyMealsNoNumbers = DailySharedResultBuilder.buildForDate(
            userId = "u1",
            date = "2026-12-09",
            mealEntries = entries,
            dailyGoal = null,
            waterTotalMl = 0,
            waterGoalMl = null,
            bodyMetricOnDate = null,
            baselineWeightKg = null,
            consent = PrivacyConsentSettings(
                shareResultsEnabled = true,
                shareCalories = false,
                shareMacros = false,
                shareWater = false,
                shareBodyMetrics = false,
                shareMeals = true,
            ),
        )!!
        assertEquals(3, onlyMealsNoNumbers.mealEntryCount)
        assertEquals(3, onlyMealsNoNumbers.meals.size)
        assertNull(onlyMealsNoNumbers.kcalConsumed)
        assertNull(onlyMealsNoNumbers.meals.first().kcal)
        assertNull(onlyMealsNoNumbers.meals.first().proteinG)

        val hiddenMeals = DailySharedResultBuilder.buildForDate(
            userId = "u1",
            date = "2026-12-09",
            mealEntries = entries,
            dailyGoal = null,
            waterTotalMl = 0,
            waterGoalMl = null,
            bodyMetricOnDate = null,
            baselineWeightKg = null,
            consent = PrivacyConsentSettings(
                shareResultsEnabled = true,
                shareCalories = true,
                shareMacros = false,
                shareMeals = false,
            ),
        )!!
        assertTrue(hiddenMeals.meals.isEmpty())
    }
}
