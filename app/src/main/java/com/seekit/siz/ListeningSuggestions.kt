package com.seekit.siz

/** Only the current silent wake may display or submit its suggestions. */
internal class SuggestionWindow {
    private var generation = 0L
    private var open = false
    fun start(): Long {
        open = true
        return ++generation
    }
    fun accepts(token: Long) = open && token == generation
    fun cancel() { open = false }
}

internal object ListeningSuggestions {
    const val DELAY_MS = 500L
    val fallback = listOf("Check battery", "Resume music", "Set a timer for 5 minutes")
    private val safe = fallback + listOf(
        "What's playing?", "Next song", "Pause music", "Previous song", "Volume up", "Volume down",
        "Open battery saver", "What's the weather today?", "Set an alarm for 8 am",
        "Set an alarm for 7 am", "Open YouTube", "Open Spotify", "Open camera",
    )

    data class Habit(val hour: Int, val app: String, val command: String)

    // Never persist arbitrary transcripts, contact names or message contents in the suggestion history.
    fun remember(text: String, hour: Int, app: String): Habit? {
        val phrase = text.trim().trimEnd('.', '?', '!').replace('’', '\'')
        val command = safe.firstOrNull { it.trimEnd('?').equals(phrase, true) }
            ?: when {
                phrase.startsWith("play ", true) -> "Resume music"
                phrase.equals("battery", true) -> "Check battery"
                else -> return null
            }
        return Habit(hour, app, command)
    }

    fun choose(hour: Int, weekend: Boolean, app: String, battery: Int, history: List<Habit>): List<String> {
        val choices = linkedSetOf<String>()
        if (battery in 0..20) choices += "Open battery saver"
        val recent = history.asReversed().filter { it.command in safe }
        recent.filter { it.hour == hour && it.app == app }.groupingBy { it.command }.eachCount()
            .maxByOrNull { it.value }?.let { choices += it.key }
        if (app.contains("youtube") || app in listOf("com.music.bitchord", "com.spotify.music")) {
            choices += listOf("Resume music", "Next song")
        }
        if (hour in 5..11) choices += "What's the weather today?"
        recent.take(5).firstOrNull { it.command !in choices }?.let { choices += it.command }
        if (hour in 5..11 || hour >= 20) choices += if (weekend) "Set an alarm for 8 am" else "Set an alarm for 7 am"
        choices += if (weekend) "Open YouTube" else "What's playing?"
        choices += fallback
        return choices.take(4)
    }
}

internal object MediaDisplay {
    fun isQuery(text: String) = text.trim().trimEnd('?', '.', '!').replace('’', '\'').lowercase() in setOf(
        "what's playing", "whats playing", "what is playing", "what's playing now",
        "what song is playing", "what is playing now", "now playing", "what's this song",
    )

    fun elapsed(position: Long, updated: Long, now: Long, speed: Float, playing: Boolean, total: Long): Long {
        val delta = if (playing && updated > 0) ((now - updated).coerceAtLeast(0) * speed).toLong() else 0L
        return (position.coerceAtLeast(0) + delta).coerceIn(0, total.coerceAtLeast(0))
    }

    fun time(ms: Long): String {
        val seconds = ms.coerceAtLeast(0) / 1000
        return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    }
}
