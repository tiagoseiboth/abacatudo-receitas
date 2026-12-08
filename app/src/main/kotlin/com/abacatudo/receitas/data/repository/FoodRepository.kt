package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.domain.parser.FoodCatalogEntry
import com.abacatudo.receitas.domain.parser.TextNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Repositório do catálogo TACO e alimentos personalizados/escaneados do usuário. */
class FoodRepository(
    private val foodItemDao: FoodItemDao,
    private val json: Json,
) {
    fun observeAllFoods(): Flow<List<FoodItemEntity>> = foodItemDao.observeAll()

    fun searchFoods(
        query: String,
        proteinType: ProteinType? = null,
    ): Flow<List<FoodItemEntity>> {
        return foodItemDao.observeAll().map { foods ->
            foods.filter { food ->
                val matchesQuery = matchesSearchQuery(food, query)
                val matchesProtein = proteinType == null || food.proteinType == proteinType.name
                matchesQuery && matchesProtein
            }
        }
    }

    suspend fun getAllFoods(): List<FoodItemEntity> = foodItemDao.getAll()

    suspend fun getAllCatalogEntries(): List<FoodCatalogEntry> =
        foodItemDao.getAll().map { entity ->
            FoodCatalogEntry(
                id = entity.id,
                name = entity.name,
                normalizedName = entity.normalizedName,
                householdMeasures = decodeMeasures(entity.householdMeasuresJson),
            )
        }

    suspend fun getById(id: Long): FoodItemEntity? = foodItemDao.getById(id)

    suspend fun findByBarcode(rawBarcode: String?): FoodItemEntity? {
        val clean = normalizeBarcode(rawBarcode) ?: return null
        return foodItemDao.getByBarcode(clean)
    }

    fun decodeMeasures(measuresJson: String): List<HouseholdMeasure> =
        runCatching { json.decodeFromString<List<HouseholdMeasure>>(measuresJson) }
            .getOrDefault(emptyList())

    fun encodeMeasures(measures: List<HouseholdMeasure>): String =
        json.encodeToString(measures)

    suspend fun createCustomFood(
        name: String,
        kcalPer100g: Double,
        proteinPer100g: Double,
        carbsPer100g: Double,
        fatPer100g: Double,
        fiberPer100g: Double,
        householdMeasures: List<HouseholdMeasure> = emptyList(),
        category: String = "Personalizados",
        proteinType: ProteinType? = null,
        barcode: String? = null,
        brand: String? = null,
        createdAt: Long = System.currentTimeMillis(),
    ): Long {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "O nome do alimento não pode ficar em branco." }
        return foodItemDao.insert(
            FoodItemEntity(
                name = cleanName,
                normalizedName = TextNormalizer.normalize(cleanName),
                kcalPer100g = kcalPer100g.coerceAtLeast(0.0),
                proteinPer100g = proteinPer100g.coerceAtLeast(0.0),
                carbsPer100g = carbsPer100g.coerceAtLeast(0.0),
                fatPer100g = fatPer100g.coerceAtLeast(0.0),
                fiberPer100g = fiberPer100g.coerceAtLeast(0.0),
                householdMeasuresJson = json.encodeToString(householdMeasures),
                isCustom = true,
                createdAt = createdAt,
                category = category.trim(),
                proteinType = proteinType?.name,
                barcode = normalizeBarcode(barcode),
                brand = brand?.trim()?.takeIf { it.isNotEmpty() },
            ),
        )
    }

    suspend fun updateFood(food: FoodItemEntity) {
        val cleanName = food.name.trim()
        foodItemDao.update(
            food.copy(
                name = cleanName,
                normalizedName = TextNormalizer.normalize(cleanName),
                barcode = normalizeBarcode(food.barcode),
                brand = food.brand?.trim()?.takeIf { it.isNotEmpty() },
            ),
        )
    }

    suspend fun deleteFood(id: Long) {
        foodItemDao.deleteById(id)
    }

    companion object {
        private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")

        fun normalizeBarcode(raw: String?): String? =
            raw?.trim()?.replace("-", "")?.replace(" ", "")?.takeIf { it.isNotEmpty() }

        fun matchesSearchQuery(food: FoodItemEntity, query: String): Boolean {
            val tokens = TextNormalizer.tokenize(query)
            if (tokens.isEmpty()) return true
            val normName = food.normalizedName.ifBlank { TextNormalizer.normalize(food.name) }
            val normBrand = food.brand?.let { TextNormalizer.normalize(it) }.orEmpty()
            val normCategory = TextNormalizer.normalize(food.category)
            val normBarcode = food.barcode?.let { normalizeBarcode(it) }.orEmpty()
            val searchable = "$normName $normBrand $normCategory $normBarcode"
            val compactSearchable = searchable.replace(NON_ALNUM_REGEX, "")
            return tokens.all { token -> token in searchable || token in compactSearchable }
        }
    }
}
