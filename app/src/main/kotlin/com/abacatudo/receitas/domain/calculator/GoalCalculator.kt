package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.GoalPace
import kotlin.math.roundToInt

/** Calcula metas diárias de calorias e macronutrientes via equação de Mifflin-St Jeor. */
object GoalCalculator {

    private const val FEMALE_SAFETY_FLOOR_KCAL = 1200
    private const val MALE_SAFETY_FLOOR_KCAL = 1500
    private const val PROTEIN_SHARE = 0.30
    private const val CARBS_SHARE = 0.40
    private const val FAT_SHARE = 0.30
    private const val KCAL_PER_GRAM_PROTEIN = 4.0
    private const val KCAL_PER_GRAM_CARBS = 4.0
    private const val KCAL_PER_GRAM_FAT = 9.0

    fun calculate(
        sex: BiologicalSex,
        age: Int,
        heightCm: Int,
        weightKg: Double,
        activityLevel: ActivityLevel,
        goalPace: GoalPace,
    ): DailyGoal {
        val safeAge = age.coerceAtLeast(0)
        val safeHeightCm = heightCm.coerceAtLeast(0)
        val safeWeightKg = if (weightKg.isFinite()) weightKg.coerceAtLeast(0.0) else 0.0

        val sexConstant = when (sex) {
            BiologicalSex.MALE -> 5.0
            BiologicalSex.FEMALE -> -161.0
        }
        val safetyFloor = when (sex) {
            BiologicalSex.FEMALE -> FEMALE_SAFETY_FLOOR_KCAL
            BiologicalSex.MALE -> MALE_SAFETY_FLOOR_KCAL
        }

        val bmr = (10.0 * safeWeightKg) + (6.25 * safeHeightCm) - (5.0 * safeAge) + sexConstant
        val tdee = bmr * activityLevel.factor
        val rawTargetCalories = tdee - goalPace.dailyDeficitKcal
        val roundedTarget = if (rawTargetCalories.isFinite()) {
            rawTargetCalories.roundToInt()
        } else {
            safetyFloor
        }

        val hitSafetyFloor = roundedTarget < safetyFloor
        val calorieGoal = roundedTarget.coerceAtLeast(safetyFloor)

        return DailyGoal(
            calorieGoal = calorieGoal,
            proteinGoalG = (calorieGoal * PROTEIN_SHARE / KCAL_PER_GRAM_PROTEIN).roundToInt(),
            carbsGoalG = (calorieGoal * CARBS_SHARE / KCAL_PER_GRAM_CARBS).roundToInt(),
            fatGoalG = (calorieGoal * FAT_SHARE / KCAL_PER_GRAM_FAT).roundToInt(),
            hitSafetyFloor = hitSafetyFloor,
        )
    }
}
