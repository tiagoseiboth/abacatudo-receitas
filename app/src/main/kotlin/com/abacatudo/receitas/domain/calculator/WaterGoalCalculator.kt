package com.abacatudo.receitas.domain.calculator

import kotlin.math.roundToInt

/** Calcula a meta diária automática de hidratação com base no peso corporal (35 ml/kg). */
object WaterGoalCalculator {

    private const val ML_PER_KG = 35.0
    private const val STEP_ML = 50.0
    private const val MIN_GOAL_ML = 1500
    private const val DEFAULT_FALLBACK_ML = 2000

    fun calculateDailyGoalMl(weightKg: Double): Int {
        if (!weightKg.isFinite() || weightKg <= 0.0) return DEFAULT_FALLBACK_ML
        val rawMl = weightKg * ML_PER_KG
        val roundedToStep = ((rawMl / STEP_ML).roundToInt() * STEP_ML.toInt())
        return roundedToStep.coerceAtLeast(MIN_GOAL_ML)
    }
}
