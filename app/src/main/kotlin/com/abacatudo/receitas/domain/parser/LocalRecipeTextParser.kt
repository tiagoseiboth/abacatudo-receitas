package com.abacatudo.receitas.domain.parser

/** Linha de ingrediente extraída localmente de um texto de receita. */
data class ParsedIngredientLine(
    val rawLine: String,
    val quantity: Double,
    val unit: String,
    val ingredientName: String,
)

/** Rascunho estruturado de receita produzido pelo parser offline de texto. */
data class ParsedRecipeDraft(
    val title: String,
    val servingsYield: Double,
    val ingredients: List<ParsedIngredientLine>,
    val prepInstructions: String,
)

/** Parser offline para textos de receitas em português brasileiro. */
object LocalRecipeTextParser {

    private enum class Section {
        NONE,
        INGREDIENTS,
        PREP,
    }

    private data class UnitPattern(
        val regex: Regex,
        val canonicalUnit: String,
    )

    private val UNICODE_FRACTIONS = mapOf(
        "½" to " 1/2 ",
        "⅓" to " 1/3 ",
        "⅔" to " 2/3 ",
        "¼" to " 1/4 ",
        "¾" to " 3/4 ",
        "⅕" to " 1/5 ",
        "⅖" to " 2/5 ",
        "⅗" to " 3/5 ",
        "⅘" to " 4/5 ",
        "⅙" to " 1/6 ",
        "⅚" to " 5/6 ",
        "⅛" to " 1/8 ",
        "⅜" to " 3/8 ",
        "⅝" to " 5/8 ",
        "⅞" to " 7/8 ",
    )

    private val LEADING_BULLET_REGEX = Regex("^[-*•–—]+\\s*")
    private val MULTI_SPACE_REGEX = Regex("[\\s\\u00A0]+")

    private val MIXED_FRACTION_REGEX = Regex("^(\\d+)\\s+(\\d+)\\s*/\\s*(\\d+)(.*)$")
    private val SIMPLE_FRACTION_REGEX = Regex("^(\\d+)\\s*/\\s*(\\d+)(.*)$")
    private val DECIMAL_REGEX = Regex("^(\\d+(?:[.,]\\d+)?)(.*)$")

    private val SUFFIX_QUANTITY_REGEX = Regex(
        "^(.+?)\\s*(?:—|–|-|:)\\s*(\\d+(?:\\s+\\d+\\s*/\\s*\\d+|\\s*/\\s*\\d+|[.,]\\d+)?)\\s*([a-zA-ZÀ-ÿ.()\\s]*)$"
    )

    private val YIELD_PREFIX_REGEX = Regex(
        "^(?:rendimento|rende|porcoes|porcao|serve)\\s*:?\\s*(\\d+(?:[.,]\\d+)?)\\b.*$"
    )
    private val YIELD_STANDALONE_REGEX = Regex(
        "^(\\d+(?:[.,]\\d+)?)\\s+(?:porcoes|porcao|pessoas)\\b.*$"
    )

    private val INGREDIENTS_HEADERS = setOf(
        "ingredientes",
        "ingrediente",
        "lista de ingredientes",
        "o que voce vai precisar",
    )

    private val PREP_HEADERS = setOf(
        "modo de preparo",
        "preparo",
        "como fazer",
        "modo de fazer",
        "instrucoes",
        "passo a passo",
    )

    private val TITLE_PREFIX_REGEX = Regex("^(?:t[ií]tulo|receita)\\s*:\\s*", RegexOption.IGNORE_CASE)
    private val LEADING_CONNECTOR_REGEX = Regex("^(?:de|da|do|das|dos)\\s+", RegexOption.IGNORE_CASE)

    private val UNIT_PATTERNS = listOf(
        UnitPattern(Regex("^colher(?:es)?\\s*(?:\\(\\s*sopa\\s*\\)|de\\s+sopa)(?=\\s|$)", RegexOption.IGNORE_CASE), "colher de sopa"),
        UnitPattern(Regex("^colher(?:es)?\\s*(?:\\(\\s*ch[aá]\\s*\\)|de\\s+ch[aá])(?=\\s|$)", RegexOption.IGNORE_CASE), "colher de chá"),
        UnitPattern(Regex("^colher(?:es)?\\s*(?:\\(\\s*sobremesa\\s*\\)|de\\s+sobremesa)(?=\\s|$)", RegexOption.IGNORE_CASE), "colher de sobremesa"),
        UnitPattern(Regex("^colher(?:es)?\\s*(?:\\(\\s*caf[eé]\\s*\\)|de\\s+caf[eé])(?=\\s|$)", RegexOption.IGNORE_CASE), "colher de café"),
        UnitPattern(Regex("^(?:c\\.\\s*(?:de\\s+)?sopa|cs)(?=\\s|$)", RegexOption.IGNORE_CASE), "colher de sopa"),
        UnitPattern(Regex("^(?:c\\.\\s*(?:de\\s+)?ch[aá]|cc)(?=\\s|$)", RegexOption.IGNORE_CASE), "colher de chá"),
        UnitPattern(Regex("^(?:x[ií]cara(?:s)?\\s*(?:\\(\\s*ch[aá]\\s*\\)|de\\s+ch[aá])?\\.?|x[ií]c\\.?)(?=\\s|$)", RegexOption.IGNORE_CASE), "xícara"),
        UnitPattern(Regex("^(?:unid(?:ade(?:s)?)?\\.?|un\\.?)(?=\\s|$)", RegexOption.IGNORE_CASE), "unid"),
        UnitPattern(Regex("^(?:kg|quilo(?:s)?|kilograma(?:s)?)(?=\\s|$)", RegexOption.IGNORE_CASE), "kg"),
        UnitPattern(Regex("^(?:gr?\\.?|grama(?:s)?)(?=\\s|$)", RegexOption.IGNORE_CASE), "g"),
        UnitPattern(Regex("^(?:ml|mililitro(?:s)?)(?=\\s|$)", RegexOption.IGNORE_CASE), "ml"),
        UnitPattern(Regex("^l(?:itro(?:s)?)?(?=\\s|$)", RegexOption.IGNORE_CASE), "l"),
        UnitPattern(Regex("^pitada(?:s)?(?=\\s+d[eao]s?\\s+)", RegexOption.IGNORE_CASE), "pitada"),
        UnitPattern(Regex("^fatia(?:s)?(?=\\s+d[eao]s?\\s+)", RegexOption.IGNORE_CASE), "fatia"),
        UnitPattern(Regex("^dente(?:s)?(?=\\s+d[eao]s?\\s+)", RegexOption.IGNORE_CASE), "dente"),
        UnitPattern(Regex("^copo(?:s)?(?=\\s+d[eao]s?\\s+)", RegexOption.IGNORE_CASE), "copo"),
        UnitPattern(Regex("^lata(?:s)?(?=\\s+d[eao]s?\\s+)", RegexOption.IGNORE_CASE), "lata"),
        UnitPattern(Regex("^pote(?:s)?(?=\\s+d[eao]s?\\s+)", RegexOption.IGNORE_CASE), "pote"),
        UnitPattern(Regex("^ramo(?:s)?(?=\\s+d[eao]s?\\s+)", RegexOption.IGNORE_CASE), "ramo"),
        UnitPattern(Regex("^folha(?:s)?(?=\\s+d[eao]s?\\s+)", RegexOption.IGNORE_CASE), "folha"),
        UnitPattern(Regex("^ma[çc]o(?:s)?(?=\\s+d[eao]s?\\s+)", RegexOption.IGNORE_CASE), "maço"),
    )

    /** Analisa um bloco de texto bruto e retorna um rascunho de receita estruturado. */
    fun parse(rawText: String): ParsedRecipeDraft {
        if (rawText.isBlank()) {
            return ParsedRecipeDraft(
                title = "",
                servingsYield = 1.0,
                ingredients = emptyList(),
                prepInstructions = "",
            )
        }

        val lines = rawText.split(Regex("\\r?\\n"))
        val hasExplicitIngredientsHeader = lines.any { isIngredientsHeader(it.trim()) }

        var section = Section.NONE
        var title = ""
        var servingsYield = 1.0
        val ingredients = mutableListOf<ParsedIngredientLine>()
        val prepLines = mutableListOf<String>()

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val inlineIngredientsRest = extractAfterIngredientsHeader(trimmed)
            if (inlineIngredientsRest != null) {
                section = Section.INGREDIENTS
                if (inlineIngredientsRest.isNotBlank()) {
                    ingredients += parseIngredientLine(inlineIngredientsRest)
                }
                continue
            }

            val inlinePrepRest = extractAfterPrepHeader(trimmed)
            if (inlinePrepRest != null) {
                section = Section.PREP
                if (inlinePrepRest.isNotBlank()) {
                    prepLines += inlinePrepRest
                }
                continue
            }

            if (section != Section.PREP) {
                val parsedYield = parseYieldLine(trimmed)
                if (parsedYield != null) {
                    servingsYield = parsedYield
                    continue
                }
            }

            when (section) {
                Section.NONE -> {
                    val cleaned = LEADING_BULLET_REGEX.replace(trimmed, "").trim()
                    if (!hasExplicitIngredientsHeader && hasQuantityPattern(cleaned)) {
                        ingredients += parseIngredientLine(trimmed)
                    } else if (title.isBlank()) {
                        title = TITLE_PREFIX_REGEX.replace(cleaned, "").trim()
                    }
                }
                Section.INGREDIENTS -> {
                    ingredients += parseIngredientLine(trimmed)
                }
                Section.PREP -> {
                    prepLines += trimmed
                }
            }
        }

        return ParsedRecipeDraft(
            title = title,
            servingsYield = servingsYield,
            ingredients = ingredients,
            prepInstructions = prepLines.joinToString("\n"),
        )
    }

    private fun isIngredientsHeader(line: String): Boolean =
        extractAfterIngredientsHeader(line) != null

    private fun extractAfterIngredientsHeader(line: String): String? {
        val colonIdx = line.indexOf(':')
        val headerCandidate = if (colonIdx >= 0) line.substring(0, colonIdx) else line
        val normalized = TextNormalizer.normalize(headerCandidate)
        if (normalized in INGREDIENTS_HEADERS) {
            return if (colonIdx >= 0) line.substring(colonIdx + 1).trim() else ""
        }
        return null
    }

    private fun extractAfterPrepHeader(line: String): String? {
        val colonIdx = line.indexOf(':')
        val headerCandidate = if (colonIdx >= 0) line.substring(0, colonIdx) else line
        val normalized = TextNormalizer.normalize(headerCandidate)
        if (normalized in PREP_HEADERS) {
            return if (colonIdx >= 0) line.substring(colonIdx + 1).trim() else ""
        }
        return null
    }

    private fun parseYieldLine(line: String): Double? {
        val normalized = TextNormalizer.normalize(line)
        val match = YIELD_PREFIX_REGEX.matchEntire(normalized)
            ?: YIELD_STANDALONE_REGEX.matchEntire(normalized)
            ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        return value.takeIf { it > 0.0 }
    }

    private fun hasQuantityPattern(cleaned: String): Boolean {
        val expanded = replaceUnicodeFractions(cleaned)
        return parseLeadingQuantity(expanded) != null || SUFFIX_QUANTITY_REGEX.matches(expanded)
    }

    internal fun parseIngredientLine(rawLine: String): ParsedIngredientLine {
        val stripped = LEADING_BULLET_REGEX.replace(rawLine.trim(), "").trim()
        val expanded = replaceUnicodeFractions(stripped)

        val leading = parseLeadingQuantity(expanded)
        if (leading != null) {
            val (quantity, remainder) = leading
            val (unit, afterUnit) = extractUnit(remainder)
            val ingredientName = cleanIngredientName(afterUnit, stripLeadingConnector = unit.isNotEmpty())
            return ParsedIngredientLine(
                rawLine = stripped,
                quantity = quantity,
                unit = unit.ifEmpty { "unid" },
                ingredientName = ingredientName.ifEmpty { stripped },
            )
        }

        val suffixMatch = SUFFIX_QUANTITY_REGEX.matchEntire(expanded)
        if (suffixMatch != null) {
            val namePart = suffixMatch.groupValues[1].trim()
            val qtyPart = suffixMatch.groupValues[2].trim()
            val unitPart = suffixMatch.groupValues[3].trim()
            val parsedQty = parseLeadingQuantity(qtyPart)?.first
            if (parsedQty != null) {
                val (unit, _) = extractUnit(unitPart)
                return ParsedIngredientLine(
                    rawLine = stripped,
                    quantity = parsedQty,
                    unit = unit.ifEmpty { "unid" },
                    ingredientName = namePart,
                )
            }
        }

        return ParsedIngredientLine(
            rawLine = stripped,
            quantity = 0.0,
            unit = "",
            ingredientName = stripped,
        )
    }

    private fun replaceUnicodeFractions(text: String): String {
        var result = text
        for ((symbol, replacement) in UNICODE_FRACTIONS) {
            if (symbol in result) {
                result = result.replace(symbol, replacement)
            }
        }
        return MULTI_SPACE_REGEX.replace(result, " ").trim()
    }

    private fun parseLeadingQuantity(text: String): Pair<Double, String>? {
        MIXED_FRACTION_REGEX.matchEntire(text)?.let { match ->
            val whole = match.groupValues[1].toDoubleOrNull() ?: return null
            val num = match.groupValues[2].toDoubleOrNull() ?: return null
            val den = match.groupValues[3].toDoubleOrNull() ?: return null
            if (den <= 0.0) return null
            return (whole + num / den) to match.groupValues[4].trim()
        }

        SIMPLE_FRACTION_REGEX.matchEntire(text)?.let { match ->
            val num = match.groupValues[1].toDoubleOrNull() ?: return null
            val den = match.groupValues[2].toDoubleOrNull() ?: return null
            if (den <= 0.0) return null
            return (num / den) to match.groupValues[3].trim()
        }

        DECIMAL_REGEX.matchEntire(text)?.let { match ->
            val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            return value to match.groupValues[2].trim()
        }

        return null
    }

    private fun extractUnit(remainder: String): Pair<String, String> {
        if (remainder.isBlank()) return "" to ""
        for (pattern in UNIT_PATTERNS) {
            val match = pattern.regex.find(remainder)
            if (match != null && match.range.first == 0) {
                val after = remainder.substring(match.range.last + 1).trim()
                return pattern.canonicalUnit to after
            }
        }
        return "" to remainder
    }

    private fun cleanIngredientName(text: String, stripLeadingConnector: Boolean): String {
        var cleaned = text.trim()
        if (stripLeadingConnector) {
            cleaned = LEADING_CONNECTOR_REGEX.replace(cleaned, "").trim()
        }
        return cleaned.trimStart('-', '–', '—', ':').trim()
    }
}
