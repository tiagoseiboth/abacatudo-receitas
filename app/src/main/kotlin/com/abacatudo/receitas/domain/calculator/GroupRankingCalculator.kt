package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.domain.model.GroupCollectiveStats
import com.abacatudo.receitas.domain.model.GroupMemberItem
import com.abacatudo.receitas.domain.model.MemberRankingRow
import com.abacatudo.receitas.domain.model.RankingCriterion
import com.abacatudo.receitas.domain.model.RankingPeriod
import com.abacatudo.receitas.domain.model.SharedDailyResult
import java.time.LocalDate

/** Calcula o ranking e estatísticas coletivas reais de um grupo a partir de resultados sincronizados. */
object GroupRankingCalculator {

    fun calculateRanking(
        members: List<GroupMemberItem>,
        results: List<SharedDailyResult>,
        period: RankingPeriod,
        criterion: RankingCriterion,
        today: LocalDate = LocalDate.now(),
    ): Pair<List<MemberRankingRow>, GroupCollectiveStats> {
        val windowStart: LocalDate?
        val prevWindowStart: LocalDate?
        val prevWindowEnd: LocalDate?
        when (period) {
            RankingPeriod.DAILY -> {
                windowStart = today
                prevWindowStart = today.minusDays(1)
                prevWindowEnd = today.minusDays(1)
            }
            RankingPeriod.WEEKLY -> {
                windowStart = today.minusDays(6)
                prevWindowStart = today.minusDays(13)
                prevWindowEnd = today.minusDays(7)
            }
            RankingPeriod.MONTHLY -> {
                windowStart = today.minusDays(29)
                prevWindowStart = today.minusDays(59)
                prevWindowEnd = today.minusDays(30)
            }
            RankingPeriod.ALL_TIME -> {
                windowStart = null
                prevWindowStart = null
                prevWindowEnd = null
            }
        }

        val todayStr = today.toString()
        val windowStartStr = windowStart?.toString()
        val prevStartStr = prevWindowStart?.toString()
        val prevEndStr = prevWindowEnd?.toString()

        val resultsByUser = results.groupBy { it.userId }

        val unsortedRows = members.map { member ->
            val userAllResults = resultsByUser[member.profile.userId].orEmpty()
                .filter { it.resultDate <= todayStr }
                .sortedBy { it.resultDate }

            val periodResults = if (windowStartStr == null) {
                userAllResults
            } else {
                userAllResults.filter { it.resultDate in windowStartStr..todayStr }
            }

            val hasRealData = periodResults.isNotEmpty()
            val loggedDaysCount = periodResults.size
            val totalMealEntries = periodResults.sumOf { it.mealEntryCount }
            val totalGoalsMet = periodResults.sumOf { it.goalsMetCount }
            val totalGoalsEvaluated = periodResults.sumOf { it.goalsEvaluatedCount }
            val adherenceValues = periodResults.mapNotNull { it.adherencePercent }
            val averageAdherencePercent = if (adherenceValues.isNotEmpty()) {
                adherenceValues.average()
            } else {
                null
            }
            val bestDayAdherencePercent = adherenceValues.maxOrNull()
            val bestStreakDays = computeBestGoalStreak(periodResults)
            val totalWaterMl = periodResults.sumOf { it.waterConsumedMl ?: 0 }
            val latestResult = periodResults.lastOrNull()
            val latestWeightDeltaKg = periodResults.lastOrNull { it.weightDeltaKg != null }?.weightDeltaKg
            val latestBodyFatPercent = periodResults.lastOrNull { it.bodyFatPercent != null }?.bodyFatPercent
            val lastUpdatedAtEpochMs = periodResults.maxOfOrNull { it.updatedAtEpochMs }

            val evolutionDeltaPercent = computeEvolutionDelta(
                period = period,
                periodResults = periodResults,
                userAllResults = userAllResults,
                prevStartStr = prevStartStr,
                prevEndStr = prevEndStr,
                averageAdherencePercent = averageAdherencePercent,
            )

            MemberRankingRow(
                rank = null,
                hasRealData = hasRealData,
                member = member,
                loggedDaysCount = loggedDaysCount,
                totalMealEntries = totalMealEntries,
                totalGoalsMet = totalGoalsMet,
                totalGoalsEvaluated = totalGoalsEvaluated,
                averageAdherencePercent = averageAdherencePercent,
                bestDayAdherencePercent = bestDayAdherencePercent,
                bestStreakDays = bestStreakDays,
                totalWaterMl = totalWaterMl,
                latestWeightDeltaKg = latestWeightDeltaKg,
                latestBodyFatPercent = latestBodyFatPercent,
                latestResult = latestResult,
                evolutionDeltaPercent = evolutionDeltaPercent,
                lastUpdatedAtEpochMs = lastUpdatedAtEpochMs,
            )
        }

        val comparator = when (criterion) {
            RankingCriterion.BEST_RESULT -> compareByDescending<MemberRankingRow> { it.hasRealData }
                .thenByDescending { it.bestStreakDays }
                .thenByDescending { it.bestDayAdherencePercent ?: -1.0 }
                .thenByDescending { it.averageAdherencePercent ?: -1.0 }
                .thenByDescending { it.loggedDaysCount }
                .thenBy { it.member.profile.displayName.lowercase() }

            RankingCriterion.ACCUMULATED -> compareByDescending<MemberRankingRow> { it.hasRealData }
                .thenByDescending { it.totalGoalsMet }
                .thenByDescending { it.averageAdherencePercent ?: -1.0 }
                .thenByDescending { it.loggedDaysCount }
                .thenByDescending { it.totalMealEntries }
                .thenBy { it.member.profile.displayName.lowercase() }

            RankingCriterion.EVOLUTION -> compareByDescending<MemberRankingRow> { it.hasRealData }
                .thenByDescending { it.evolutionDeltaPercent != null }
                .thenByDescending { it.evolutionDeltaPercent ?: Double.NEGATIVE_INFINITY }
                .thenByDescending { it.averageAdherencePercent ?: -1.0 }
                .thenByDescending { it.loggedDaysCount }
                .thenBy { it.member.profile.displayName.lowercase() }

            RankingCriterion.RECORD_COUNT -> compareByDescending<MemberRankingRow> { it.hasRealData }
                .thenByDescending { it.loggedDaysCount }
                .thenByDescending { it.totalMealEntries }
                .thenByDescending { it.averageAdherencePercent ?: -1.0 }
                .thenBy { it.member.profile.displayName.lowercase() }
        }

        var nextRank = 1
        val rankedRows = unsortedRows.sortedWith(comparator).map { row ->
            if (row.hasRealData) {
                row.copy(rank = nextRank++)
            } else {
                row.copy(rank = null)
            }
        }

        val activeRows = rankedRows.filter { it.hasRealData }
        val allAdherences = activeRows.mapNotNull { it.averageAdherencePercent }
        val stats = GroupCollectiveStats(
            activeMembersCount = activeRows.size,
            totalMembersCount = members.size,
            totalLoggedDays = activeRows.sumOf { it.loggedDaysCount },
            totalGoalsMet = activeRows.sumOf { it.totalGoalsMet },
            averageAdherencePercent = if (allAdherences.isNotEmpty()) allAdherences.average() else null,
            totalWaterMl = activeRows.sumOf { it.totalWaterMl },
            lastUpdatedAtEpochMs = activeRows.mapNotNull { it.lastUpdatedAtEpochMs }.maxOrNull(),
        )

        return rankedRows to stats
    }

    fun computeBestGoalStreak(sortedResultsAsc: List<SharedDailyResult>): Int {
        if (sortedResultsAsc.isEmpty()) return 0
        var best = 0
        var current = 0
        var prevDate: LocalDate? = null
        for (item in sortedResultsAsc) {
            val parsed = runCatching { LocalDate.parse(item.resultDate) }.getOrNull() ?: continue
            val qualified = item.goalsMetCount > 0 || (item.adherencePercent ?: 0.0) > 0.0
            if (!qualified) {
                current = 0
                prevDate = null
                continue
            }
            current = if (prevDate != null && prevDate.plusDays(1) == parsed) {
                current + 1
            } else {
                1
            }
            prevDate = parsed
            if (current > best) best = current
        }
        return best
    }

    private fun computeEvolutionDelta(
        period: RankingPeriod,
        periodResults: List<SharedDailyResult>,
        userAllResults: List<SharedDailyResult>,
        prevStartStr: String?,
        prevEndStr: String?,
        averageAdherencePercent: Double?,
    ): Double? {
        if (averageAdherencePercent == null) return null
        if (period == RankingPeriod.ALL_TIME) {
            val withAdherence = periodResults.filter { it.adherencePercent != null }
            if (withAdherence.size < 2) return null
            val mid = withAdherence.size / 2
            val firstHalfAvg = withAdherence.take(mid).mapNotNull { it.adherencePercent }.average()
            val secondHalfAvg = withAdherence.drop(mid).mapNotNull { it.adherencePercent }.average()
            return secondHalfAvg - firstHalfAvg
        }
        if (prevStartStr == null || prevEndStr == null) return null
        val prevAdherences = userAllResults
            .filter { it.resultDate in prevStartStr..prevEndStr }
            .mapNotNull { it.adherencePercent }
        if (prevAdherences.isEmpty()) return null
        return averageAdherencePercent - prevAdherences.average()
    }
}
