package com.seekit.siz

/**
 * Strips model plumbing out of answers.
 *
 * The DeepSeek planner sometimes returns the safety classifier's own annotations inline — literally
 * `<ds_safety>[用户未成年]否[分类]其他…</ds_safety>Safe` — and that ended up inside the answer card, in Chinese,
 * as the reply to "hi". Those blocks are not part of the answer and must never reach the user.
 */
object AnswerSanitizer {

    private val safetyBlock = Regex("""<ds_safety>.*?(</ds_safety>|$)""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val controlTags = Regex("""<[|｜][^>]*[|｜]>""")
    private val otherTags = Regex("""</?(ds_safety|safety|ds_think|think)>""", RegexOption.IGNORE_CASE)
    private val churn = Regex("""[ \t]{2,}""")

    fun clean(raw: String): String {
        var text = raw.replace(safetyBlock, "")
        text = text.replace(controlTags, "")
        text = text.replace(otherTags, "")
        text = text.split('\n').joinToString("\n") { it.trimEnd() }
        text = churn.replace(text, " ")
        return text.trim()
    }

    /** True when the answer, after cleaning, is too damaged to show and should be replaced by a plain reply. */
    fun isDegraded(cleaned: String): Boolean {
        if (cleaned.isBlank()) return true
        // "Hi! How can" — a fragment that stops mid-sentence where the safety block was removed.
        return !cleaned.last().let { it in ".!?…\"')" } && cleaned.split(" ").size <= 4
    }

    /**
     * Best effort answer for the user: the cleaned text, or a short natural reply when the model's output was
     * mostly plumbing.
     */
    fun usable(raw: String, fallback: String = "Hey — what do you need?"): String {
        val cleaned = clean(raw)
        // Short, unpunctuated results (numbers, device states, song titles) are often complete.
        val damaged = safetyBlock.containsMatchIn(raw) || controlTags.containsMatchIn(raw) || otherTags.containsMatchIn(raw)
        return if (cleaned.isBlank() || (damaged && isDegraded(cleaned))) fallback else cleaned
    }
}
