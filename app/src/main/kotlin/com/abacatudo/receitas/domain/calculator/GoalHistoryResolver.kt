package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.domain.model.DailyGoal

/** Registro histórico da meta diária vigente a partir de [effectiveDate] (`YYYY-MM-DD`). */
data class GoalHistorySnapshot(
    val effectiveDate: String,
    val goal: DailyGoal,
)

/** Resolve a meta diária aplicável a uma data preservando o histórico de dias passados. */
object GoalHistoryResolver {

    fun resolveGoalForDate(
        date: String,
        history: List<GoalHistorySnapshot>,
        fallbackCurrent: DailyGoal,
    ): DailyGoal {
        if (history.isEmpty()) return fallbackCurrent

        val matching = history
            .filter { it.effectiveDate <= date }
            .sortedBy { it.effectiveDate }
            .lastOrNull()

        return matching?.goal ?: fallbackCurrent
    }
}
