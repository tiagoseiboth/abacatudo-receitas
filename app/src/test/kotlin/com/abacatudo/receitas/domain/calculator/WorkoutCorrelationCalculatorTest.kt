package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.data.local.entity.GoalHistoryEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WorkoutCorrelationCalculatorTest {

    private fun meal(date: String, kcal: Double, protein: Double) = MealLogEntryEntity(
        id = 0,
        date = date,
        mealType = MealType.LUNCH,
        entryType = LogEntryType.FOOD,
        recipeId = null,
        foodItemId = null,
        titleSnapshot = "Prato",
        servingsConsumed = null,
        amountInGrams = 200.0,
        displayUnit = "g",
        displayQuantity = 200.0,
        kcalConsumed = kcal,
        proteinConsumedG = protein,
        carbsConsumedG = 50.0,
        fatConsumedG = 20.0,
        fiberConsumedG = 5.0,
        loggedAt = 1_000L,
    )

    @Test
    fun `correlates real workout vs non-workout diet days without inventing missing buckets`() {
        val today = LocalDate.parse("2026-12-09")
        val start = today.minusDays(13)
        val goal = DailyGoal(2000, 150, 200, 67)
        val goalHistory = listOf(GoalHistoryEntity(start.toString(), 2000, 150, 200, 67))

        val meals = listOf(
            meal("2026-12-01", 1900.0, 160.0), // dia de treino (dentro de 60%-105% de 2000)
            meal("2026-12-03", 2000.0, 140.0), // dia de treino
            meal("2026-12-02", 2600.0, 90.0),  // dia sem treino (acima da meta)
        )
        val water = mapOf(
            "2026-12-01" to 3000,
            "2026-12-03" to 2800,
            "2026-12-02" to 1500,
        )
        val metrics = listOf(
            BodyMetricEntity("2026-11-30", 82.0, 20.0, 100L), // semana 1
            BodyMetricEntity("2026-12-07", 81.2, 19.5, 200L), // semana 2 (baterá meta 2/2)
        )

        val res = WorkoutCorrelationCalculator.calculate(
            startDate = start,
            endDate = today,
            mealEntries = meals,
            waterTotalsByDate = water,
            goalHistory = goalHistory,
            fallbackGoal = goal,
            checkinDates = setOf("2026-12-01", "2026-12-03", "2026-12-08", "2026-12-09"),
            weeklyGoal = 2,
            bodyMetrics = metrics,
        )

        val w = requireNotNull(res.workoutDays)
        val nw = requireNotNull(res.nonWorkoutDays)
        assertEquals(2, w.daysCount)
        assertEquals(1950, w.avgKcal)
        assertEquals(150, w.avgProteinG)
        assertEquals(2900, w.avgWaterMl)
        assertEquals(100.0, w.calorieAdherencePercent, 0.01)

        assertEquals(1, nw.daysCount)
        assertEquals(2600, nw.avgKcal)
        assertEquals(0.0, nw.calorieAdherencePercent, 0.01)
        assertEquals(4, res.totalWorkoutDaysInPeriod)

        assertEquals(2, res.weeklyPoints.size)
        assertNotNull(res.avgWeightDeltaGoalMetWeeksKg)
        assertEquals(-0.8, res.avgWeightDeltaGoalMetWeeksKg!!, 0.01)
    }

    @Test
    fun `returns empty buckets when no real records exist`() {
        val today = LocalDate.parse("2026-12-09")
        val res = WorkoutCorrelationCalculator.calculate(
            startDate = today.minusDays(6),
            endDate = today,
            mealEntries = emptyList(),
            waterTotalsByDate = emptyMap(),
            goalHistory = emptyList(),
            fallbackGoal = DailyGoal(2000, 150, 200, 67),
            checkinDates = emptySet(),
            weeklyGoal = 3,
            bodyMetrics = emptyList(),
        )
        assertNull(res.workoutDays)
        assertNull(res.nonWorkoutDays)
        assertEquals(0, res.totalWorkoutDaysInPeriod)
        assertTrue(res.weeklyPoints.isEmpty())
    }
}
