package com.abacatudo.receitas.domain.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalRecipeTextParserTest {

    @Test
    fun `text normalizer removes accents lowercases and collapses whitespace`() {
        val normalized = TextNormalizer.normalize("  Açúcar\u00A0 Mascavo   —  Pão\tde\nQueijo  ")
        assertEquals("acucar mascavo — pao de queijo", normalized)
    }

    @Test
    fun `parses brazilian fractions decimals and unitless counts`() {
        val raw = """
            Ingredientes:
            - 1/2 xícara de aveia em flocos
            - 1,5 colher de sopa de azeite de oliva
            - 2 ovos médios
            - 1 1/2 xícara de arroz
        """.trimIndent()

        val draft = LocalRecipeTextParser.parse(raw)

        assertEquals(4, draft.ingredients.size)

        with(draft.ingredients[0]) {
            assertEquals("1/2 xícara de aveia em flocos", rawLine)
            assertEquals(0.5, quantity, 0.001)
            assertEquals("xícara", unit)
            assertEquals("aveia em flocos", ingredientName)
        }

        with(draft.ingredients[1]) {
            assertEquals(1.5, quantity, 0.001)
            assertEquals("colher de sopa", unit)
            assertEquals("azeite de oliva", ingredientName)
        }

        with(draft.ingredients[2]) {
            assertEquals(2.0, quantity, 0.001)
            assertEquals("unid", unit)
            assertEquals("ovos médios", ingredientName)
        }

        with(draft.ingredients[3]) {
            assertEquals(1.5, quantity, 0.001)
            assertEquals("xícara", unit)
            assertEquals("arroz", ingredientName)
        }
    }

    @Test
    fun `parses accented compound ingredients with suffix or prefix grams`() {
        val raw = """
            Ingredientes:
            Peito de frango grelhado — 300 g
            300g de peito de frango grelhado
            1 pitada de pó mágico
        """.trimIndent()

        val draft = LocalRecipeTextParser.parse(raw)

        assertEquals(3, draft.ingredients.size)

        with(draft.ingredients[0]) {
            assertEquals(300.0, quantity, 0.001)
            assertEquals("g", unit)
            assertEquals("Peito de frango grelhado", ingredientName)
        }

        with(draft.ingredients[1]) {
            assertEquals(300.0, quantity, 0.001)
            assertEquals("g", unit)
            assertEquals("peito de frango grelhado", ingredientName)
        }

        with(draft.ingredients[2]) {
            assertEquals(1.0, quantity, 0.001)
            assertEquals("pitada", unit)
            assertEquals("pó mágico", ingredientName)
        }
    }

    @Test
    fun `parses additional brazilian units kg ml l colher de cha and unid`() {
        val raw = """
            Ingredientes:
            1,2 kg de batata doce
            250 ml de leite desnatado
            1 l de água filtrada
            2 colheres de chá de canela em pó
            3 unid. de banana prata
        """.trimIndent()

        val draft = LocalRecipeTextParser.parse(raw)

        assertEquals(5, draft.ingredients.size)
        assertEquals(1.2, draft.ingredients[0].quantity, 0.001)
        assertEquals("kg", draft.ingredients[0].unit)
        assertEquals("batata doce", draft.ingredients[0].ingredientName)

        assertEquals(250.0, draft.ingredients[1].quantity, 0.001)
        assertEquals("ml", draft.ingredients[1].unit)
        assertEquals("leite desnatado", draft.ingredients[1].ingredientName)

        assertEquals(1.0, draft.ingredients[2].quantity, 0.001)
        assertEquals("l", draft.ingredients[2].unit)
        assertEquals("água filtrada", draft.ingredients[2].ingredientName)

        assertEquals(2.0, draft.ingredients[3].quantity, 0.001)
        assertEquals("colher de chá", draft.ingredients[3].unit)
        assertEquals("canela em pó", draft.ingredients[3].ingredientName)

        assertEquals(3.0, draft.ingredients[4].quantity, 0.001)
        assertEquals("unid", draft.ingredients[4].unit)
        assertEquals("banana prata", draft.ingredients[4].ingredientName)
    }

    @Test
    fun `parses complete recipe block with title yield ingredients and prep instructions`() {
        val raw = """
            Panqueca de Aveia e Banana
            Rende 4 porções

            Ingredientes:
            • 1/2 xícara de aveia em flocos
            • 2 ovos médios
            • 1 unid. de banana prata

            Modo de preparo:
            1. Amasse a banana e misture os ovos e a aveia.
            2. Grelhe em frigideira antiaderente por 2 minutos de cada lado.
        """.trimIndent()

        val draft = LocalRecipeTextParser.parse(raw)

        assertEquals("Panqueca de Aveia e Banana", draft.title)
        assertEquals(4.0, draft.servingsYield, 0.001)
        assertEquals(3, draft.ingredients.size)
        assertTrue(draft.prepInstructions.contains("Amasse a banana"))
        assertTrue(draft.prepInstructions.contains("frigideira antiaderente"))
    }

    @Test
    fun `handles recipe text without explicit headers and blank input gracefully`() {
        val noHeaders = LocalRecipeTextParser.parse(
            """
            Vitamina Rápida
            1 xícara de leite desnatado
            1/2 unidade de mamão papaia
            """.trimIndent()
        )
        assertEquals("Vitamina Rápida", noHeaders.title)
        assertEquals(1.0, noHeaders.servingsYield, 0.001)
        assertEquals(2, noHeaders.ingredients.size)

        val empty = LocalRecipeTextParser.parse("   \n  ")
        assertEquals("", empty.title)
        assertEquals(1.0, empty.servingsYield, 0.001)
        assertTrue(empty.ingredients.isEmpty())
        assertEquals("", empty.prepInstructions)
    }
}
