package com.abacatudo.receitas.domain.calculator

import kotlin.math.abs

/** Política que decide quando sugerir recálculo automático de meta calórica após novo peso. */
object WeightRecalcPolicy {

    const val DEFAULT_THRESHOLD_KG = 1.0

    fun shouldSuggestRecalculation(
        previousWeightKg: Double?,
        newWeightKg: Double,
        useAutoGoal: Boolean,
        thresholdKg: Double = DEFAULT_THRESHOLD_KG,
    ): Boolean {
        if (!useAutoGoal || previousWeightKg == null) return false
        if (!previousWeightKg.isFinite() || !newWeightKg.isFinite()) return false
        if (previousWeightKg <= 0.0 || newWeightKg <= 0.0) return false
        return abs(newWeightKg - previousWeightKg) >= thresholdKg
    }
}
