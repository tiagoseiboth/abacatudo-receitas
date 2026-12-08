package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.domain.model.DailyGoal
import org.junit.Assert.assertEquals
import org.junit.Test

class GoalHistoryResolverTest {

    private val initialGoal = DailyGoal(
        calorieGoal = 2200,
        proteinGoalG = 165,
        carbsGoalG = 220,
        fatGoalG = 73,
    )

    private val updatedGoal = DailyGoal(
        calorieGoal = 1800,
        proteinGoalG = 135,
        carbsGoalG = 180,
        fatGoalG = 60,
    )

    @Test
    fun `goal change on 2026-12-01 preserves prior goal for 2026-11-28 and applies new goal from 2026-12-01 onward`() {
        val history = listOf(
            GoalHistorySnapshot(effectiveDate = "2026-11-01", goal = initialGoal),
            GoalHistorySnapshot(effectiveDate = "2026-12-01", goal = updatedGoal),
        )

        assertEquals(
            initialGoal,
            GoalHistoryResolver.resolveGoalForDate("2026-11-28", history, fallbackCurrent = updatedGoal),
        )
        assertEquals(
            updatedGoal,
            GoalHistoryResolver.resolveGoalForDate("2026-12-01", history, fallbackCurrent = updatedGoal),
        )
        assertEquals(
            updatedGoal,
            GoalHistoryResolver.resolveGoalForDate("2026-12-02", history, fallbackCurrent = updatedGoal),
        )
    }

    @Test
    fun `empty history falls back to fallbackCurrent`() {
        val resolved = GoalHistoryResolver.resolveGoalForDate(
            date = "2026-12-01",
            history = emptyList(),
            fallbackCurrent = updatedGoal,
        )

        assertEquals(updatedGoal, resolved)
    }

    @Test
    fun `date earlier than earliest history entry falls back to fallbackCurrent`() {
        val history = listOf(
            GoalHistorySnapshot(effectiveDate = "2026-12-01", goal = updatedGoal),
        )

        val resolved = GoalHistoryResolver.resolveGoalForDate(
            date = "2026-11-28",
            history = history,
            fallbackCurrent = initialGoal,
        )

        assertEquals(initialGoal, resolved)
    }

    @Test
    fun `unsorted history still resolves most recent effectiveDate on or before target date`() {
        val middleGoal = DailyGoal(2000, 150, 200, 67)
        val history = listOf(
            GoalHistorySnapshot(effectiveDate = "2026-12-01", goal = updatedGoal),
            GoalHistorySnapshot(effectiveDate = "2026-11-01", goal = initialGoal),
            GoalHistorySnapshot(effectiveDate = "2026-11-15", goal = middleGoal),
        )

        assertEquals(
            middleGoal,
            GoalHistoryResolver.resolveGoalForDate("2026-11-28", history, fallbackCurrent = updatedGoal),
        )
    }
}
