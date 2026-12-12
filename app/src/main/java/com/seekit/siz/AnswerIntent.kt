package com.seekit.siz

/**
 * Decides whether a phrase is a question about the world (needs current facts) rather than a phone action.
 *
 * "what's the price of Realme P4 Power" must go to search; "open the Play Store" must not. Pure Kotlin so the
 * routing rule is unit-tested rather than tuned by ear.
 */
object AnswerIntent {

    private val factSeeking = Regex(
        """\b(price|prices|cost|how much|worth|rate|salary|weather|forecast|news|latest|current|today's|now|""" +
            """who is|who's|what is|what's|whats|when is|when's|where is|which is|release date|released|""" +
            """specs|specifications|review|reviews|score|stock|population|net worth|meaning|definition|""" +
            """difference between|compare|vs|versus|how many|how long|how far|how old)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val deviceAction = Regex(
        """\b(open|launch|tap|click|press|call|dial|message|text|reply|send|play|pause|scroll|swipe|screenshot|""" +
            """lock|torch|flashlight|brightness|volume|alarm|timer|navigate|directions|book|order|set)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** True when the phrase asks for information the phone cannot already know. */
    fun looksFactual(raw: String): Boolean {
        val text = raw.trim()
        if (text.length < 4) return false
        // Pure arithmetic is computed locally; sending it to search produced "I could not confirm".
        if (MathQuestion.expression(text) != null) return false
        if (!factSeeking.containsMatchIn(text)) return false
        // "what's playing" / "open chrome and search" are actions, not lookups.
        return !deviceAction.containsMatchIn(text)
    }
}
