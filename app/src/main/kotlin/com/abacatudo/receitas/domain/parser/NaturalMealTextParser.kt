package com.abacatudo.receitas.domain.parser

/** Parser offline para frases naturais de refeições em português brasileiro (texto ou voz). */
object NaturalMealTextParser {

    private val PRIMARY_SPLIT_REGEX = Regex("(?:\\r?\\n|[;,+])+")
    private val QUANTITY_E_SPLIT_REGEX = Regex(
        "\\s+e\\s+(?=(?:\\d+(?:[.,/]\\d+)?|½|⅓|⅔|¼|¾|um|uma|dois|duas|tres|três|quatro|cinco|meio|meia)\\b)",
        RegexOption.IGNORE_CASE,
    )
    private val LEADING_WORD_NUMBER_REGEX = Regex(
        "^(um|uma|dois|duas|tres|três|quatro|cinco|meio|meia)\\b\\s*(.*)$",
        RegexOption.IGNORE_CASE,
    )

    private val WORD_NUMBER_MAP = mapOf(
        "um" to "1",
        "uma" to "1",
        "dois" to "2",
        "duas" to "2",
        "tres" to "3",
        "três" to "3",
        "quatro" to "4",
        "cinco" to "5",
        "meio" to "0.5",
        "meia" to "0.5",
    )

    fun parse(
        text: String,
        catalog: List<FoodCatalogEntry>,
    ): List<MatchedIngredientResult> {
        if (text.isBlank()) return emptyList()

        val segments = PRIMARY_SPLIT_REGEX
            .split(text.trim())
            .flatMap { chunk -> QUANTITY_E_SPLIT_REGEX.split(chunk) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        return segments.map { segment ->
            val normalizedSegment = replaceLeadingWordNumber(segment)
            val parsed = LocalRecipeTextParser.parseIngredientLine(normalizedSegment)
            FoodMatcher.match(parsed, catalog)
        }
    }

    private fun replaceLeadingWordNumber(segment: String): String {
        val match = LEADING_WORD_NUMBER_REGEX.matchEntire(segment) ?: return segment
        val word = match.groupValues[1].lowercase()
        val rest = match.groupValues[2].trim()
        val numeric = WORD_NUMBER_MAP[word] ?: return segment
        return if (rest.isEmpty()) numeric else "$numeric $rest"
    }
}
