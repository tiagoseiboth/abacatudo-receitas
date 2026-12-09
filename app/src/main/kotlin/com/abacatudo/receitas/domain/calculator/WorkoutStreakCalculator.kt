package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.domain.model.ChallengeCountMode
import com.abacatudo.receitas.domain.model.ChallengeParticipantProgress
import com.abacatudo.receitas.domain.model.GroupChallenge
import com.abacatudo.receitas.domain.model.GroupMemberItem
import com.abacatudo.receitas.domain.model.RankingPeriod
import com.abacatudo.receitas.domain.model.WorkoutCalendarDayState
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutMemberRankingRow
import com.abacatudo.receitas.domain.model.WorkoutOverrideStatus
import com.abacatudo.receitas.domain.model.WorkoutRankingCriterion
import com.abacatudo.receitas.domain.model.WorkoutSchedule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Calculadora pura JVM para estados de agenda, sequência (*streak*) com respeito a descansos,
 * progresso de desafios e ranking de constância em grupos privados.
 */
object WorkoutStreakCalculator {

    fun resolveDayState(
        date: LocalDate,
        checkinDates: Set<String>,
        schedule: WorkoutSchedule,
        overrides: Map<String, WorkoutOverrideStatus>,
        today: LocalDate,
    ): WorkoutCalendarDayState {
        val dateStr = date.toString()
        if (dateStr in checkinDates) return WorkoutCalendarDayState.COMPLETED

        val overrideStatus = overrides[dateStr]
        if (overrideStatus == WorkoutOverrideStatus.REST) return WorkoutCalendarDayState.REST
        if (overrideStatus == WorkoutOverrideStatus.SKIPPED) return WorkoutCalendarDayState.SKIPPED
        if (overrideStatus == WorkoutOverrideStatus.PLANNED) {
            return if (date.isBefore(today)) WorkoutCalendarDayState.MISSED else WorkoutCalendarDayState.PLANNED
        }

        val isScheduledByWeekday = schedule.isWeekdayPlanned(date)
        return when {
            isScheduledByWeekday && date.isBefore(today) -> WorkoutCalendarDayState.MISSED
            isScheduledByWeekday -> WorkoutCalendarDayState.PLANNED
            else -> WorkoutCalendarDayState.FREE
        }
    }

    /**
     * Conta quantos treinos consecutivos foram cumpridos na janela esperada,
     * preservando a sequência em dias de `REST` ou dias fora da agenda fixa.
     * Se `today` estiver agendado e ainda não confirmado, não quebra o streak antes do fim do dia.
     */
    fun computeCurrentStreak(
        checkinDates: Set<String>,
        schedule: WorkoutSchedule,
        overrides: Map<String, WorkoutOverrideStatus>,
        today: LocalDate,
        lookbackDays: Int = 365,
    ): Int {
        if (checkinDates.isEmpty()) return 0

        val earliestCheckin = checkinDates
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .minOrNull() ?: return 0

        val minDate = maxOf(earliestCheckin, today.minusDays(lookbackDays.toLong()))
        var streak = 0
        var cursor = today

        while (!cursor.isBefore(minDate)) {
            val dateStr = cursor.toString()
            if (dateStr in checkinDates) {
                streak++
            } else {
                val overrideStatus = overrides[dateStr]
                when (overrideStatus) {
                    WorkoutOverrideStatus.REST -> {
                        // Dia de descanso explícito funciona como escudo e não zera o streak.
                    }
                    WorkoutOverrideStatus.SKIPPED -> {
                        if (cursor.isBefore(today)) return streak
                    }
                    WorkoutOverrideStatus.PLANNED -> {
                        if (cursor.isBefore(today)) return streak
                    }
                    null -> {
                        if (schedule.isWeekdayPlanned(cursor)) {
                            if (cursor.isBefore(today)) return streak
                        }
                    }
                }
            }
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    /** Maior sequência histórica considerando todos os check-ins reais disponíveis. */
    fun computeLongestStreak(
        checkinDates: Set<String>,
        schedule: WorkoutSchedule,
        overrides: Map<String, WorkoutOverrideStatus>,
        today: LocalDate,
    ): Int {
        if (checkinDates.isEmpty()) return 0
        val parsed = checkinDates.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        val minDate = parsed.minOrNull() ?: return 0

        var best = 0
        var current = 0
        var cursor = minDate
        while (!cursor.isAfter(today)) {
            val dateStr = cursor.toString()
            if (dateStr in checkinDates) {
                current++
                if (current > best) best = current
            } else {
                val overrideStatus = overrides[dateStr]
                val breaks = when (overrideStatus) {
                    WorkoutOverrideStatus.REST -> false
                    WorkoutOverrideStatus.SKIPPED, WorkoutOverrideStatus.PLANNED -> cursor.isBefore(today)
                    null -> schedule.isWeekdayPlanned(cursor) && cursor.isBefore(today)
                }
                if (breaks) {
                    current = 0
                }
            }
            cursor = cursor.plusDays(1)
        }
        return best
    }

    /** Retorna `(diasTreinadosNaSemana, metaSemanal)` considerando semana Segunda -> Domingo. */
    fun computeWeeklyProgress(
        checkinDates: Set<String>,
        weeklyGoal: Int,
        referenceDate: LocalDate,
    ): Pair<Int, Int> {
        val weekStart = referenceDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekEnd = weekStart.plusDays(6)
        val count = checkinDates.count { dateStr ->
            val d = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return@count false
            !d.isBefore(weekStart) && !d.isAfter(weekEnd)
        }
        return count to weeklyGoal.coerceIn(1, 7)
    }

    /** Calcula progresso real de cada membro do grupo para um desafio com meta e prazo. */
    fun computeChallengeProgress(
        challenge: GroupChallenge,
        members: List<GroupMemberItem>,
        groupCheckins: List<WorkoutCheckin>,
    ): List<ChallengeParticipantProgress> {
        val target = challenge.targetCount.coerceAtLeast(1)
        val eligible = groupCheckins.filter { chk ->
            chk.workoutDate >= challenge.startDate && chk.workoutDate <= challenge.endDate
        }
        val byUser = eligible.groupBy { it.userId }

        return members.map { member ->
            val userCheckins = byUser[member.profile.userId].orEmpty()
            val count = when (challenge.countMode) {
                ChallengeCountMode.UNIQUE_DAYS -> userCheckins.map { it.workoutDate }.toSet().size
                ChallengeCountMode.TOTAL_CHECKINS -> userCheckins.size
            }
            val pct = ((count.toDouble() / target.toDouble()) * 100.0).coerceIn(0.0, 100.0)
            ChallengeParticipantProgress(
                member = member,
                currentCount = count,
                targetCount = target,
                percent = pct,
                completed = count >= target,
            )
        }.sortedWith(
            compareByDescending<ChallengeParticipantProgress> { it.currentCount }
                .thenBy { it.member.profile.displayName.lowercase() },
        )
    }

    /**
     * Calcula o ranking de constância em treinos no período selecionado usando exclusivamente
     * check-ins reais do grupo. Participantes sem check-in no período ficam ao final com `rank = null`.
     */
    fun computeGroupWorkoutRanking(
        members: List<GroupMemberItem>,
        groupCheckins: List<WorkoutCheckin>,
        schedulesByUser: Map<String, WorkoutSchedule>,
        overridesByUser: Map<String, Map<String, WorkoutOverrideStatus>>,
        period: RankingPeriod,
        criterion: WorkoutRankingCriterion,
        today: LocalDate,
    ): List<WorkoutMemberRankingRow> {
        val startDate = when (period) {
            RankingPeriod.DAILY -> today
            RankingPeriod.WEEKLY -> today.minusDays(6)
            RankingPeriod.MONTHLY -> today.minusDays(29)
            RankingPeriod.ALL_TIME -> null
        }

        val checkinsInPeriod = groupCheckins.filter { chk ->
            val d = runCatching { LocalDate.parse(chk.workoutDate) }.getOrNull() ?: return@filter false
            !d.isAfter(today) && (startDate == null || !d.isBefore(startDate))
        }
        val byUserPeriod = checkinsInPeriod.groupBy { it.userId }

        val rawRows = members.map { member ->
            val uid = member.profile.userId
            val userCheckins = byUserPeriod[uid].orEmpty()
            val trainedDaysSet = userCheckins.map { it.workoutDate }.toSet()
            val schedule = schedulesByUser[uid] ?: WorkoutSchedule(userId = uid)
            val overrides = overridesByUser[uid].orEmpty()

            val windowStart = startDate ?: userCheckins
                .mapNotNull { runCatching { LocalDate.parse(it.workoutDate) }.getOrNull() }
                .minOrNull()

            val longest = if (userCheckins.isNotEmpty()) {
                computeLongestStreak(trainedDaysSet, schedule, overrides, today)
            } else {
                0
            }

            val adherencePercent = if (userCheckins.isNotEmpty() && windowStart != null) {
                computeScheduleAdherence(
                    trainedDates = trainedDaysSet,
                    schedule = schedule,
                    overrides = overrides,
                    startDate = windowStart,
                    endDate = today,
                )
            } else {
                null
            }

            WorkoutMemberRankingRow(
                rank = null,
                member = member,
                trainedDays = trainedDaysSet.size,
                totalCheckins = userCheckins.size,
                longestStreak = longest,
                scheduleAdherencePercent = adherencePercent,
                hasRealData = userCheckins.isNotEmpty(),
            )
        }

        val sorted = rawRows.sortedWith { a, b ->
            if (a.hasRealData != b.hasRealData) {
                return@sortedWith if (a.hasRealData) -1 else 1
            }
            if (!a.hasRealData && !b.hasRealData) {
                return@sortedWith a.member.profile.displayName.lowercase()
                    .compareTo(b.member.profile.displayName.lowercase())
            }
            val primaryCmp = when (criterion) {
                WorkoutRankingCriterion.TRAINED_DAYS -> b.trainedDays.compareTo(a.trainedDays)
                WorkoutRankingCriterion.LONGEST_STREAK -> b.longestStreak.compareTo(a.longestStreak)
                WorkoutRankingCriterion.SCHEDULE_ADHERENCE ->
                    (b.scheduleAdherencePercent ?: -1.0).compareTo(a.scheduleAdherencePercent ?: -1.0)
                WorkoutRankingCriterion.TOTAL_CHECKINS -> b.totalCheckins.compareTo(a.totalCheckins)
            }
            if (primaryCmp != 0) return@sortedWith primaryCmp
            val tieBreak = b.trainedDays.compareTo(a.trainedDays)
            if (tieBreak != 0) return@sortedWith tieBreak
            a.member.profile.displayName.lowercase().compareTo(b.member.profile.displayName.lowercase())
        }

        var nextRank = 1
        return sorted.map { row ->
            if (row.hasRealData) row.copy(rank = nextRank++) else row.copy(rank = null)
        }
    }

    private fun computeScheduleAdherence(
        trainedDates: Set<String>,
        schedule: WorkoutSchedule,
        overrides: Map<String, WorkoutOverrideStatus>,
        startDate: LocalDate,
        endDate: LocalDate,
    ): Double? {
        var plannedOrExpected = 0
        var completed = 0
        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            val dateStr = cursor.toString()
            val ov = overrides[dateStr]
            val isExpected = when (ov) {
                WorkoutOverrideStatus.REST, WorkoutOverrideStatus.SKIPPED -> false
                WorkoutOverrideStatus.PLANNED -> true
                null -> schedule.isWeekdayPlanned(cursor)
            }
            if (isExpected) {
                plannedOrExpected++
                if (dateStr in trainedDates) {
                    completed++
                }
            }
            cursor = cursor.plusDays(1)
        }
        return if (plannedOrExpected > 0) {
            ((completed.toDouble() / plannedOrExpected.toDouble()) * 100.0).coerceIn(0.0, 100.0)
        } else {
            null
        }
    }
}
