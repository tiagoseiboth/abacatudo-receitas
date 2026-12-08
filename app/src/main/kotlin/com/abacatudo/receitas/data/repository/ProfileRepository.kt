package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.dao.GoalHistoryDao
import com.abacatudo.receitas.data.local.dao.UserProfileDao
import com.abacatudo.receitas.data.local.entity.GoalHistoryEntity
import com.abacatudo.receitas.data.local.entity.UserProfileEntity
import com.abacatudo.receitas.domain.calculator.GoalCalculator
import com.abacatudo.receitas.domain.calculator.GoalHistoryResolver
import com.abacatudo.receitas.domain.calculator.GoalHistorySnapshot
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.GoalPace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** Repositório responsável pelo perfil do usuário e preservação histórica de metas diárias. */
class ProfileRepository(
    private val userProfileDao: UserProfileDao,
    private val goalHistoryDao: GoalHistoryDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
    private val onDateDataChanged: (suspend (String) -> Unit)? = null,
) {
    fun observeProfile(): Flow<UserProfileEntity?> = userProfileDao.observeProfile()

    suspend fun getProfile(): UserProfileEntity? = userProfileDao.getProfile()

    fun observeGoalHistory(): Flow<List<GoalHistorySnapshot>> =
        goalHistoryDao.observeAll().map { entries -> entries.map { it.toSnapshot() } }

    fun observeGoalForDate(date: String): Flow<DailyGoal?> =
        combine(observeProfile(), observeGoalHistory()) { profile, history ->
            profile?.let {
                GoalHistoryResolver.resolveGoalForDate(
                    date = date,
                    history = history,
                    fallbackCurrent = it.toDailyGoal(),
                )
            }
        }

    suspend fun resolveGoalForDate(date: String): DailyGoal? {
        val profile = userProfileDao.getProfile() ?: return null
        val history = goalHistoryDao.getAll().map { it.toSnapshot() }
        return GoalHistoryResolver.resolveGoalForDate(
            date = date,
            history = history,
            fallbackCurrent = profile.toDailyGoal(),
        )
    }

    suspend fun saveProfile(
        profile: UserProfileEntity,
        effectiveDate: String = LocalDate.now().toString(),
    ) {
        val normalizedProfile = profile.copy(id = 1)
        runInTransaction {
            val previousProfile = userProfileDao.getProfile()
            if (previousProfile != null && goalHistoryDao.getAll().isEmpty()) {
                goalHistoryDao.upsert(
                    GoalHistoryEntity(
                        effectiveDate = INITIAL_FALLBACK_DATE,
                        calorieGoal = previousProfile.calorieGoal,
                        proteinGoalG = previousProfile.proteinGoalG,
                        carbsGoalG = previousProfile.carbsGoalG,
                        fatGoalG = previousProfile.fatGoalG,
                    ),
                )
            }
            userProfileDao.upsert(normalizedProfile)
            goalHistoryDao.upsert(
                GoalHistoryEntity(
                    effectiveDate = effectiveDate,
                    calorieGoal = normalizedProfile.calorieGoal,
                    proteinGoalG = normalizedProfile.proteinGoalG,
                    carbsGoalG = normalizedProfile.carbsGoalG,
                    fatGoalG = normalizedProfile.fatGoalG,
                ),
            )
        }
        runCatching { onDateDataChanged?.invoke(effectiveDate) }
    }

    fun calculateAutoGoal(
        sex: BiologicalSex,
        age: Int,
        heightCm: Int,
        weightKg: Double,
        activityLevel: ActivityLevel,
        goalPace: GoalPace,
    ): DailyGoal = GoalCalculator.calculate(
        sex = sex,
        age = age,
        heightCm = heightCm,
        weightKg = weightKg,
        activityLevel = activityLevel,
        goalPace = goalPace,
    )

    private fun UserProfileEntity.toDailyGoal(): DailyGoal = DailyGoal(
        calorieGoal = calorieGoal,
        proteinGoalG = proteinGoalG,
        carbsGoalG = carbsGoalG,
        fatGoalG = fatGoalG,
    )

    private fun GoalHistoryEntity.toSnapshot(): GoalHistorySnapshot = GoalHistorySnapshot(
        effectiveDate = effectiveDate,
        goal = DailyGoal(
            calorieGoal = calorieGoal,
            proteinGoalG = proteinGoalG,
            carbsGoalG = carbsGoalG,
            fatGoalG = fatGoalG,
        ),
    )

    private companion object {
        const val INITIAL_FALLBACK_DATE = "1970-01-01"
    }
}
