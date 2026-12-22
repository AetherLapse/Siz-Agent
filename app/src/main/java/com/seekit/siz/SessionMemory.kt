package com.seekit.siz

/**
 * Same-session action/conversation memory.
 *
 * Bug it fixes: every wake created a brand-new chat thread and the thread was
 * released when the command finished, so the next command ("send it to him
 * instead", "what did I just ask you to do?") reached the planner/chat with
 * zero context. This keeps the recent commands AND their outcomes (actions,
 * answers, errors) in-process across wake sessions, and the service also
 * reuses the recent chat thread, so planner, search-answer and chat prompts
 * all see what was just asked and what actually happened.
 */
internal class SessionMemory(
    private val windowMs: Long = 60 * 60_000L,
    private val maxEntries: Int = 24,
) {
    data class Entry(val label: String, val text: String, val at: Long)

    private val entries = ArrayDeque<Entry>()

    @Synchronized
    fun record(label: String, text: String, at: Long = System.currentTimeMillis()) {
        val clean = text.replace(Regex("""\s+"""), " ").trim()
        if (clean.isEmpty()) return
        // Confirmation prompts and progress chatter are not outcomes.
        if (entries.lastOrNull()?.let { it.label == label && it.text == clean } == true) return
        entries.addLast(Entry(label, clean.take(500), at))
        prune(at)
    }

    @Synchronized
    fun clear() = entries.clear()

    private fun prune(now: Long) {
        while (entries.isNotEmpty() && now - entries.first().at > windowMs) entries.removeFirst()
        while (entries.size > maxEntries) entries.removeFirst()
    }

    /** Context block for planner/chat prompts; empty when nothing recent. */
    @Synchronized
    fun context(now: Long = System.currentTimeMillis()): String {
        prune(now)
        if (entries.isEmpty()) return ""
        return entries.joinToString("\n") { "${it.label}: ${it.text}" }
    }

    @Synchronized
    fun lastCommand(now: Long = System.currentTimeMillis()): String? {
        prune(now)
        return entries.lastOrNull { it.label == "User" }?.text
    }
}
