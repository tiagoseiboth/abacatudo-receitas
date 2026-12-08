package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.dao.MealTemplateDao
import com.abacatudo.receitas.data.local.dao.MealTemplateWithItems
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.data.local.entity.MealTemplateEntity
import com.abacatudo.receitas.data.local.entity.MealTemplateItemEntity
import com.abacatudo.receitas.domain.model.MealType
import kotlinx.coroutines.flow.Flow

/** Repositório de modelos de refeições padrão / combos reutilizáveis no diário. */
class MealTemplateRepository(
    private val mealTemplateDao: MealTemplateDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
) {
    fun observeTemplates(): Flow<List<MealTemplateWithItems>> =
        mealTemplateDao.observeAllWithItems()

    suspend fun getTemplate(id: Long): MealTemplateWithItems? =
        mealTemplateDao.getByIdWithItems(id)

    suspend fun saveFromEntries(
        name: String,
        defaultMealType: MealType?,
        entries: List<MealLogEntryEntity>,
        createdAt: Long = System.currentTimeMillis(),
    ): Long {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Informe um nome para a refeição padrão." }
        require(entries.isNotEmpty()) { "Não há itens nesta refeição para salvar como padrão." }

        var templateId = 0L
        runInTransaction {
            templateId = mealTemplateDao.insertTemplate(
                MealTemplateEntity(
                    name = cleanName,
                    defaultMealType = defaultMealType,
                    createdAt = createdAt,
                ),
            )
            val templateItems = entries.map { entry ->
                MealTemplateItemEntity(
                    templateId = templateId,
                    entryType = entry.entryType,
                    recipeId = entry.recipeId,
                    foodItemId = entry.foodItemId,
                    titleSnapshot = entry.titleSnapshot,
                    servings = entry.servingsConsumed,
                    amountInGrams = entry.amountInGrams,
                    displayUnit = entry.displayUnit,
                    displayQuantity = entry.displayQuantity,
                    kcalSnapshot = entry.kcalConsumed,
                    proteinSnapshotG = entry.proteinConsumedG,
                    carbsSnapshotG = entry.carbsConsumedG,
                    fatSnapshotG = entry.fatConsumedG,
                    fiberSnapshotG = entry.fiberConsumedG,
                )
            }
            mealTemplateDao.insertItems(templateItems)
        }
        return templateId
    }

    suspend fun deleteTemplate(id: Long) {
        mealTemplateDao.deleteTemplateById(id)
    }
}
