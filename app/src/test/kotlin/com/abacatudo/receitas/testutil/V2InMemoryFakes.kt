package com.abacatudo.receitas.testutil

import com.abacatudo.receitas.data.local.dao.BodyMetricDao
import com.abacatudo.receitas.data.local.dao.MealTemplateDao
import com.abacatudo.receitas.data.local.dao.MealTemplateWithItems
import com.abacatudo.receitas.data.local.dao.WaterLogDao
import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.data.local.entity.MealTemplateEntity
import com.abacatudo.receitas.data.local.entity.MealTemplateItemEntity
import com.abacatudo.receitas.data.local.entity.WaterLogEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class InMemoryWaterLogDao : WaterLogDao {
    private var nextId = 1L
    private val entries = MutableStateFlow<List<WaterLogEntity>>(emptyList())

    override fun observeByDate(date: String): Flow<List<WaterLogEntity>> =
        entries.map { list -> list.filter { it.date == date }.sortedWith(compareBy({ it.loggedAt }, { it.id })) }

    override fun observeByDateRange(startDate: String, endDate: String): Flow<List<WaterLogEntity>> =
        entries.map { list ->
            list.filter { it.date in startDate..endDate }
                .sortedWith(compareByDescending<WaterLogEntity> { it.date }.thenBy { it.loggedAt })
        }

    override suspend fun getLatestForDate(date: String): WaterLogEntity? =
        entries.value.filter { it.date == date }
            .sortedWith(compareByDescending<WaterLogEntity> { it.loggedAt }.thenByDescending { it.id })
            .firstOrNull()

    override suspend fun insert(entry: WaterLogEntity): Long {
        val assigned = if (entry.id == 0L) nextId++ else entry.id
        entries.value = entries.value + entry.copy(id = assigned)
        return assigned
    }

    override suspend fun deleteById(id: Long) {
        entries.value = entries.value.filterNot { it.id == id }
    }
}

class InMemoryBodyMetricDao : BodyMetricDao {
    private val items = MutableStateFlow<List<BodyMetricEntity>>(emptyList())

    override fun observeAllDesc(): Flow<List<BodyMetricEntity>> =
        items.map { list -> list.sortedByDescending { it.date } }

    override fun observeByDateRange(startDate: String, endDate: String): Flow<List<BodyMetricEntity>> =
        items.map { list -> list.filter { it.date in startDate..endDate }.sortedBy { it.date } }

    override suspend fun getLatest(): BodyMetricEntity? =
        items.value.maxByOrNull { it.date }

    override suspend fun getByDate(date: String): BodyMetricEntity? =
        items.value.firstOrNull { it.date == date }

    override suspend fun count(): Int = items.value.size

    override suspend fun upsert(metric: BodyMetricEntity) {
        items.value = (items.value.filterNot { it.date == metric.date } + metric).sortedByDescending { it.date }
    }

    override suspend fun deleteByDate(date: String) {
        items.value = items.value.filterNot { it.date == date }
    }
}

class InMemoryMealTemplateDao : MealTemplateDao {
    private var nextTemplateId = 1L
    private var nextItemId = 1L
    private val templates = MutableStateFlow<List<MealTemplateEntity>>(emptyList())
    private val items = MutableStateFlow<List<MealTemplateItemEntity>>(emptyList())

    override fun observeAllWithItems(): Flow<List<MealTemplateWithItems>> =
        combine(templates, items) { tList, iList ->
            tList.sortedWith(compareByDescending<MealTemplateEntity> { it.createdAt }.thenByDescending { it.id })
                .map { t -> MealTemplateWithItems(t, iList.filter { it.templateId == t.id }) }
        }

    override suspend fun getByIdWithItems(id: Long): MealTemplateWithItems? {
        val template = templates.value.firstOrNull { it.id == id } ?: return null
        return MealTemplateWithItems(template, items.value.filter { it.templateId == id })
    }

    override suspend fun insertTemplate(template: MealTemplateEntity): Long {
        val assigned = if (template.id == 0L) nextTemplateId++ else template.id
        templates.value = templates.value.filterNot { it.id == assigned } + template.copy(id = assigned)
        return assigned
    }

    override suspend fun insertItems(items: List<MealTemplateItemEntity>) {
        val assigned = items.map { item ->
            val id = if (item.id == 0L) nextItemId++ else item.id
            item.copy(id = id)
        }
        this.items.value = this.items.value + assigned
    }

    override suspend fun deleteTemplateById(id: Long) {
        templates.value = templates.value.filterNot { it.id == id }
        items.value = items.value.filterNot { it.templateId == id }
    }
}
