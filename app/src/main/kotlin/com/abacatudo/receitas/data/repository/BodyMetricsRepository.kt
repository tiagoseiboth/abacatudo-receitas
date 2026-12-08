package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.dao.BodyMetricDao
import com.abacatudo.receitas.data.local.dao.UserProfileDao
import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import kotlinx.coroutines.flow.Flow

/** Resultado de gravação de métrica corporal, informando peso anterior do perfil para política de recálculo. */
data class RecordBodyMetricResult(
    val saved: BodyMetricEntity,
    val previousProfileWeightKg: Double?,
    val updatedProfileWeight: Boolean,
)

/** Repositório de histórico diário de peso e taxa de gordura corporal. */
class BodyMetricsRepository(
    private val bodyMetricDao: BodyMetricDao,
    private val userProfileDao: UserProfileDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
    private val onDateDataChanged: (suspend (String) -> Unit)? = null,
) {
    fun observeAllDesc(): Flow<List<BodyMetricEntity>> = bodyMetricDao.observeAllDesc()

    fun observeRange(startDate: String, endDate: String): Flow<List<BodyMetricEntity>> =
        bodyMetricDao.observeByDateRange(startDate, endDate)

    suspend fun getLatest(): BodyMetricEntity? = bodyMetricDao.getLatest()

    suspend fun recordMetric(
        date: String,
        weightKg: Double,
        bodyFatPercent: Double? = null,
        updatedAt: Long = System.currentTimeMillis(),
    ): RecordBodyMetricResult {
        require(weightKg.isFinite() && weightKg in 20.0..400.0) {
            "Informe um peso válido entre 20 kg e 400 kg."
        }
        if (bodyFatPercent != null) {
            require(bodyFatPercent.isFinite() && bodyFatPercent in 1.0..75.0) {
                "Informe uma taxa de gordura corporal válida entre 1% e 75%."
            }
        }

        val entity = BodyMetricEntity(
            date = date,
            weightKg = weightKg,
            bodyFatPercent = bodyFatPercent,
            updatedAt = updatedAt,
        )

        var previousProfileWeight: Double? = null
        var updatedProfileWeight = false

        runInTransaction {
            val latestBefore = bodyMetricDao.getLatest()
            val currentProfile = userProfileDao.getProfile()
            previousProfileWeight = currentProfile?.weightKg

            bodyMetricDao.upsert(entity)

            if (currentProfile != null && (latestBefore == null || date >= latestBefore.date)) {
                userProfileDao.upsert(currentProfile.copy(weightKg = weightKg))
                updatedProfileWeight = true
            }
        }

        runCatching { onDateDataChanged?.invoke(date) }

        return RecordBodyMetricResult(
            saved = entity,
            previousProfileWeightKg = previousProfileWeight,
            updatedProfileWeight = updatedProfileWeight,
        )
    }

    suspend fun deleteMetric(date: String) {
        bodyMetricDao.deleteByDate(date)
        runCatching { onDateDataChanged?.invoke(date) }
    }
}
