package com.seekit.siz

import kotlin.math.max
import kotlin.math.min

/**
 * Fuzzy alias matcher for short, well-known device actions.
 *
 * This is the primary matcher for action phrases: it costs nothing, runs in microseconds and never leaves the
 * device. The planner is only consulted when this cannot decide — see [CommandRouter].
 *
 * Pure Kotlin on purpose: no android.* imports, so it is covered by `testDebugUnitTest`.
 */
object ActionAliases {

    /** A canonical action plus every phrase users actually say for it. */
    data class Entry(
        val id: String,
        val action: Target,
        val aliases: List<String>,
    )

    /** What an alias resolves to. Kept separate from VoiceCommand so both parsers stay independent. */
    sealed interface Target {
        data class Command(val command: VoiceCommand) : Target
        data class Extension(val command: ExtensionCommand) : Target
    }

    data class Match(val entry: Entry, val score: Double, val canonical: String)

    /** Internal so [CapabilityCatalog] can project local commands from code instead of prose. */
    internal val entries: List<Entry> = listOf(
        Entry("back", Target.Command(VoiceCommand.Back),
            listOf("back", "go back", "navigate back", "previous screen", "back button")),
        Entry("home", Target.Command(VoiceCommand.Home),
            listOf("home", "go home", "home screen", "main screen")),
        Entry("recents", Target.Command(VoiceCommand.Recents),
            listOf("recents", "recent apps", "app switcher", "show recent apps", "open recents")),
        Entry("notifications", Target.Command(VoiceCommand.Notifications),
            listOf("notifications", "show notifications", "open notifications", "notification shade",
                "pull down notifications", "my notifications")),
        Entry("quick settings", Target.Command(VoiceCommand.QuickSettings),
            listOf("quick settings", "open quick settings", "show quick settings", "pull down quick settings",
                "control centre", "control center")),
        Entry("scroll down", Target.Command(VoiceCommand.ScrollDown),
            listOf("scroll down", "go down", "page down", "move down")),
        Entry("scroll up", Target.Command(VoiceCommand.ScrollUp),
            listOf("scroll up", "go up", "page up", "move up")),
        Entry("swipe left", Target.Command(VoiceCommand.Swipe(SwipeDirection.LEFT)),
            listOf("swipe left", "slide left", "next page")),
        Entry("swipe right", Target.Command(VoiceCommand.Swipe(SwipeDirection.RIGHT)),
            listOf("swipe right", "slide right", "previous page")),
        Entry("submit", Target.Command(VoiceCommand.Submit),
            listOf("submit", "hit enter", "press enter", "search now", "send it", "confirm search")),
        Entry("screenshot", Target.Command(VoiceCommand.Screenshot),
            listOf("screenshot", "take a screenshot", "capture the screen", "screen shot")),
        Entry("lock", Target.Command(VoiceCommand.LockScreen),
            listOf("lock", "lock the phone", "lock screen", "lock my phone")),
        Entry("battery", Target.Extension(ExtensionCommand.Battery),
            listOf("battery", "battery level", "check battery", "what's my battery", "how much battery")),
        Entry("torch on", Target.Extension(ExtensionCommand.Torch(true)),
            listOf("torch on", "flashlight on", "turn on the flashlight", "turn the torch on", "light on")),
        Entry("torch off", Target.Extension(ExtensionCommand.Torch(false)),
            listOf("torch off", "flashlight off", "turn off the flashlight", "turn the torch off", "light off")),
        Entry("rotation on", Target.Extension(ExtensionCommand.Rotation(true)),
            listOf("rotation on", "auto rotate on", "turn on rotation", "enable auto rotate")),
        Entry("rotation off", Target.Extension(ExtensionCommand.Rotation(false)),
            listOf("rotation off", "auto rotate off", "turn off rotation", "disable auto rotate")),
        Entry("describe screen", Target.Extension(ExtensionCommand.Screen()),
            listOf("describe screen", "describe this screen", "what's on my screen", "what is on the screen",
                "summarize this screen", "summarize this page", "read the screen")),
        Entry("read notifications", Target.Extension(ExtensionCommand.Notifications(false)),
            listOf("read notifications", "read my notifications", "what are my notifications")),
        Entry("summarize notifications", Target.Extension(ExtensionCommand.Notifications(true)),
            listOf("summarize notifications", "summarise notifications", "summarize my notifications")),
    )

    /** Filler the wake-word, politeness and assistant framing leave behind. */
    private val filler = setOf(
        "please", "hey", "siz", "sis", "can", "could", "would", "you", "just", "now",
        "okay", "ok", "kindly", "the", "a", "an", "my", "me", "for",
    )

    /** Words that make a phrase a job for the planner, not a single alias. */
    private val plannerMarkers = Regex(
        """\b(and then|then|after that|and also|while|before|if|until|because|so that)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** Similarity floor. Below this a phrase is a different sentence, not a slurred alias. */
    const val THRESHOLD = 0.74

    private val nonWord = Regex("""[^\p{L}\p{N}\s']""")
    private val whitespace = Regex("""\s+""")

    fun normalize(raw: String): String = raw.lowercase()
        .replace(nonWord, " ")
        .replace(whitespace, " ")
        .trim()

    fun tokens(raw: String): List<String> =
        normalize(raw).split(' ').filter { it.isNotBlank() && it !in filler }

    // Alias tokens are constant: tokenize once, not on every match() call.
    private val aliasTokens: List<List<Pair<String, List<String>>>> =
        entries.map { entry -> entry.aliases.map { alias -> alias to tokens(alias) } }

    /** Dice coefficient over tokens, with a character-level fallback for one-word near misses. */
    fun similarity(query: String, alias: String): Double = similarity(tokens(query), tokens(alias))

    private fun similarity(q: List<String>, a: List<String>): Double {
        if (q.isEmpty() || a.isEmpty()) return 0.0
        if (q == a) return 1.0
        val qSet = q.toSet()
        val aSet = a.toSet()
        val overlap = qSet.intersect(aSet).size
        val dice = 2.0 * overlap / (qSet.size + aSet.size)
        if (q.size == 1 && a.size == 1) return max(dice, charSimilarity(q.first(), a.first()))
        return dice
    }

    private fun charSimilarity(left: String, right: String): Double {
        val distance = editDistance(left, right)
        return 1.0 - distance.toDouble() / max(left.length, right.length)
    }

    fun editDistance(left: String, right: String): Int {
        if (left == right) return 0
        if (left.isEmpty()) return right.length
        if (right.isEmpty()) return left.length
        var previous = IntArray(right.length + 1) { it }
        for (i in 1..left.length) {
            val current = IntArray(right.length + 1)
            current[0] = i
            for (j in 1..right.length) {
                val cost = if (left[i - 1] == right[j - 1]) 0 else 1
                current[j] = min(
                    min(current[j - 1] + 1, previous[j] + 1),
                    previous[j - 1] + cost,
                )
            }
            previous = current
        }
        return previous[right.length]
    }

    /** Best alias above [THRESHOLD], or null when the phrase belongs to another tier. */
    fun match(raw: String): Match? {
        val query = tokens(raw)
        if (query.isEmpty()) return null
        var best: Match? = null
        for ((index, entry) in entries.withIndex()) {
            for ((alias, aliasTokenList) in aliasTokens[index]) {
                val score = similarity(query, aliasTokenList)
                if (score < THRESHOLD) continue
                val candidate = Match(entry, score, alias)
                if (best == null || candidate.score > best.score) best = candidate
            }
        }
        return best
    }

    fun isComplex(raw: String): Boolean {
        val words = tokens(raw)
        if (plannerMarkers.containsMatchIn(raw)) return true
        return words.size > 7
    }
}
