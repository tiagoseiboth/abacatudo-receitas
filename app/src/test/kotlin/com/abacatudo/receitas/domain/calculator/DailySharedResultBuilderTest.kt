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
}
