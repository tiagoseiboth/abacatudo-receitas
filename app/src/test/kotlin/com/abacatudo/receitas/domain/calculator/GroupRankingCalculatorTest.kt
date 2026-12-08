package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.domain.model.GroupMemberItem
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.RankingCriterion
import com.abacatudo.receitas.domain.model.RankingPeriod
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SocialProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GroupRankingCalculatorTest {

    private val today = LocalDate.of(2026, 12, 8)

    private fun member(id: String, name: String, role: GroupRole = GroupRole.MEMBER) =
        GroupMemberItem(
            groupId = "g1",
            profile = SocialProfile(userId = id, displayName = name),
            role = role,
            joinedAtIso = "2026-12-01T10:00:00Z",
        )

    private fun res(
        userId: String,
        date: LocalDate,
        adherence: Double,
        met: Int,
        eval: Int = 3,
        entries: Int = 3,
        water: Int = 2000,
    ) = SharedDailyResult(
        userId = userId,
        resultDate = date.toString(),
        mealEntryCount = entries,
        waterConsumedMl = water,
        adherencePercent = adherence,
        goalsMetCount = met,
        goalsEvaluatedCount = eval,
        updatedAtEpochMs = 10_000L,
    )

    @Test
    fun `places members without real data last with null rank and computes collective stats`() {
        val members = listOf(
            member("u1", "Ana", GroupRole.OWNER),
            member("u2", "Bruno"),
            member("u3", "Carla"),
        )
        val results = listOf(
            res("u2", today, 100.0, 3, water = 2500),
            res("u2", today.minusDays(1), 100.0, 3, water = 2500),
            res("u1", today, 66.7, 2, water = 1800),
        )

        val (rows, stats) = GroupRankingCalculator.calculateRanking(
            members = members,
            results = results,
            period = RankingPeriod.WEEKLY,
            criterion = RankingCriterion.BEST_RESULT,
            today = today,
        )

        assertEquals("u2", rows[0].member.profile.userId)
        assertEquals(1, rows[0].rank)
        assertEquals(2, rows[0].bestStreakDays)

        assertEquals("u1", rows[1].member.profile.userId)
        assertEquals(2, rows[1].rank)

        assertEquals("u3", rows[2].member.profile.userId)
        assertFalse(rows[2].hasRealData)
        assertNull(rows[2].rank)

        assertEquals(2, stats.activeMembersCount)
        assertEquals(3, stats.totalMembersCount)
        assertEquals(3, stats.totalLoggedDays)
        assertEquals(8, stats.totalGoalsMet)
        assertEquals(6800, stats.totalWaterMl)
    }

    @Test
    fun `evolution criterion compares current period against prior period without inventing data`() {
        val members = listOf(member("u1", "Ana"), member("u2", "Bruno"))
        val results = listOf(
            // Ana improved from 33.3% last week to 100% this week (+66.7)
            res("u1", today.minusDays(8), 33.3, 1),
            res("u1", today, 100.0, 3),
            // Bruno dropped from 100% last week to 66.7% this week (-33.3)
            res("u2", today.minusDays(8), 100.0, 3),
            res("u2", today, 66.7, 2),
        )

        val (rows, _) = GroupRankingCalculator.calculateRanking(
            members = members,
            results = results,
            period = RankingPeriod.WEEKLY,
            criterion = RankingCriterion.EVOLUTION,
            today = today,
        )

        assertEquals("u1", rows[0].member.profile.userId)
        assertTrue(rows[0].evolutionDeltaPercent!! > 60.0)
        assertEquals("u2", rows[1].member.profile.userId)
        assertTrue(rows[1].evolutionDeltaPercent!! < -30.0)
    }

    @Test
    fun `record count and daily filters respect selected boundaries`() {
        val members = listOf(member("u1", "Ana"), member("u2", "Bruno"))
        val results = listOf(
            res("u1", today.minusDays(2), 100.0, 3, entries = 4),
            res("u1", today.minusDays(1), 100.0, 3, entries = 4),
            res("u2", today, 100.0, 3, entries = 5),
        )

        val (dailyRows, _) = GroupRankingCalculator.calculateRanking(
            members = members,
            results = results,
            period = RankingPeriod.DAILY,
            criterion = RankingCriterion.RECORD_COUNT,
            today = today,
        )
        assertEquals("u2", dailyRows[0].member.profile.userId)
        assertEquals(1, dailyRows[0].rank)
        assertNull(dailyRows[1].rank) // Ana had no records today

        val (weeklyRows, _) = GroupRankingCalculator.calculateRanking(
            members = members,
            results = results,
            period = RankingPeriod.WEEKLY,
            criterion = RankingCriterion.RECORD_COUNT,
            today = today,
        )
        assertEquals("u1", weeklyRows[0].member.profile.userId)
        assertEquals(2, weeklyRows[0].loggedDaysCount)
    }
}
