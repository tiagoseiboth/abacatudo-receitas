package com.abacatudo.receitas.domain.parser

import java.text.Normalizer
import java.util.Locale

/** Utilitário de normalização de texto em português brasileiro para parsing e busca. */
object TextNormalizer {

    private val COMBINING_MARKS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val WHITESPACE_REGEX = Regex("[\\s\\u00A0]+")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")

    /** Remove acentos via decomposição NFD, converte para minúsculas e colapsa espaços. */
    fun normalize(text: String): String {
        if (text.isBlank()) return ""
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val withoutAccents = COMBINING_MARKS_REGEX.replace(decomposed, "")
        return WHITESPACE_REGEX
            .replace(withoutAccents.lowercase(Locale.ROOT), " ")
            .trim()
    }

    /** Normaliza o texto e o divide em tokens alfanuméricos limpos. */
    fun tokenize(text: String): List<String> {
        val normalized = normalize(text)
        if (normalized.isEmpty()) return emptyList()
        return NON_ALNUM_REGEX
            .split(normalized)
            .filter { it.isNotBlank() }
    }
}
