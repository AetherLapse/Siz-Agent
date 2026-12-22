package com.seekit.siz

import java.util.Locale

internal object WakePhrase {
    const val KEY = "wakePhrase"
    const val DEFAULT = "Sis"

    fun normalize(input: String): String {
        val text = input.trim().replace(Regex("\\s+"), " ")
        require(text.length in 3..32 && Regex("[A-Za-z]+( [A-Za-z]+){0,2}").matches(text)) {
            "Use one to three English words, 3–32 letters and spaces."
        }
        return if (text.equals(DEFAULT, true)) DEFAULT else text
    }

    /** Segment each word with the actual English keyword model vocabulary. */
    fun tokens(phrase: String, vocabulary: Set<String>): String =
        normalize(phrase).uppercase(Locale.ROOT).split(' ').joinToString(" ") { word ->
            val remaining = "▁$word"
            val best = arrayOfNulls<List<String>>(remaining.length + 1)
            best[remaining.length] = emptyList()
            for (i in remaining.indices.reversed()) {
                for (end in remaining.length downTo i + 1) {
                    val piece = remaining.substring(i, end)
                    val suffix = best[end] ?: continue
                    if (piece in vocabulary && suffix.size + 1 < (best[i]?.size ?: Int.MAX_VALUE)) {
                        best[i] = listOf(piece) + suffix
                    }
                }
            }
            requireNotNull(best[0]) { "Choose a different wake phrase." }.joinToString(" ")
        }

    fun strip(text: String, phrase: String): String? {
        if (phrase == DEFAULT) return SizPhraseParser.stripWakePhrase(text)
        val pattern = phrase.split(' ').joinToString("\\s+") { Regex.escape(it) }
        return Regex("^(?:hey\\s+)?$pattern\\b[\\s,.:;!-]*(.*)$", RegexOption.IGNORE_CASE)
            .matchEntire(text.trim())?.groupValues?.get(1)?.trim()
    }
}
