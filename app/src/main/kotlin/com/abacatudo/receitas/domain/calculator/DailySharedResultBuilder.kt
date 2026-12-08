package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import com.abacatudo.receitas.domain.model.SharedDailyResult
import kotlin.math.roundToInt

/**
 * Constrói um [SharedDailyResult] exclusivamente a partir de registros reais do diário,
 * respeitando integralmente os controles granulares de consentimento de privacidade.
 */
object DailySharedResultBuilder {

    const val CALORIE_MIN_RATIO = 0.60
    const val CALORIE_MAX_RATIO = 1.05
    const val PROTEIN_MIN_RATIO = 0.90

    fun buildForDate(
        userId: String,
        date: String,
        mealEntries: List<MealLogEntryEntity>,
        dailyGoal: DailyGoal?,
        waterTotalMl: Int,
        waterGoalMl: Int?,
        bodyMetricOnDate: BodyMetricEntity?,
        baselineWeightKg: Double?,
        consent: PrivacyConsentSettings,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): SharedDailyResult? {
        if (!consent.shareResultsEnabled) return null

        val hasMeals = mealEntries.isNotEmpty()
        val hasWater = waterTotalMl > 0
        val hasBodyMetric = bodyMetricOnDate != null

        val includeCalories = consent.shareCalories && hasMeals
        val includeMacros = consent.shareMacros && hasMeals
        val includeWater = consent.shareWater && hasWater
        val includeBodyMetrics = consent.shareBodyMetrics && hasBodyMetric

        if (!includeCalories && !includeMacros && !includeWater && !includeBodyMetrics) {
            return null
        }

        val kcal = if (includeCalories) mealEntries.sumOf { it.kcalConsumed }.roundToInt() else null
        val calGoal = if (includeCalories) dailyGoal?.calorieGoal else null
        val calMet = if (kcal != null && calGoal != null && calGoal > 0) {
            val minKcal = (calGoal * CALORIE_MIN_RATIO).roundToInt()
            val maxKcal = (calGoal * CALORIE_MAX_RATIO).roundToInt()
            kcal in minKcal..maxKcal
        } else {
            null
        }

        val protein = if (includeMacros) mealEntries.sumOf { it.proteinConsumedG } else null
        val protGoal = if (includeMacros) dailyGoal?.proteinGoalG else null
        val protMet = if (protein != null && protGoal != null && protGoal > 0) {
            protein >= protGoal * PROTEIN_MIN_RATIO
        } else {
            null
        }
        val carbs = if (includeMacros) mealEntries.sumOf { it.carbsConsumedG } else null
        val fat = if (includeMacros) mealEntries.sumOf { it.fatConsumedG } else null
        val fiber = if (includeMacros) mealEntries.sumOf { it.fiberConsumedG } else null

        val water = if (includeWater) waterTotalMl else null
        val wGoal = if (includeWater) waterGoalMl else null
        val waterMet = if (water != null && wGoal != null && wGoal > 0) {
            water >= wGoal
        } else {
            null
        }

        val weightDelta = if (includeBodyMetrics && baselineWeightKg != null) {
            bodyMetricOnDate.weightKg - baselineWeightKg
        } else {
            null
        }
        val bodyFat = if (includeBodyMetrics) bodyMetricOnDate.bodyFatPercent else null

        val evaluatedFlags = listOfNotNull(calMet, protMet, waterMet)
        val goalsEvaluatedCount = evaluatedFlags.size
        val goalsMetCount = evaluatedFlags.count { it }
        val adherencePercent = if (goalsEvaluatedCount > 0) {
            (goalsMetCount.toDouble() * 100.0) / goalsEvaluatedCount.toDouble()
        } else {
            null
        }

        val latestLocalUpdate = listOfNotNull(
            mealEntries.maxOfOrNull { it.loggedAt },
            bodyMetricOnDate?.updatedAt,
            nowEpochMs,
        ).maxOrNull() ?: nowEpochMs

        return SharedDailyResult(
            userId = userId,
            resultDate = date,
            kcalConsumed = kcal,
            calorieGoal = calGoal,
            calorieGoalMet = calMet,
            proteinConsumedG = protein,
            proteinGoalG = protGoal,
            proteinGoalMet = protMet,
            carbsConsumedG = carbs,
            fatConsumedG = fat,
            fiberConsumedG = fiber,
            waterConsumedMl = water,
            waterGoalMl = wGoal,
            waterGoalMet = waterMet,
            mealEntryCount = if (includeCalories || includeMacros) mealEntries.size else 0,
            weightDeltaKg = weightDelta,
            bodyFatPercent = bodyFat,
            adherencePercent = adherencePercent,
            goalsMetCount = goalsMetCount,
            goalsEvaluatedCount = goalsEvaluatedCount,
            updatedAtEpochMs = latestLocalUpdate,
        )
    }
}
