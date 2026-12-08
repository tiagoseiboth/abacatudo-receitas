package com.abacatudo.receitas.domain.parser

import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus

/** Entrada simplificada do catálogo de alimentos usada no casamento offline de ingredientes. */
data class FoodCatalogEntry(
    val id: Long,
    val name: String,
    val normalizedName: String,
    val householdMeasures: List<HouseholdMeasure>,
)

/** Resultado do casamento e conversão para gramas de um ingrediente analisado. */
data class MatchedIngredientResult(
    val parsed: ParsedIngredientLine,
    val foodId: Long?,
    val foodName: String?,
    val amountInGrams: Double,
    val status: IngredientResolutionStatus,
)

/** Realiza busca por tokens em português e conversão de medidas caseiras para gramas. */
object FoodMatcher {

    private enum class UnitCategory {
        GRAM,
        KILOGRAM,
        MILLILITER,
        LITER,
        COLHER_SOPA,
        COLHER_CHA,
        COLHER_SOBREMESA,
        COLHER_CAFE,
        XICARA,
        UNIDADE,
        OTHER,
    }

    private val STOPWORDS = setOf(
        "de", "da", "do", "das", "dos", "e", "em", "com", "sem",
        "para", "ao", "a", "o", "as", "os", "no", "na", "nos", "nas",
    )

    private val SIZE_MODIFIERS = setOf(
        "medio", "media", "grande", "pequeno", "pequena",
        "picado", "picada", "ralado", "ralada", "fatiado", "fatiada",
    )

    private val NON_SINGULARIZABLE = setOf(
        "arroz", "cuscus", "onibus", "lapis", "milho",
    )

    /** Casa [parsed] contra [catalog] e converte a unidade para gramas quando possível. */
    fun match(
        parsed: ParsedIngredientLine,
        catalog: List<FoodCatalogEntry>,
    ): MatchedIngredientResult {
        val queryNorm = TextNormalizer.normalize(parsed.ingredientName)
        val queryCore = coreTokens(queryNorm)
        if (queryNorm.isEmpty() || queryCore.isEmpty() || catalog.isEmpty()) {
            return unresolvedResult(parsed)
        }
        val queryCoreNoModifiers = queryCore.filterNot { it in SIZE_MODIFIERS }

        var bestEntry: FoodCatalogEntry? = null
        var bestScore = Int.MIN_VALUE

        for (entry in catalog) {
            val score = scoreMatch(queryNorm, queryCore, queryCoreNoModifiers, entry)
            if (score != null && score > bestScore) {
                bestScore = score
                bestEntry = entry
            }
        }

        val matched = bestEntry ?: return unresolvedResult(parsed)
        val grams = convertToGrams(
            quantity = parsed.quantity,
            unit = parsed.unit,
            measures = matched.householdMeasures,
        )

        return MatchedIngredientResult(
            parsed = parsed,
            foodId = matched.id,
            foodName = matched.name,
            amountInGrams = grams,
            status = IngredientResolutionStatus.MATCHED_TACO,
        )
    }

    private fun unresolvedResult(parsed: ParsedIngredientLine): MatchedIngredientResult =
        MatchedIngredientResult(
            parsed = parsed,
            foodId = null,
            foodName = null,
            amountInGrams = 0.0,
            status = IngredientResolutionStatus.UNRESOLVED,
        )

    private fun scoreMatch(
        queryNorm: String,
        queryCore: List<String>,
        queryCoreNoModifiers: List<String>,
        entry: FoodCatalogEntry,
    ): Int? {
        val entryNorm = entry.normalizedName.ifBlank { TextNormalizer.normalize(entry.name) }
        val entryCore = coreTokens(entryNorm)
        if (entryNorm.isEmpty() || entryCore.isEmpty()) return null

        if (queryNorm == entryNorm) {
            return 10_000
        }

        val querySet = queryCore.toSet()
        val entrySet = entryCore.toSet()
        if (querySet == entrySet) {
            return 9_000 - kotlin.math.abs(entryCore.size - queryCore.size)
        }

        if (entryNorm.startsWith("$queryNorm ")) {
            return 8_000 - (entryNorm.length - queryNorm.length)
        }

        if (queryNorm.startsWith("$entryNorm ")) {
            return 7_000 - (queryNorm.length - entryNorm.length)
        }

        if (queryCore.all { it in entrySet }) {
            val firstTokenBonus = if (entryCore.first() == queryCore.first()) 500 else 0
            return 5_000 + firstTokenBonus + queryCore.size * 50 - (entryCore.size - queryCore.size) * 10
        }

        if (queryCoreNoModifiers.isNotEmpty() &&
            queryCoreNoModifiers.size < queryCore.size &&
            queryCoreNoModifiers.all { it in entrySet }
        ) {
            val firstTokenBonus = if (entryCore.first() == queryCoreNoModifiers.first()) 500 else 0
            return 3_500 + firstTokenBonus + queryCoreNoModifiers.size * 50 -
                (entryCore.size - queryCoreNoModifiers.size) * 10
        }

        if (entryCore.all { it in querySet } &&
            (entryCore.size >= 2 || entryCore.first() == queryCore.first())
        ) {
            return 2_000 + entryCore.size * 100 - (queryCore.size - entryCore.size) * 20
        }

        return null
    }

    private fun coreTokens(normalizedText: String): List<String> =
        TextNormalizer.tokenize(normalizedText)
            .filter { it !in STOPWORDS }
            .map(::singularizePtBr)

    private fun singularizePtBr(token: String): String {
        if (token.length <= 3 || token in NON_SINGULARIZABLE) return token
        return when {
            token.length > 4 && token.endsWith("oes") -> token.dropLast(3) + "ao"
            token.length > 4 && token.endsWith("aes") -> token.dropLast(3) + "ao"
            token.length > 4 && token.endsWith("ais") -> token.dropLast(3) + "al"
            token.length > 4 && token.endsWith("eis") -> token.dropLast(3) + "el"
            token.endsWith("ns") -> token.dropLast(2) + "m"
            token.length > 4 && (token.endsWith("res") || token.endsWith("zes")) -> token.dropLast(2)
            token.endsWith("s") && !token.endsWith("ss") && !token.endsWith("us") -> token.dropLast(1)
            else -> token
        }
    }

    private fun convertToGrams(
        quantity: Double,
        unit: String,
        measures: List<HouseholdMeasure>,
    ): Double {
        val safeQty = if (quantity.isFinite() && quantity > 0.0) quantity else 0.0
        if (safeQty == 0.0) return 0.0

        val normalizedUnit = TextNormalizer.normalize(unit)
        val category = classifyUnit(normalizedUnit)

        return when (category) {
            UnitCategory.GRAM -> safeQty
            UnitCategory.KILOGRAM -> safeQty * 1000.0
            UnitCategory.LITER -> safeQty * 1000.0
            UnitCategory.MILLILITER -> {
                findMatchingMeasure(category, normalizedUnit, measures)?.let { it.grams * safeQty }
                    ?: safeQty
            }
            UnitCategory.COLHER_SOPA -> {
                findMatchingMeasure(category, normalizedUnit, measures)?.let { it.grams * safeQty }
                    ?: (15.0 * safeQty)
            }
            UnitCategory.COLHER_CHA -> {
                findMatchingMeasure(category, normalizedUnit, measures)?.let { it.grams * safeQty }
                    ?: (5.0 * safeQty)
            }
            UnitCategory.COLHER_SOBREMESA -> {
                findMatchingMeasure(category, normalizedUnit, measures)?.let { it.grams * safeQty }
                    ?: (10.0 * safeQty)
            }
            UnitCategory.COLHER_CAFE -> {
                findMatchingMeasure(category, normalizedUnit, measures)?.let { it.grams * safeQty }
                    ?: (2.5 * safeQty)
            }
            UnitCategory.XICARA -> {
                findMatchingMeasure(category, normalizedUnit, measures)?.let { it.grams * safeQty }
                    ?: (160.0 * safeQty)
            }
            UnitCategory.UNIDADE -> {
                findMatchingMeasure(category, normalizedUnit, measures)?.let { it.grams * safeQty }
                    ?: (80.0 * safeQty)
            }
            UnitCategory.OTHER -> {
                findMatchingMeasure(category, normalizedUnit, measures)?.let { it.grams * safeQty }
                    ?: 0.0
            }
        }
    }

    private fun classifyUnit(normalizedUnit: String): UnitCategory {
        val clean = normalizedUnit.trimEnd('.')
        return when {
            clean in setOf("g", "gr", "grama", "gramas") -> UnitCategory.GRAM
            clean in setOf("kg", "quilo", "quilos", "kilograma", "kilogramas") -> UnitCategory.KILOGRAM
            clean in setOf("ml", "mililitro", "mililitros") -> UnitCategory.MILLILITER
            clean in setOf("l", "litro", "litros") -> UnitCategory.LITER
            clean == "cs" || (clean.contains("colher") && clean.contains("sopa")) -> UnitCategory.COLHER_SOPA
            clean == "cc" || (clean.contains("colher") && clean.contains("cha")) -> UnitCategory.COLHER_CHA
            clean.contains("colher") && clean.contains("sobremesa") -> UnitCategory.COLHER_SOBREMESA
            clean.contains("colher") && clean.contains("cafe") -> UnitCategory.COLHER_CAFE
            clean.startsWith("xic") -> UnitCategory.XICARA
            clean.isEmpty() || clean in setOf("un", "unid", "unidade", "unidades") -> UnitCategory.UNIDADE
            else -> UnitCategory.OTHER
        }
    }

    private fun findMatchingMeasure(
        unitCategory: UnitCategory,
        normalizedUnit: String,
        measures: List<HouseholdMeasure>,
    ): HouseholdMeasure? {
        if (measures.isEmpty()) return null

        if (unitCategory != UnitCategory.OTHER) {
            val categoryMatch = measures.firstOrNull { measure ->
                classifyUnit(TextNormalizer.normalize(measure.name)) == unitCategory
            }
            if (categoryMatch != null) return categoryMatch
        }

        if (normalizedUnit.isBlank()) return null
        val unitTokens = TextNormalizer.tokenize(normalizedUnit).map(::singularizePtBr).toSet()
        return measures.firstOrNull { measure ->
            val measureTokens = TextNormalizer.tokenize(measure.name).map(::singularizePtBr).toSet()
            unitTokens.isNotEmpty() && unitTokens.all { it in measureTokens }
        }
    }
}
