package com.seekit.siz

/**
 * Pending-question state: when Siz asks for a missing detail, the original
 * command is stored and the user's short answer fills the slot and resumes
 * the original task.
 *
 * Bug it fixes: "translate this page" -> Siz asks "which language?" -> user
 * says "Hindi" -> Siz treated "Hindi" as a brand-new command and asked
 * "which page?". Now "Hindi" resumes "translate this page into Hindi".
 * Same for planner ask_user: the goal + question are kept, the answer is
 * folded back into the goal.
 */
internal class PendingQuestion(private val ttlMs: Long = 5 * 60_000L) {

    data class Pending(
        val originalCommand: String,
        val question: String,
        /** Resume template with {answer}, or null for generic goal+answer folding. */
        val resumeTemplate: String?,
        val context: String,
        val at: Long,
    )

    private var pending: Pending? = null

    fun ask(originalCommand: String, question: String, resumeTemplate: String? = null,
            context: String = "", now: Long = System.currentTimeMillis()) {
        pending = Pending(originalCommand, question, resumeTemplate, context, now)
    }

    fun clear() { pending = null }

    fun peek(now: Long = System.currentTimeMillis()): Pending? =
        pending?.takeIf { now - it.at <= ttlMs }.also { if (it == null) pending = null }

    /**
     * If [answer] fills the pending slot, returns the resumed command and
     * clears state. Returns null (and clears) for cancel words or a fresh
     * command, so a new instruction is never swallowed as an answer.
     */
    fun consume(answer: String, now: Long = System.currentTimeMillis()): String? {
        val current = peek(now) ?: return null
        val text = answer.trim().trimEnd('.', '!', '?')
        if (text.isEmpty()) return null
        if (text.lowercase() in CANCEL) { clear(); return null }
        if (!isSlotAnswer(text)) { clear(); return null }
        clear()
        return current.resumeTemplate?.replace("{answer}", text)
            ?: "${current.originalCommand} (you asked \"${current.question}\" and I answered: $text)"
    }

    companion object {
        private val CANCEL = setOf("cancel", "never mind", "nevermind", "forget it", "stop", "no", "leave it")
        private val NEW_COMMAND = Regex(
            """^(open|play|call|install|download|search|find|translate|send|message|whatsapp|set|turn|pause|resume|google|read|scan|extract|remember|forget)\b""",
            RegexOption.IGNORE_CASE)

        /** Short replies fill a slot; a verb-led instruction is a new command. */
        fun isSlotAnswer(text: String): Boolean {
            val words = text.split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (words.size > 6) return false
            if (NEW_COMMAND.containsMatchIn(text)) return false
            return true
        }

        /** Missing-slot detection for common commands. Returns question to resume-template. */
        fun missingSlot(raw: String): Pair<String, String>? {
            val text = CommandText.normalize(raw).trim().trimEnd('.', '?', '!')
            val lower = text.lowercase()
            return when {
                Regex("""^translate\s+(?:this|this page|my screen|this screen|this image|the screen|the page)$""")
                    .matches(lower) ->
                    "Which language should I translate this page into?" to
                        "translate this page into {answer}"
                lower in setOf("translate", "translate this") ->
                    "Which language should I translate this page into?" to
                        "translate this page into {answer}"
                lower in setOf("call", "phone", "call someone") ->
                    "Who should I call?" to "call {answer}"
                lower in setOf("play", "play music", "play a song", "play something") && lower != "play music" ->
                    "What should I play?" to "play {answer}"
                lower in setOf("install", "download", "install an app", "download an app") ->
                    "Which app should I install?" to "install {answer}"
                lower in setOf("search", "google", "search for", "look up") ->
                    "What should I search for?" to "search for {answer}"
                lower in setOf("open", "open an app", "launch") ->
                    "Which app should I open?" to "open {answer}"
                lower in setOf("send a message", "message", "whatsapp") ->
                    "Who should I message?" to "whatsapp {answer}"
                else -> null
            }
        }
    }
}
