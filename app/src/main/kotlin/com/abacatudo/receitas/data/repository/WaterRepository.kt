package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.dao.WaterLogDao
import com.abacatudo.receitas.data.local.entity.WaterLogEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Repositório de hidratação diária. */
class WaterRepository(
    private val waterLogDao: WaterLogDao,
    private val onDateDataChanged: (suspend (String) -> Unit)? = null,
) {
    fun observeLogsForDate(date: String): Flow<List<WaterLogEntity>> =
        waterLogDao.observeByDate(date)

    fun observeTotalForDate(date: String): Flow<Int> =
        waterLogDao.observeByDate(date).map { logs -> logs.sumOf { it.amountMl } }

    fun observeDailyTotalsForRange(startDate: String, endDate: String): Flow<Map<String, Int>> =
        waterLogDao.observeByDateRange(startDate, endDate).map { logs ->
            logs.groupBy { it.date }.mapValues { (_, list) -> list.sumOf { it.amountMl } }
        }

    suspend fun addWater(
        date: String,
        amountMl: Int,
        loggedAt: Long = System.currentTimeMillis(),
    ): WaterLogEntity {
        require(amountMl in 1..5000) { "A quantidade de água deve ficar entre 1 e 5000 ml." }
        val entity = WaterLogEntity(
            date = date,
            amountMl = amountMl,
            loggedAt = loggedAt,
        )
        val insertedId = waterLogDao.insert(entity)
        runCatching { onDateDataChanged?.invoke(date) }
        return entity.copy(id = insertedId)
    }

    suspend fun undoLastWater(date: String): Boolean {
        val latest = waterLogDao.getLatestForDate(date) ?: return false
        waterLogDao.deleteById(latest.id)
        runCatching { onDateDataChanged?.invoke(date) }
        return true
    }
}
