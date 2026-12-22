package com.seekit.siz

/**
 * Decides whether a phrase is a question about the world (needs current facts), small talk, or a phone action.
 *
 * "what's the price of Realme P4 Power" must go to search; "open the Play Store" must not; "how are you?"
 * must go to plain chat and never anywhere near a sources block. Pure Kotlin so the routing rule is
 * unit-tested rather than tuned by ear.
 */
object AnswerIntent {

    enum class Route { FACTUAL, CONVERSATIONAL, OTHER }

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

    /**
     * Small talk, identity/capability questions and opinions. These are answered by the chat prompt, which has
     * no sources block — routing them to search produced "I could not confirm" for "how are you?".
     * Patterns are specific phrases, not single words, so "can you open Chrome" stays an action.
     */
    private val conversational = Regex(
        """^(hi|hello|hey|yo|hola|namaste|good (morning|afternoon|evening|night))\b[^.?!]{0,24}[.?!]?$|""" +
            """\b(how are you|how're you|how is it going|how's it going|hows it going|what's up|whats up|""" +
            """how do you feel|are you (ok|okay|fine|happy|sad|tired|bored|real|an? ai|a robot|human)|""" +
            """who are you|what are you|your name|who (made|created|built) you|how old are you|where do you live|""" +
            """what can you do|what do you do|your (abilities|capabilities|features)|""" +
            """(can|do) you (check|read|see|access) my calendar|do you have access to my calendar|""" +
            """what do you think|do you (like|love|hate|prefer|believe)|your (opinion|favourite|favorite)|""" +
            """tell me a joke|make me laugh|say something (funny|nice|interesting)|""" +
            """thank(s| you)|thanks a lot|good (job|work)|well done|nice one|""" +
            """bye|goodbye|see you|talk later|i('m| am) (bored|tired|happy|sad|fine|good|okay|ok))\b""",
        RegexOption.IGNORE_CASE,
    )

    /** True for small talk / identity / opinion phrases that belong in plain chat, never in search. */
    fun isConversational(raw: String): Boolean {
        val text = raw.trim()
        if (text.isEmpty()) return false
        if (!conversational.containsMatchIn(text)) return false
        // "hey, open Chrome" is a greeting wrapped around an action; the action wins. Calendar-capability
        // questions are exempt so chat can answer them truthfully instead of the planner inventing access.
        if (deviceAction.containsMatchIn(text) && !text.contains("calendar", ignoreCase = true)) return false
        return true
    }

    /** True when the phrase asks for information the phone cannot already know. */
    fun looksFactual(raw: String): Boolean {
        val text = raw.trim()
        if (text.length < 4) return false
        // "what's up" / "how old are you" match fact words but are small talk about Siz herself.
        if (isConversational(text)) return false
        // Pure arithmetic is computed locally; sending it to search produced "I could not confirm".
        if (MathQuestion.expression(text) != null) return false
        if (!factSeeking.containsMatchIn(text)) return false
        // "what's playing" / "open chrome and search" are actions, not lookups.
        return !deviceAction.containsMatchIn(text)
    }

    /**
     * Routing for answer surfaces. [Route.OTHER] means "not an answer at all" (a phone action or unknown
     * phrasing): voice hands it to the planner, while in-app chat — which cannot run phone commands —
     * defaults it to conversational chat instead of search.
     */
    fun route(raw: String): Route = when {
        isConversational(raw) -> Route.CONVERSATIONAL
        looksFactual(raw) -> Route.FACTUAL
        else -> Route.OTHER
    }
}
