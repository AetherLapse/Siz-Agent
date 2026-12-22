package com.seekit.siz

/** Remove trailing courtesy only after a named media provider; preserve actual song and message text. */
internal object CommandText {
    private val providerCourtesy = Regex(
        """\s+(on|in)\s+(youtube music|yt music|youtube|spotify|bit ?chord)(?:\s+for me)?(?:\s+please)?[.!?]?$""",
        RegexOption.IGNORE_CASE,
    )

    private val leadingPlease = Regex("""^please\s+""", RegexOption.IGNORE_CASE)
    private val mediaStart = Regex("""^(?:play|listen to|search|find)\s""", RegexOption.IGNORE_CASE)

    fun normalize(raw: String): String {
        val text = raw.trim().replaceFirst(leadingPlease, "")
        if (!mediaStart.containsMatchIn(text)) return text
        return providerCourtesy.replace(text) { " ${it.groupValues[1]} ${it.groupValues[2]}" }
    }
}

internal class CommandEpoch {
    private var value: Long = 0
    fun advance(): Long = ++value
    fun current(): Long = value
    fun accepts(candidate: Long): Boolean = value == candidate
}
