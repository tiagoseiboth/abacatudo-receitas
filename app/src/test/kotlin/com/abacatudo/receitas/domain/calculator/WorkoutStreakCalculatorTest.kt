package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.domain.model.ChallengeCountMode
import com.abacatudo.receitas.domain.model.GroupChallenge
import com.abacatudo.receitas.domain.model.GroupMemberItem
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.RankingPeriod
import com.abacatudo.receitas.domain.model.SocialProfile
import com.abacatudo.receitas.domain.model.WorkoutBadge
import com.abacatudo.receitas.domain.model.WorkoutCalendarDayState
import com.abacatudo.receitas.domain.model.WorkoutCategory
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutOverrideStatus
import com.abacatudo.receitas.domain.model.WorkoutPhotoSource
import com.abacatudo.receitas.domain.model.WorkoutRankingCriterion
import com.abacatudo.receitas.domain.model.WorkoutSchedule
import com.abacatudo.receitas.domain.model.resolveWorkoutBadges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WorkoutStreakCalculatorTest {

    @Test
    fun `streak preserves count across REST override and unscheduled days while breaking on missed day`() {
        // 2026-12-09 é quarta-feira (3). Agenda fixa: Seg(1), Qua(3), Sex(5)
        val today = LocalDate.parse("2026-12-09")
        val schedule = WorkoutSchedule(userId = "u-1", plannedWeekdays = setOf(1, 3, 5), weeklyGoal = 3)
        val overrides = mapOf("2026-12-07" to WorkoutOverrideStatus.REST) // Segunda foi descanso
        val checkins = setOf(
            "2026-12-09", // Quarta
            "2026-12-04", // Sexta anterior
            "2026-12-02", // Quarta anterior
        )

        val streak = WorkoutStreakCalculator.computeCurrentStreak(checkins, schedule, overrides, today)
        assertEquals(3, streak)

        // Se removermos o descanso de segunda, segunda vira dia planejado faltante e quebra o streak em 1
        val brokenStreak = WorkoutStreakCalculator.computeCurrentStreak(checkins, schedule, emptyMap(), today)
        assertEquals(1, brokenStreak)
        assertEquals(
            WorkoutCalendarDayState.MISSED,
            WorkoutStreakCalculator.resolveDayState(
                date = LocalDate.parse("2026-12-07"),
                checkinDates = checkins,
                schedule = schedule,
                overrides = emptyMap(),
                today = today,
            ),
        )
    }

    @Test
    fun `challenge progress distinguishes unique days vs total checkins and group ranking omits inactive ranks`() {
        val today = LocalDate.parse("2026-12-09")
        val ana = GroupMemberItem("grp-1", SocialProfile("u-1", "Ana"), GroupRole.OWNER, "")
        val bruno = GroupMemberItem("grp-1", SocialProfile("u-2", "Bruno"), GroupRole.MEMBER, "")
        val carla = GroupMemberItem("grp-1", SocialProfile("u-3", "Carla"), GroupRole.MEMBER, "")

        val checkins = listOf(
            WorkoutCheckin("c1", "u-1", "2026-12-08", WorkoutCategory.STRENGTH, createdAtIso = "2026-12-08T10:00:00Z"),
            WorkoutCheckin("c2", "u-1", "2026-12-08", WorkoutCategory.CARDIO, createdAtIso = "2026-12-08T18:00:00Z"),
            WorkoutCheckin("c3", "u-2", "2026-12-09", WorkoutCategory.RUNNING, createdAtIso = "2026-12-09T07:00:00Z"),
        )

        val uniqueChallenge = GroupChallenge("ch1", "grp-1", "u-1", "Meta Dias", 4, ChallengeCountMode.UNIQUE_DAYS, "2026-12-01", "2026-12-31")
        val totalChallenge = GroupChallenge("ch2", "grp-1", "u-1", "Meta Total", 4, ChallengeCountMode.TOTAL_CHECKINS, "2026-12-01", "2026-12-31")

        val uniqueProg = WorkoutStreakCalculator.computeChallengeProgress(uniqueChallenge, listOf(ana, bruno, carla), checkins)
        assertEquals(1, uniqueProg.first { it.member.profile.userId == "u-1" }.currentCount)

        val totalProg = WorkoutStreakCalculator.computeChallengeProgress(totalChallenge, listOf(ana, bruno, carla), checkins)
        assertEquals(2, totalProg.first { it.member.profile.userId == "u-1" }.currentCount)

        val ranking = WorkoutStreakCalculator.computeGroupWorkoutRanking(
            members = listOf(ana, bruno, carla),
            groupCheckins = checkins,
            schedulesByUser = emptyMap(),
            overridesByUser = emptyMap(),
            period = RankingPeriod.WEEKLY,
            criterion = WorkoutRankingCriterion.TOTAL_CHECKINS,
            today = today,
        )
        assertEquals(1, ranking[0].rank)
        assertEquals("u-1", ranking[0].member.profile.userId)
        assertEquals(2, ranking[1].rank)
        assertEquals("u-2", ranking[1].member.profile.userId)
        assertNull(ranking[2].rank)
        assertFalse(ranking[2].hasRealData)
    }

    @Test
    fun `resolveWorkoutBadges assigns LIVE, GALLERY, RETROACTIVE and EXIF_OTHER_DAY accurately`() {
        assertEquals(
            listOf(WorkoutBadge.LIVE),
            resolveWorkoutBadges(WorkoutPhotoSource.CAMERA, "2026-12-09", "2026-12-09", null),
        )
        assertEquals(
            listOf(WorkoutBadge.GALLERY, WorkoutBadge.EXIF_OTHER_DAY, WorkoutBadge.RETROACTIVE),
            resolveWorkoutBadges(WorkoutPhotoSource.GALLERY, "2026-12-07", "2026-12-09", "2026-12-05T14:00:00"),
        )
        assertTrue(
            WorkoutBadge.RETROACTIVE in resolveWorkoutBadges(WorkoutPhotoSource.CAMERA, "2026-12-08", "2026-12-09", null),
        )
    }
}
