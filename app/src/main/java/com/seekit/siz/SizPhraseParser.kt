package com.seekit.siz

import java.util.Locale

object SizPhraseParser {
    private val wakePattern = Regex("^(?:hey\\s+)?(?:sis|siz)\\b[\\s,.:;!-]*(.*)$", RegexOption.IGNORE_CASE)

    /** Returns null when no wake word is present, or an empty string for a wake-only utterance. */
    fun stripWakePhrase(text: String): String? = wakePattern.find(text.trim())?.groupValues?.get(1)?.trim()

    fun isSleepPhrase(text: String): Boolean {
        val value = text.lowercase(Locale.ROOT).replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim()
        return value in setOf(
            "stop", "sleep", "stop listening", "go to sleep",
            "sis stop", "siz stop", "sis sleep", "siz sleep"
        )
    }
}
