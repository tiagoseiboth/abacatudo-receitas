package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.testutil.InMemoryWaterLogDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterRepositoryTest {

    @Test
    fun `addWater accumulates daily total and undoLastWater removes only most recent entry for date`() = runTest {
        val dao = InMemoryWaterLogDao()
        val repo = WaterRepository(dao)

        repo.addWater(date = "2026-12-07", amountMl = 200, loggedAt = 100L)
        repo.addWater(date = "2026-12-07", amountMl = 300, loggedAt = 200L)
        repo.addWater(date = "2026-12-07", amountMl = 500, loggedAt = 300L)
        repo.addWater(date = "2026-12-06", amountMl = 400, loggedAt = 150L)

        assertEquals(1000, repo.observeTotalForDate("2026-12-07").first())
        assertEquals(400, repo.observeTotalForDate("2026-12-06").first())

        val removed = repo.undoLastWater("2026-12-07")
        assertTrue(removed)
        assertEquals(500, repo.observeTotalForDate("2026-12-07").first())
        assertEquals(400, repo.observeTotalForDate("2026-12-06").first())

        val rangeTotals = repo.observeDailyTotalsForRange("2026-12-06", "2026-12-07").first()
        assertEquals(mapOf("2026-12-06" to 400, "2026-12-07" to 500), rangeTotals)

        assertFalse(repo.undoLastWater("2026-12-01"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `addWater rejects non-positive amount`() = runTest {
        val repo = WaterRepository(InMemoryWaterLogDao())
        repo.addWater(date = "2026-12-07", amountMl = 0)
    }
}
