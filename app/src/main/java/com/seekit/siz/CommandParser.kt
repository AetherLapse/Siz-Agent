package com.seekit.siz

enum class SwipeDirection { UP, DOWN, LEFT, RIGHT }

sealed interface VoiceCommand {
    data class OpenApp(val name: String) : VoiceCommand
    data class Tap(val label: String) : VoiceCommand
    data class LongPress(val label: String) : VoiceCommand
    data class TypeText(val text: String) : VoiceCommand
    data class Swipe(val direction: SwipeDirection) : VoiceCommand
    data class Wait(val milliseconds: Long = 700) : VoiceCommand
    data object Submit : VoiceCommand
    data object ScrollDown : VoiceCommand
    data object ScrollUp : VoiceCommand
    data object Back : VoiceCommand
    data object Home : VoiceCommand
    data object Recents : VoiceCommand
    data object Notifications : VoiceCommand
    data object QuickSettings : VoiceCommand
    data object Screenshot : VoiceCommand
    data object LockScreen : VoiceCommand
    data class Question(val text: String) : VoiceCommand
}

object CommandParser {
    // Compiled once; parse/plan run on every utterance.
    private val andVerb = Regex("\\s+and\\s+(?=(?:tap|click|press|select|choose|type|write|enter|search|find|play|send|message|call|set|turn|create|post|upload|download|navigate|book|order|check|scroll|swipe|go|open|launch|show|long press)\\b)", RegexOption.IGNORE_CASE)
    private val thenSplit = Regex("\\s+(?:and then|then)\\s+|[,;]", RegexOption.IGNORE_CASE)
    private val searchQueryPattern = Regex("^(?:search(?: for)?|find)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val taskWords = Regex(
        "\\b(open|launch|start|tap|click|press|select|type|write|enter|search|find|play|send|message|call|set|turn|create|post|upload|download|navigate|book|order|show|scroll|swipe|go to|check|screenshot|lock)\\b",
        RegexOption.IGNORE_CASE
    )
    private val swipePattern = Regex("^(?:swipe|slide)\\s+(up|down|left|right)$")
    private val targetPrefix = Regex("^(?:(?:on|at)\\s+the|on|at|the)\\s+", RegexOption.IGNORE_CASE)
    private val targetSuffix = Regex("\\s+(?:button|icon|tab)$", RegexOption.IGNORE_CASE)
    fun parse(input: String): VoiceCommand = parseStep(input) ?: VoiceCommand.Question(input.trim())

    fun plan(input: String): List<VoiceCommand> {
        val normalized = input.trim().replace(andVerb, " then ")
        val parts = normalized.split(thenSplit)
            .map(String::trim).filter(String::isNotBlank)
        val actions = mutableListOf<VoiceCommand>()
        var fullyParsed = true
        parts.forEach { part ->
            val searchQuery = searchQueryPattern
                .find(part)?.groupValues?.getOrNull(1)?.trim()
            if (searchQuery != null) {
                actions += VoiceCommand.Tap("search")
                actions += VoiceCommand.TypeText(searchQuery)
                actions += VoiceCommand.Submit
                return@forEach
            }
            val action = parseStep(part)
            if (action != null) {
                actions += action
            } else fullyParsed = false
        }
        return if (fullyParsed) actions else emptyList()
    }

    fun looksLikeTask(input: String): Boolean = taskWords.containsMatchIn(input)

    private fun parseStep(raw: String): VoiceCommand? {
        val text = raw.trim().removePrefix("please ").trim()
        val lower = text.lowercase()
        fun after(vararg prefixes: String): String? {
            val prefix = prefixes.firstOrNull { lower.startsWith("$it ") } ?: return null
            return text.substring(prefix.length).trim()
        }
        after("open", "launch", "start", "switch to")?.let { return VoiceCommand.OpenApp(it) }
        after("long press", "press and hold")?.let { return VoiceCommand.LongPress(cleanTarget(it)) }
        after("tap", "tab", "click", "press", "choose", "select")?.let { return VoiceCommand.Tap(cleanTarget(it)) }
        after("type", "write", "enter", "input")?.let { return VoiceCommand.TypeText(it) }
        after("search for", "search")?.let { query ->
            return VoiceCommand.TypeText(query)
        }
        if (lower in setOf("submit", "press enter", "hit enter", "send it", "search now")) return VoiceCommand.Submit
        if (lower == "scroll down") return VoiceCommand.ScrollDown
        if (lower == "scroll up") return VoiceCommand.ScrollUp
        swipePattern.find(lower)?.groupValues?.get(1)?.let {
            return VoiceCommand.Swipe(SwipeDirection.valueOf(it.uppercase()))
        }
        if (lower in setOf("go back", "back")) return VoiceCommand.Back
        if (lower in setOf("go home", "home")) return VoiceCommand.Home
        if (lower in setOf("show recents", "open recents", "recent apps")) return VoiceCommand.Recents
        if (lower in setOf("show notifications", "open notifications", "notifications")) return VoiceCommand.Notifications
        if (lower in setOf("show quick settings", "open quick settings", "quick settings")) return VoiceCommand.QuickSettings
        if (lower in setOf("take a screenshot", "take screenshot", "screenshot")) return VoiceCommand.Screenshot
        if (lower in setOf("lock screen", "lock my screen", "lock phone", "lock my phone")) return VoiceCommand.LockScreen
        return null
    }

    private fun cleanTarget(value: String): String = value.trim()
        .replace(targetPrefix, "")
        .replace(targetSuffix, "")
        .trim()
}
