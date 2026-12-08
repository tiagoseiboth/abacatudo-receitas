package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.dao.UserProfileDao
import com.abacatudo.receitas.data.local.entity.UserProfileEntity
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.testutil.InMemoryBodyMetricDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyMetricsRepositoryTest {

    private class FakeUserProfileDao(initial: UserProfileEntity?) : UserProfileDao {
        private val flow = MutableStateFlow(initial)
        override fun observeProfile(): Flow<UserProfileEntity?> = flow
        override suspend fun getProfile(): UserProfileEntity? = flow.value
        override suspend fun upsert(profile: UserProfileEntity) { flow.value = profile }
    }

    @Test
    fun `recordMetric saves weight and optional body fat and updates profile weight only for latest date`() = runTest {
        val metricDao = InMemoryBodyMetricDao()
        val profileDao = FakeUserProfileDao(
            UserProfileEntity(
                sex = BiologicalSex.FEMALE,
                age = 29,
                heightCm = 165,
                weightKg = 72.0,
                activityLevel = ActivityLevel.LIGHT,
                goalPace = GoalPace.MODERATE_500,
                useAutoGoal = true,
                calorieGoal = 1650,
                proteinGoalG = 124,
                carbsGoalG = 165,
                fatGoalG = 55,
                onboardingCompleted = true,
            ),
        )
        val repo = BodyMetricsRepository(metricDao, profileDao)

        val firstRes = repo.recordMetric("2026-12-07", weightKg = 70.5, bodyFatPercent = 28.4, updatedAt = 100L)
        assertEquals(72.0, firstRes.previousProfileWeightKg!!, 0.01)
        assertTrue(firstRes.updatedProfileWeight)
        assertEquals(70.5, profileDao.getProfile()!!.weightKg, 0.01)
        assertEquals(1650, profileDao.getProfile()!!.calorieGoal)

        // Sobrescreve mesma data sem gordura
        repo.recordMetric("2026-12-07", weightKg = 70.2, bodyFatPercent = null, updatedAt = 200L)
        assertEquals(1, repo.observeAllDesc().first().size)
        assertNull(repo.observeAllDesc().first().first().bodyFatPercent)

        // Registro retroativo não altera peso atual do perfil
        val retroactive = repo.recordMetric("2026-12-01", weightKg = 73.0, bodyFatPercent = 29.5, updatedAt = 300L)
        assertFalse(retroactive.updatedProfileWeight)
        assertEquals(70.2, profileDao.getProfile()!!.weightKg, 0.01)

        repo.deleteMetric("2026-12-01")
        assertEquals(1, repo.observeAllDesc().first().size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `recordMetric rejects out of range body fat percent`() = runTest {
        val repo = BodyMetricsRepository(InMemoryBodyMetricDao(), FakeUserProfileDao(null))
        repo.recordMetric("2026-12-07", weightKg = 70.0, bodyFatPercent = 85.0)
    }
}
