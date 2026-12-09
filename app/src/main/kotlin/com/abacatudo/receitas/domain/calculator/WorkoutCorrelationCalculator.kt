package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.data.local.entity.GoalHistoryEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.WeeklyWorkoutWeightPoint
import com.abacatudo.receitas.domain.model.WorkoutDietBucketStats
import com.abacatudo.receitas.domain.model.WorkoutDietCorrelation
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/**
 * Correlaciona dados reais de treino com registros reais de dieta, água e evolução corporal,
 * sem gerar ou interpolar métricas inexistentes.
 */
object WorkoutCorrelationCalculator {

    fun calculate(
        startDate: LocalDate,
        endDate: LocalDate,
        mealEntries: List<MealLogEntryEntity>,
        waterTotalsByDate: Map<String, Int>,
        goalHistory: List<GoalHistoryEntity>,
        fallbackGoal: DailyGoal,
        checkinDates: Set<String>,
        weeklyGoal: Int,
        bodyMetrics: List<BodyMetricEntity>,
    ): WorkoutDietCorrelation {
        val entriesByDate = mealEntries.groupBy { it.date }
        val activeDietDates = (entriesByDate.keys + waterTotalsByDate.keys)
            .filter { d ->
                val parsed = runCatching { LocalDate.parse(d) }.getOrNull() ?: return@filter false
                !parsed.isBefore(startDate) && !parsed.isAfter(endDate)
            }
            .sorted()

        val workoutBucketRows = mutableListOf<DayDietSnapshot>()
        val nonWorkoutBucketRows = mutableListOf<DayDietSnapshot>()

        val snapshots = goalHistory.map {
            GoalHistorySnapshot(
                effectiveDate = it.effectiveDate,
                goal = DailyGoal(
                    calorieGoal = it.calorieGoal,
                    proteinGoalG = it.proteinGoalG,
                    carbsGoalG = it.carbsGoalG,
                    fatGoalG = it.fatGoalG,
                ),
            )
        }

        activeDietDates.forEach { dateStr ->
            val entries = entriesByDate[dateStr].orEmpty()
            val hasMeals = entries.isNotEmpty()
            val waterMl = waterTotalsByDate[dateStr] ?: 0
            if (!hasMeals && waterMl <= 0) return@forEach

            val goalOnDate = GoalHistoryResolver.resolveGoalForDate(dateStr, snapshots, fallbackGoal)
            val kcal = entries.sumOf { it.kcalConsumed }.roundToInt()
            val protein = entries.sumOf { it.proteinConsumedG }.roundToInt()
            val calGoal = goalOnDate.calorieGoal.coerceAtLeast(1)
            val calAdherent = if (hasMeals) {
                val minKcal = (calGoal * DailySharedResultBuilder.CALORIE_MIN_RATIO).roundToInt()
                val maxKcal = (calGoal * DailySharedResultBuilder.CALORIE_MAX_RATIO).roundToInt()
                kcal in minKcal..maxKcal
            } else {
                null
            }

            val snap = DayDietSnapshot(
                hasMeals = hasMeals,
                kcal = kcal,
                proteinG = protein,
                waterMl = waterMl,
                calAdherent = calAdherent,
            )
            if (dateStr in checkinDates) {
                workoutBucketRows += snap
            } else {
                nonWorkoutBucketRows += snap
            }
        }

        val totalWorkoutsInPeriod = checkinDates.count { dateStr ->
            val d = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return@count false
            !d.isBefore(startDate) && !d.isAfter(endDate)
        }

        val weeklyPoints = buildWeeklyWeightPoints(
            startDate = startDate,
            endDate = endDate,
            checkinDates = checkinDates,
            weeklyGoal = weeklyGoal.coerceIn(1, 7),
            bodyMetrics = bodyMetrics,
        )

        var sumGoalMetDelta = 0.0
        var countGoalMetDelta = 0
        var sumOtherDelta = 0.0
        var countOtherDelta = 0
        for (i in 1 until weeklyPoints.size) {
            val prev = weeklyPoints[i - 1]
            val curr = weeklyPoints[i]
            val delta = curr.weightKg - prev.weightKg
            if (curr.goalMet) {
                sumGoalMetDelta += delta
                countGoalMetDelta++
            } else {
                sumOtherDelta += delta
                countOtherDelta++
            }
        }

        return WorkoutDietCorrelation(
            workoutDays = summarizeBucket(workoutBucketRows),
            nonWorkoutDays = summarizeBucket(nonWorkoutBucketRows),
            totalWorkoutDaysInPeriod = totalWorkoutsInPeriod,
            weeklyPoints = weeklyPoints,
            avgWeightDeltaGoalMetWeeksKg = if (countGoalMetDelta > 0) sumGoalMetDelta / countGoalMetDelta else null,
            avgWeightDeltaOtherWeeksKg = if (countOtherDelta > 0) sumOtherDelta / countOtherDelta else null,
        )
    }

    private fun buildWeeklyWeightPoints(
        startDate: LocalDate,
        endDate: LocalDate,
        checkinDates: Set<String>,
        weeklyGoal: Int,
        bodyMetrics: List<BodyMetricEntity>,
    ): List<WeeklyWorkoutWeightPoint> {
        val metricsInRange = bodyMetrics
            .mapNotNull { m ->
                val d = runCatching { LocalDate.parse(m.date) }.getOrNull() ?: return@mapNotNull null
                if (d.isBefore(startDate) || d.isAfter(endDate)) null else (d to m)
            }
            .sortedBy { it.first }

        if (metricsInRange.isEmpty()) return emptyList()

        val byWeek = metricsInRange.groupBy { (d, _) ->
            d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        }

        return byWeek.entries
            .sortedBy { it.key }
            .map { (weekStart, weekEntries) ->
                val weekEnd = weekStart.plusDays(6)
                val trainedDays = checkinDates.count { dateStr ->
                    val d = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return@count false
                    !d.isBefore(weekStart) && !d.isAfter(weekEnd)
                }
                val latestWeight = weekEntries.last().second.weightKg
                WeeklyWorkoutWeightPoint(
                    weekStartDate = weekStart.toString(),
                    trainedDays = trainedDays,
                    weeklyGoal = weeklyGoal,
                    goalMet = trainedDays >= weeklyGoal,
                    weightKg = latestWeight,
                )
            }
    }

    private fun summarizeBucket(rows: List<DayDietSnapshot>): WorkoutDietBucketStats? {
        if (rows.isEmpty()) return null
        val mealDays = rows.filter { it.hasMeals }
        val avgKcal = if (mealDays.isNotEmpty()) mealDays.sumOf { it.kcal } / mealDays.size else 0
        val avgProtein = if (mealDays.isNotEmpty()) mealDays.sumOf { it.proteinG } / mealDays.size else 0
        val avgWater = rows.sumOf { it.waterMl } / rows.size
        val evaluated = rows.mapNotNull { it.calAdherent }
        val adherence = if (evaluated.isNotEmpty()) {
            (evaluated.count { it }.toDouble() / evaluated.size.toDouble()) * 100.0
        } else {
            0.0
        }
        return WorkoutDietBucketStats(
            daysCount = rows.size,
            avgKcal = avgKcal,
            avgProteinG = avgProtein,
            avgWaterMl = avgWater,
            calorieAdherencePercent = adherence,
        )
    }

    private data class DayDietSnapshot(
        val hasMeals: Boolean,
        val kcal: Int,
        val proteinG: Int,
        val waterMl: Int,
        val calAdherent: Boolean?,
    )
}
