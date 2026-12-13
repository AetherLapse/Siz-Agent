package com.seekit.siz

/**
 * Pulls a SIM choice out of a spoken call command.
 *
 * "call mom via sim 1" used to search the contacts database for a person literally named "Mom via Sim 1" and then
 * report that no such contact exists. The clause is a routing instruction, not part of the name.
 */
object SimSelector {

    private val words = mapOf(
        "one" to 1, "two" to 2, "three" to 3,
        "first" to 1, "second" to 2, "third" to 3,
        "1st" to 1, "2nd" to 2, "3rd" to 3,
    )

    private val withPreposition = Regex(
        """\s+(?:via|on|using|from|through|with)\s+(?:the\s+)?(?:(?:sim\s*(one|two|three|first|second|third|1st|2nd|3rd|\d))|(?:(one|two|three|first|second|third|1st|2nd|3rd|\d)\s+sim))\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val bare = Regex(
        """\s+(?:sim\s*(one|two|three|1st|2nd|3rd|\d))\s*$""",
        RegexOption.IGNORE_CASE,
    )

    /** @return the recipient with the SIM clause removed, and the zero-based slot when one was named. */
    fun split(text: String): Pair<String, Int?> {
        val trimmed = text.trim()
        return withPreposition.find(trimmed)?.let { match ->
            val token = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty()
            val slot = slot(token)
            trimmed.substring(0, match.range.first).trim() to slot
        } ?: bare.find(trimmed)?.let { match ->
            val slot = slot(match.groupValues[1])
            trimmed.substring(0, match.range.first).trim() to slot
        } ?: (trimmed to null)
    }

    private fun slot(raw: String): Int? {
        val token = raw.trim().lowercase()
        val number = words[token] ?: token.toIntOrNull()
        return number?.let { (it - 1).takeIf { index -> index in 0..2 } }
    }
}
