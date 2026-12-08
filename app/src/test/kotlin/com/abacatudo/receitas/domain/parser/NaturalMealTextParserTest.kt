package com.abacatudo.receitas.domain.parser

import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalMealTextParserTest {

    private val catalog = listOf(
        FoodCatalogEntry(
            id = 1L,
            name = "Ovo de galinha inteiro cru",
            normalizedName = TextNormalizer.normalize("Ovo de galinha inteiro cru"),
            householdMeasures = listOf(HouseholdMeasure("unidade", 50.0)),
        ),
        FoodCatalogEntry(
            id = 2L,
            name = "Pão francês",
            normalizedName = TextNormalizer.normalize("Pão francês"),
            householdMeasures = listOf(HouseholdMeasure("unidade", 50.0)),
        ),
        FoodCatalogEntry(
            id = 3L,
            name = "Café com leite",
            normalizedName = TextNormalizer.normalize("Café com leite"),
            householdMeasures = listOf(HouseholdMeasure("xícara", 200.0)),
        ),
        FoodCatalogEntry(
            id = 4L,
            name = "Patinho bovino grelhado",
            normalizedName = TextNormalizer.normalize("Patinho bovino grelhado"),
            householdMeasures = emptyList(),
        ),
        FoodCatalogEntry(
            id = 5L,
            name = "Arroz branco cozido",
            normalizedName = TextNormalizer.normalize("Arroz branco cozido"),
            householdMeasures = listOf(HouseholdMeasure("colher de sopa", 25.0)),
        ),
        FoodCatalogEntry(
            id = 6L,
            name = "Banana prata crua",
            normalizedName = TextNormalizer.normalize("Banana prata crua"),
            householdMeasures = listOf(HouseholdMeasure("unidade", 70.0)),
        ),
    )

    @Test
    fun `parses natural pt-BR meal sentence with commas and quantity-following e`() {
        val results = NaturalMealTextParser.parse(
            text = "2 ovos, 1 pão francês e 200 ml de café com leite",
            catalog = catalog,
        )

        assertEquals(3, results.size)
        assertEquals(1L, results[0].foodId)
        assertEquals(100.0, results[0].amountInGrams, 0.01)
        assertEquals(2L, results[1].foodId)
        assertEquals(50.0, results[1].amountInGrams, 0.01)
        assertEquals(3L, results[2].foodId)
        assertEquals(200.0, results[2].amountInGrams, 0.01)
    }

    @Test
    fun `does not split compound description when e does not precede quantity and converts word numbers`() {
        val results = NaturalMealTextParser.parse(
            text = "150g de patinho grelhado + uma banana e dois ovos",
            catalog = catalog,
        )

        assertEquals(3, results.size)
        assertEquals(4L, results[0].foodId)
        assertEquals(150.0, results[0].amountInGrams, 0.01)
        assertEquals(6L, results[1].foodId)
        assertEquals(70.0, results[1].amountInGrams, 0.01)
        assertEquals(1L, results[2].foodId)
        assertEquals(100.0, results[2].amountInGrams, 0.01)
    }

    @Test
    fun `returns empty for blank input and marks unknown item as unresolved`() {
        assertTrue(NaturalMealTextParser.parse("   ", catalog).isEmpty())

        val results = NaturalMealTextParser.parse("100g de xpto espacial", catalog)
        assertEquals(1, results.size)
        assertEquals(IngredientResolutionStatus.UNRESOLVED, results[0].status)
    }
}
