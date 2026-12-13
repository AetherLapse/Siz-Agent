package com.seekit.siz

/**
 * Volume commands with numbers in them.
 *
 * "lower the volume to 10%" used to be read as "volume down" and stepped the stream once, which at 15 steps is
 * about 7% — the complaint. Anything with a percentage is now an absolute target or an explicit step, and the
 * ringer modes are their own commands rather than volume changes.
 */
sealed interface AudioCommand {

    /** Set the stream to an exact percentage of its maximum. */
    data class SetPercent(val percent: Int) : AudioCommand

    /** Move by a percentage of the maximum, either way. */
    data class StepPercent(val delta: Int) : AudioCommand

    data class Mute(val muted: Boolean) : AudioCommand

    /** Ringer modes: normal / vibrate / silent. */
    data class Ringer(val mode: RingerMode) : AudioCommand

    enum class RingerMode { NORMAL, VIBRATE, SILENT }
}

object AudioCommandParser {

    private val percent = """(\d{1,3})\s*(?:%|percent|per cent)?"""

    private val setAbsolute = listOf(
        Regex("""^(?:set|put|make|change|turn)?\s*(?:the\s+)?(?:media\s+|music\s+)?volume\s*(?:to|at|on|=)?\s*$percent$""", RegexOption.IGNORE_CASE),
        Regex("""^(?:set|put|make|change)\s+(?:the\s+)?(?:media\s+|music\s+)?volume\s*(?:to|at|=)\s*$percent$""", RegexOption.IGNORE_CASE),
    )
    private val stepRelative = Regex(
        """^(raise|increase|up|turn up|lower|decrease|down|turn down|bump)\s*(?:the\s+)?(?:media\s+|music\s+)?volume\s*(?:by|up|down)?\s*$percent$""",
        RegexOption.IGNORE_CASE,
    )
    private val muteOn = Regex("""^(?:mute|silence)\s*(?:the\s+)?(?:media\s+|music\s+)?(?:volume|audio|sound)?$""", RegexOption.IGNORE_CASE)
    private val muteOff = Regex("""^(?:unmute|un-mute|restore)\s*(?:the\s+)?(?:media\s+|music\s+)?(?:volume|audio|sound)?$""", RegexOption.IGNORE_CASE)

    private val vibrate = Regex(
        """^(?:set|put|switch|turn)\s+(?:the\s+)?(?:phone|device|it)?\s*(?:to|on|into)?\s*vibrat(?:e|ion)(?:\s+mode)?$|^vibrate(?:\s+mode)?$|^silent\s+with\s+vibration$""",
        RegexOption.IGNORE_CASE,
    )
    private val silent = Regex(
        """^(?:set|put|switch|turn)\s+(?:the\s+)?(?:phone|device|it)?\s*(?:to|on|into)?\s*(?:silent|mute|muted)(?:\s+mode)?$|^silent\s+mode$""",
        RegexOption.IGNORE_CASE,
    )
    private val normal = Regex(
        """^(?:set|put|switch|turn)\s+(?:the\s+)?(?:phone|device|it)?\s*(?:to|on|into)?\s*(?:normal|ring|sound|ringing)(?:\s+mode)?$|^(?:ring|normal|sound)\s+mode$|^unmute\s+(?:the\s+)?phone$""",
        RegexOption.IGNORE_CASE,
    )

    /** Returns null when the phrase is not an audio command, so the normal routing continues. */
    fun parse(raw: String): AudioCommand? {
        val text = raw.trim().trimEnd('.', '!', '?').removeSuffix(" please").trim()
        if (text.isEmpty()) return null

        if (muteOff.matches(text)) return AudioCommand.Mute(muted = false)
        if (muteOn.matches(text)) return AudioCommand.Mute(muted = true)
        if (vibrate.matches(text)) return AudioCommand.Ringer(AudioCommand.RingerMode.VIBRATE)
        if (silent.matches(text)) return AudioCommand.Ringer(AudioCommand.RingerMode.SILENT)
        if (normal.matches(text)) return AudioCommand.Ringer(AudioCommand.RingerMode.NORMAL)

        setAbsolute.firstNotNullOfOrNull { regex ->
            regex.find(text)?.let { match -> percent(match.groupValues[1])?.let(AudioCommand::SetPercent) }
        }?.let { return it }

        stepRelative.find(text)?.let { match ->
            val value = percent(match.groupValues[2]) ?: return null
            val up = match.groupValues[1].lowercase().let { it.startsWith("raise") || it.startsWith("increase") || it.startsWith("up") || it.startsWith("turn up") || it.startsWith("bump") }
            return AudioCommand.StepPercent(if (up) value else -value)
        }
        return null
    }

    private fun percent(raw: String): Int? = raw.toIntOrNull()?.takeIf { it in 0..100 }
}
