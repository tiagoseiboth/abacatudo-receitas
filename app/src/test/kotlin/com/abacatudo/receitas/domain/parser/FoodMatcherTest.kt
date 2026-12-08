package com.abacatudo.receitas.domain.parser

import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FoodMatcherTest {

    private val sampleCatalog = listOf(
        FoodCatalogEntry(
            id = 1L,
            name = "Aveia, flocos, crua",
            normalizedName = "aveia flocos crua",
            householdMeasures = listOf(HouseholdMeasure("xícara", 90.0)),
        ),
        FoodCatalogEntry(
            id = 2L,
            name = "Azeite de oliva",
            normalizedName = "azeite de oliva",
            householdMeasures = emptyList(),
        ),
        FoodCatalogEntry(
            id = 3L,
            name = "Ovo de galinha inteiro",
            normalizedName = "ovo de galinha inteiro",
            householdMeasures = listOf(HouseholdMeasure("unidade", 50.0)),
        ),
        FoodCatalogEntry(
            id = 4L,
            name = "Clara de ovo",
            normalizedName = "clara de ovo",
            householdMeasures = listOf(HouseholdMeasure("unidade", 33.0)),
        ),
        FoodCatalogEntry(
            id = 5L,
            name = "Arroz, branco, cozido",
            normalizedName = "arroz branco cozido",
            householdMeasures = emptyList(),
        ),
        FoodCatalogEntry(
            id = 6L,
            name = "Farinha de arroz",
            normalizedName = "farinha de arroz",
            householdMeasures = emptyList(),
        ),
        FoodCatalogEntry(
            id = 7L,
            name = "Frango, peito, sem pele, grelhado",
            normalizedName = "frango peito sem pele grelhado",
            householdMeasures = emptyList(),
        ),
        FoodCatalogEntry(
            id = 8L,
            name = "Frango, coxa, assada",
            normalizedName = "frango coxa assada",
            householdMeasures = emptyList(),
        ),
        FoodCatalogEntry(
            id = 9L,
            name = "Canela em pó",
            normalizedName = "canela em po",
            householdMeasures = emptyList(),
        ),
        FoodCatalogEntry(
            id = 10L,
            name = "Café em pó",
            normalizedName = "cafe em po",
            householdMeasures = emptyList(),
        ),
    )

    @Test
    fun `matches accent-insensitive compound tokens and uses food household measures`() {
        val parsed = ParsedIngredientLine(
            rawLine = "1/2 xícara de aveia em flocos",
            quantity = 0.5,
            unit = "xícara",
            ingredientName = "aveia em flocos",
        )

        val result = FoodMatcher.match(parsed, sampleCatalog)

        assertEquals(IngredientResolutionStatus.MATCHED_TACO, result.status)
        assertEquals(1L, result.foodId)
        assertEquals("Aveia, flocos, crua", result.foodName)
        assertEquals(45.0, result.amountInGrams, 0.001)
    }

    @Test
    fun `applies standard household measure fallbacks when food has no custom measures`() {
        val azeite = ParsedIngredientLine("1,5 colher de sopa de azeite de oliva", 1.5, "colher de sopa", "azeite de oliva")
        val azeiteResult = FoodMatcher.match(azeite, sampleCatalog)
        assertEquals(2L, azeiteResult.foodId)
        assertEquals(22.5, azeiteResult.amountInGrams, 0.001)

        val canela = ParsedIngredientLine("2 colheres de chá de canela em pó", 2.0, "colher de chá", "canela em pó")
        val canelaResult = FoodMatcher.match(canela, sampleCatalog)
        assertEquals(9L, canelaResult.foodId)
        assertEquals(10.0, canelaResult.amountInGrams, 0.001)

        val arroz = ParsedIngredientLine("1 1/2 xícara de arroz", 1.5, "xícara", "arroz")
        val arrozResult = FoodMatcher.match(arroz, sampleCatalog)
        assertEquals(5L, arrozResult.foodId)
        assertEquals(240.0, arrozResult.amountInGrams, 0.001)

        val catalogWithoutEggMeasure = sampleCatalog.map {
            if (it.id == 3L) it.copy(householdMeasures = emptyList()) else it
        }
        val ovos = ParsedIngredientLine("2 ovos médios", 2.0, "unid", "ovos médios")
        val ovosFallbackResult = FoodMatcher.match(ovos, catalogWithoutEggMeasure)
        assertEquals(3L, ovosFallbackResult.foodId)
        assertEquals(160.0, ovosFallbackResult.amountInGrams, 0.001)
    }

    @Test
    fun `matches pluralized ingredients with size modifiers to food household measure`() {
        val ovos = ParsedIngredientLine("2 ovos médios", 2.0, "unid", "ovos médios")

        val result = FoodMatcher.match(ovos, sampleCatalog)

        assertEquals(IngredientResolutionStatus.MATCHED_TACO, result.status)
        assertEquals(3L, result.foodId)
        assertEquals(100.0, result.amountInGrams, 0.001)
    }

    @Test
    fun `uses direct grams or kilograms without household measure conversion`() {
        val frango = ParsedIngredientLine(
            rawLine = "Peito de frango grelhado — 300 g",
            quantity = 300.0,
            unit = "g",
            ingredientName = "Peito de frango grelhado",
        )
        val frangoResult = FoodMatcher.match(frango, sampleCatalog)
        assertEquals(IngredientResolutionStatus.MATCHED_TACO, frangoResult.status)
        assertEquals(7L, frangoResult.foodId)
        assertEquals(300.0, frangoResult.amountInGrams, 0.001)

        val arrozKg = ParsedIngredientLine("1,5 kg de arroz", 1.5, "kg", "arroz")
        val arrozKgResult = FoodMatcher.match(arrozKg, sampleCatalog)
        assertEquals(5L, arrozKgResult.foodId)
        assertEquals(1500.0, arrozKgResult.amountInGrams, 0.001)
    }

    @Test
    fun `returns unresolved with null foodId for unknown ingredient`() {
        val unknown = ParsedIngredientLine(
            rawLine = "1 pitada de pó mágico",
            quantity = 1.0,
            unit = "pitada",
            ingredientName = "pó mágico",
        )

        val result = FoodMatcher.match(unknown, sampleCatalog)

        assertEquals(IngredientResolutionStatus.UNRESOLVED, result.status)
        assertNull(result.foodId)
        assertNull(result.foodName)
        assertEquals(0.0, result.amountInGrams, 0.001)
    }
}
