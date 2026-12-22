package com.seekit.siz

/**
 * One place that decides which brain handles an utterance.
 *
 * Order, cheapest first:
 *   1. alias/fuzzy match      — instant, offline, covers the common action phrases
 *   2. scripted plan          — "open WhatsApp and tap search" parsed locally
 *   3. planner (DeepSeek)     — only for long or compound commands, or when nothing local matched
 *   4. Jev                    — retired; kept behind [RouterFlags.USE_JEV] so it can be switched back on
 *
 * Jev is off. It cost a network round-trip to classify a phrase the alias table can answer in microseconds, and
 * its categories still had to be sanity-checked by [JevRoutePolicy] afterwards.
 */
object RouterFlags {
    /**
     * Master switch for the Jev classifier.
     *
     * `false` = Siz never contacts Jev. The client and its route policy stay in the tree so the decision is one
     * constant to reverse, not a revert.
     */
    const val USE_JEV = false
}

object CommandRouter {

    enum class Kind { ALIAS, PLAN, PLANNER, JEV, SINGLE }

    data class Decision(
        val kind: Kind,
        val command: VoiceCommand? = null,
        val extension: ExtensionCommand? = null,
        val plan: List<VoiceCommand> = emptyList(),
        val alias: String? = null,
        val score: Double = 0.0,
        val note: String = "",
    )

    /**
     * Decide the tier for [text] once the extension and direct parsers have missed.
     *
     * @param plannerConfigured whether a DeepSeek key is present
     * @param jevConfigured whether a Jev key is present (ignored unless [RouterFlags.USE_JEV])
     */
    fun decide(text: String, plannerConfigured: Boolean, jevConfigured: Boolean): Decision {
        val trimmed = CommandText.normalize(text).trim().trimEnd('.', '?', '!')
        if (trimmed.isBlank()) return Decision(Kind.SINGLE, note = "empty utterance")

        // Additional context (copy link/send/share/then) = chain: planner
        // composes direct actions. Plain search never reaches here; it is
        // handled earlier as a quick direct action.
        if (ChainRouting.hasAdditionalContext(trimmed) && plannerConfigured) {
            return Decision(Kind.PLANNER, note = "additional context chain")
        }

        // 1. Alias / fuzzy — primary matcher for actions.
        ActionAliases.match(trimmed)?.let { match ->
            return when (val target = match.entry.action) {
                is ActionAliases.Target.Command ->
                    Decision(Kind.ALIAS, command = target.command, alias = match.canonical, score = match.score,
                        note = "alias ${match.entry.id} (${"%.2f".format(match.score)})")
                is ActionAliases.Target.Extension ->
                    Decision(Kind.ALIAS, extension = target.command, alias = match.canonical, score = match.score,
                        note = "alias ${match.entry.id} (${"%.2f".format(match.score)})")
            }
        }

        // 2. Scripted multi-step plan, parsed entirely on device.
        val plan = CommandParser.plan(trimmed)
        if (plan.isNotEmpty()) return Decision(Kind.PLAN, plan = plan, note = "${plan.size} local steps")

        // 3. Jev, only when explicitly enabled.
        if (RouterFlags.USE_JEV && jevConfigured) {
            return Decision(Kind.JEV, note = "jev enabled")
        }

        // 4. Planner: for genuinely complex phrasing, or as the last resort when a key exists.
        val complex = ActionAliases.isComplex(trimmed)
        if (plannerConfigured) {
            val why = if (complex) "complex phrase" else "no local match"
            return Decision(Kind.PLANNER, note = why)
        }

        // 5. Nothing else — hand it to the single-step parser (it degrades to a question).
        return Decision(Kind.SINGLE, note = "local single step")
    }
}
