package com.seekit.siz

/**
 * Short-term memory for a conversation, so Siz stops treating every utterance as the first one.
 *
 * The problem it solves: "what's the price of Realme P4 Power" then "and the 256GB variant?" used to reach the
 * planner as an unrelated sentence with no subject, and "play Why Not Me" then "pause it" had nothing to attach to.
 *
 * Bounded on purpose — a handful of turns and a short window. Anything older is not context, it is a guess.
 */
class ConversationMemory(
    private val windowMs: Long = 6 * 60 * 60_000L,
    private val maxTurns: Int = 12,
) {

    data class Turn(
        val phrase: String,
        val subject: String?,
        val detail: String,
        val at: Long,
    )

    private val turns = ArrayDeque<Turn>()

    fun record(phrase: String, subject: String?, detail: String, at: Long) {
        turns.addLast(Turn(phrase.trim(), subject?.trim()?.takeIf { it.isNotEmpty() }, detail, at))
        while (turns.size > maxTurns) turns.removeFirst()
    }

    fun clear() = turns.clear()

    fun snapshot(): List<Turn> = turns.toList()

    /** Restores a persisted transcript. Old turns are dropped so the window still means something. */
    fun restore(saved: List<Turn>, now: Long = System.currentTimeMillis()) {
        turns.clear()
        saved.filter { now - it.at <= windowMs }.takeLast(maxTurns).forEach { turns.addLast(it) }
    }

    private fun live(now: Long): List<Turn> = turns.filter { now - it.at <= windowMs }

    fun lastSubject(now: Long): String? = live(now).lastOrNull()?.subject

    /**
     * Turns a follow-up into something answerable on its own.
     * "and the 256GB variant?" → "Realme P4 Power 256GB variant"
     * "what's its price?" → "what's the price of Realme P4 Power"
     */
    fun expand(phrase: String, now: Long): String {
        val text = phrase.trim()
        val subject = lastSubject(now) ?: return text

        ELLIPTICAL.find(text)?.let { match ->
            val rest = text.substring(match.range.last + 1)
                .trim()
                .trimEnd('?', '!', '.')
                .removePrefix("the ")
                .trim()
            if (rest.isEmpty()) return text
            return "$subject $rest".trim()
        }

        if (!PRONOUN.containsMatchIn(text)) return text
        val replaced = text.replace(PRONOUN) { match ->
            if (match.value.equals("its", true)) "$subject's" else subject
        }
        return replaced.replace(Regex("""\s+"""), " ").trim()
    }

    /** One compact line for the planner prompt. Empty when there is nothing recent. */
    fun contextLine(now: Long): String {
        val recent = live(now)
        if (recent.isEmpty()) return ""
        return recent.joinToString(" | ") { turn ->
            val subject = turn.subject?.let { " about $it" } ?: ""
            "${turn.phrase.take(70)}$subject → ${turn.detail.take(60)}"
        }
    }

    private companion object {
        val ELLIPTICAL = Regex("""^(and|also|what about|how about|what of|same for)\b""", RegexOption.IGNORE_CASE)
        val PRONOUN = Regex("""\b(its|it|this|that|these|those|them|they)\b""", RegexOption.IGNORE_CASE)
    }
}

/**
 * Finds the thing a question is about, so the next follow-up has something to hang on.
 * "what's the price of Realme P4 Power?" → "Realme P4 Power".
 */
object QuestionSubject {

    private val leads = listOf(
        "what's the price of", "what is the price of", "how much is", "how much does", "how much do",
        "what's the cost of", "what is the cost of", "what's the", "what is the", "what are the",
        "who is", "who's", "when is", "when's", "where is", "which is", "tell me about",
        "what about", "how about", "and", "also",
    )
    private val tails = listOf(" cost", " costs", " price", " prices", " worth", "?")

    fun of(phrase: String): String? {
        var text = phrase.trim().trimEnd('?', '!', '.').trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase()
        // Longest match first, and only one: "what's the price of" also starts with "what's the".
        val lead = leads.sortedByDescending { it.length }.firstOrNull { lower.startsWith(it) }
        if (lead != null) text = text.substring(lead.length).trim().removePrefix("the ").trim()
        tails.forEach { tail ->
            if (text.lowercase().endsWith(tail)) {
                text = text.dropLast(tail.length).trim()
            }
        }
        text = text.trim().trimEnd('?', '!', '.', ',')
        return text.takeIf { it.length in 2..60 && it.split(' ').size <= 8 }
    }
}
