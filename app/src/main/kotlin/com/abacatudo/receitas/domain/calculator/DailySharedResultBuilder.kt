package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SharedMealItem
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Constrói um [SharedDailyResult] exclusivamente a partir de registros reais do diário,
 * respeitando integralmente os controles granulares de consentimento de privacidade.
 */
object DailySharedResultBuilder {

    const val CALORIE_MIN_RATIO = 0.60
    const val CALORIE_MAX_RATIO = 1.05
    const val PROTEIN_MIN_RATIO = 0.90
    private const val MAX_SHARED_MEALS_PER_DAY = 100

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
        val includeMeals = consent.shareMeals && hasMeals

        if (!includeCalories && !includeMacros && !includeWater && !includeBodyMetrics && !includeMeals) {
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

        val sharedMeals = if (includeMeals) {
            mealEntries
                .asSequence()
                .filter { it.titleSnapshot.trim().isNotBlank() }
                .sortedWith(
                    compareBy<MealLogEntryEntity>(
                        { MealType.entries.indexOf(it.mealType) },
                        { it.loggedAt },
                        { it.id },
                    ),
                )
                .take(MAX_SHARED_MEALS_PER_DAY)
                .map { entry ->
                    SharedMealItem(
                        mealType = entry.mealType,
                        entryType = entry.entryType,
                        title = entry.titleSnapshot.trim().take(120),
                        quantityLabel = formatQuantityLabel(entry).take(60),
                        kcal = if (includeCalories) entry.kcalConsumed.roundToInt().coerceIn(0, 15_000) else null,
                        proteinG = if (includeMacros) roundOneDecimal(entry.proteinConsumedG, max = 1500.0) else null,
                        carbsG = if (includeMacros) roundOneDecimal(entry.carbsConsumedG, max = 2000.0) else null,
                        fatG = if (includeMacros) roundOneDecimal(entry.fatConsumedG, max = 1000.0) else null,
                        fiberG = if (includeMacros) roundOneDecimal(entry.fiberConsumedG, max = 500.0) else null,
                        loggedAtEpochMs = entry.loggedAt.coerceAtLeast(0L),
                    )
                }
                .toList()
        } else {
            emptyList()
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
            mealEntryCount = if (includeCalories || includeMacros || includeMeals) mealEntries.size else 0,
            weightDeltaKg = weightDelta,
            bodyFatPercent = bodyFat,
            adherencePercent = adherencePercent,
            goalsMetCount = goalsMetCount,
            goalsEvaluatedCount = goalsEvaluatedCount,
            updatedAtEpochMs = latestLocalUpdate,
            meals = sharedMeals,
        )
    }

    private fun formatQuantityLabel(entry: MealLogEntryEntity): String = when (entry.entryType) {
        LogEntryType.RECIPE -> {
            val servings = (entry.servingsConsumed ?: 1.0).takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            val unitWord = if (abs(servings - 1.0) < 0.001) "porção" else "porções"
            "${formatCompactDecimal(servings)} $unitWord"
        }
        LogEntryType.FOOD -> {
            val grams = (entry.amountInGrams ?: 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
            val unit = entry.displayUnit?.trim()
            val qty = entry.displayQuantity
            if (!unit.isNullOrBlank() && unit != "g" && qty != null && qty.isFinite() && qty > 0.0) {
                "${formatCompactDecimal(qty)} $unit (${formatCompactDecimal(grams)}g)"
            } else {
                "${formatCompactDecimal(grams)} g"
            }
        }
    }

    private fun formatCompactDecimal(value: Double): String {
        val rounded = round(value * 10.0) / 10.0
        val roundedInt = rounded.roundToInt()
        return if (abs(rounded - roundedInt) < 0.001) {
            roundedInt.toString()
        } else {
            String.format(Locale.forLanguageTag("pt-BR"), "%.1f", rounded)
        }
    }

    private fun roundOneDecimal(value: Double, max: Double): Double? {
        if (!value.isFinite()) return null
        val clamped = value.coerceIn(0.0, max)
        return (clamped * 10.0).roundToInt() / 10.0
    }
}
