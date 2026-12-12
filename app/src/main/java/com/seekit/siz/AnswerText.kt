package com.seekit.siz

/**
 * The planner answers in Markdown; the overlay draws plain text. This turns one into the other.
 *
 * Without it the sheet shows literal `**Budget**` and `-` bullets, which is exactly what it did on a real phone.
 * Kept free of android.* so `testDebugUnitTest` covers it.
 */
object AnswerText {

    private val boldStar = Regex("""\*\*(.+?)\*\*""", RegexOption.DOT_MATCHES_ALL)
    private val boldUnderscore = Regex("""__(.+?)__""", RegexOption.DOT_MATCHES_ALL)
    private val italicStar = Regex("""(?<![\w*])\*(?!\s)([^*\n]+?)(?<!\s)\*(?![\w*])""")
    private val italicUnderscore = Regex("""(?<![\w_])_(?!\s)([^_\n]+?)(?<!\s)_(?![\w_])""")
    private val inlineCode = Regex("""`([^`\n]+)`""")
    private val codeFence = Regex("""```[a-zA-Z0-9]*\n?""")
    private val heading = Regex("""(?m)^\s{0,3}#{1,6}\s+""")
    private val bullet = Regex("""(?m)^(\s*)[-*+]\s+""")
    private val numbered = Regex("""(?m)^(\s*)(\d{1,2})[.)]\s+""")
    private val extraBlankLines = Regex("""\n{3,}""")

    /** Plain text the sheet can draw: no markup, bullets become middots, headings lose their hashes. */
    fun plain(raw: String): String {
        if (raw.isBlank()) return raw
        var text = raw.replace("\r\n", "\n")
        text = codeFence.replace(text, "")
        text = boldStar.replace(text, "$1")
        text = boldUnderscore.replace(text, "$1")
        text = inlineCode.replace(text, "$1")
        text = italicStar.replace(text, "$1")
        text = italicUnderscore.replace(text, "$1")
        text = heading.replace(text, "")
        // "· " reads as a bullet at 19sp; a hyphen does not.
        text = bullet.replace(text) { match -> "${match.groupValues[1]}· " }
        text = numbered.replace(text) { match -> "${match.groupValues[1]}${match.groupValues[2]}. " }
        text = extraBlankLines.replace(text, "\n\n")
        return text.trim()
    }


    /** One rendered line: what to draw, whether it is a bullet, and which character ranges are bold. */
    data class Row(val text: String, val bullet: Boolean, val bold: List<IntRange>)

    private val bulletPrefix = Regex("""^[-*+•]\s+""")
    private val headingPrefix = Regex("""^#{1,6}\s+""")
    private val boldPair = Regex("""\*\*(.+?)\*\*""")

    /**
     * Line-by-line structure for the sheet: bullets stay bullets, bold survives as ranges the view can style.
     * Blank lines are kept, so paragraph spacing matches what the planner meant.
     */
    fun rows(raw: String): List<Row> {
        if (raw.isBlank()) return emptyList()
        val out = mutableListOf<Row>()
        var fence = false
        for (line in raw.replace("\r\n", "\n").split("\n")) {
            if (line.trimStart().startsWith("```")) { fence = !fence; continue }
            if (fence) continue
            var body = line.trim()
            if (body.isEmpty()) { out += Row("", false, emptyList()); continue }
            var bullet = false
            bulletPrefix.find(body)?.let { match ->
                bullet = true
                body = body.substring(match.range.last + 1)
            }
            headingPrefix.find(body)?.let { match -> body = body.substring(match.range.last + 1) }
            if (body.isEmpty()) continue

            // One pass over every inline marker. Applying replacements after measuring bold ranges shifted the
            // offsets and produced spans past the end of the string, which the view then rejected.
            val built = StringBuilder()
            val bold = mutableListOf<IntRange>()
            var cursor = 0
            for (match in inline.findAll(body)) {
                built.append(body, cursor, match.range.first)
                val marker = match.value
                val inner = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: ""
                if (marker.startsWith("**")) {
                    val from = built.length
                    built.append(inner)
                    if (built.length > from) bold += from until built.length
                } else {
                    built.append(inner)
                }
                cursor = match.range.last + 1
            }
            built.append(body, cursor, body.length)
            out += Row(built.toString(), bullet, bold)
        }
        while (out.isNotEmpty() && out.first().text.isEmpty()) out.removeAt(0)
        while (out.isNotEmpty() && out.last().text.isEmpty()) out.removeAt(out.lastIndex)
        return out
    }

    private val inline = Regex("""\*\*(.+?)\*\*|`([^`]+)`|\*([^*]+)\*|_([^_]+)_""")

    /** True when the text still carries something the sheet cannot draw as-is. */
    fun looksMarkedUp(raw: String): Boolean =
        raw.contains("**") || raw.contains("__") || raw.contains('`') || Regex("""(?m)^\s*[-*+]\s+""").containsMatchIn(raw)
}
