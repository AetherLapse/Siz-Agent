package com.seekit.siz

/**
 * Compact capability/toolset projection injected into the planner and chat prompts, generated from code so it
 * cannot drift from what Siz actually implements: planner actions come from [PlannerClient.ALLOWED_ACTIONS],
 * local commands from [ActionAliases.entries], recipe counts from [SkillCatalog], app routes from
 * [AppIntentRegistry]. Only the one-line semantics and hard limits are hand-written; an action added without
 * semantics still appears by name, so the model never refuses a real ability as impossible.
 *
 * Budget: [block] is capped at [MAX_CHARS] (~400 tokens at ~4 chars/token) and cached after first build.
 * It is built lazily at call time, never during class init, to avoid a PlannerClient <-> catalog init cycle.
 */
object CapabilityCatalog {

    const val MAX_CHARS = 1_600

    /**
     * One-line semantics for planner actions whose name is not self-explanatory (scroll_down needs none).
     * Keys must track [PlannerClient.ALLOWED_ACTIONS]; actions without an entry are listed by name alone.
     */
    internal val semantics: Map<String, String> = mapOf(
        "tap" to "tap visible label",
        "type_text" to "type literal text",
        "done" to "goal verified done",
        "ask_user" to "ask missing detail",
        "answer" to "informational reply",
        "play_media" to "play media query",
        "search_app" to "search inside app",
        "sms" to "SMS composer",
        "whatsapp" to "WhatsApp composer",
        "telegram" to "Telegram composer",
        "email" to "email composer",
        "settings" to "settings panel",
        "web_search" to "browser search",
        "play_store_search" to "Play Store search",
        "calendar_event" to "calendar composer",
        "share_text" to "share sheet",
        "media_control" to "play/pause/next/prev/stop",
        "volume" to "up/down/mute",
    )

    private val cached: String by lazy { build() }

    /** The always-on capability block for planner + chat system prompts. */
    fun block(): String = cached

    /**
     * System prompt for conversational chat (small talk, opinions, capability questions). Deliberately has no
     * sources block and forbids search-flavoured refusals — "how are you?" must never mention search.
     */
    fun chatSystemPrompt(): String =
        "You are Siz, a warm, calm Android assistant (she/her). Chat naturally and concisely, usually 1-3 " +
            "short sentences, no Markdown. This is conversation, not a lookup: never mention search, sources, " +
            "results, or that you could not confirm something. Never claim a phone action was performed. If " +
            "asked for a live/current figure you do not have, say so briefly and offer what you can do " +
            "instead. Answer capability questions only from the block below; if something is not listed " +
            "say plainly it is not available yet.\n\n" +
            block()

    private fun build(): String {
        val actions = PlannerClient.ALLOWED_ACTIONS.sorted()
            .joinToString(", ") { action -> semantics[action]?.let { "$action ($it)" } ?: action }
        val categories = SkillCatalog.all.groupingBy { it.category }.eachCount().entries
            .sortedByDescending { it.value }
            .joinToString(", ") { "${it.key} ${it.value}" }
        val text = buildString {
            append("SIZ CAPABILITIES (generated from code; trust this over assumptions):\n")
            append("Local instant commands (no model/network/tokens): ")
            append(ActionAliases.entries.size).append(" alias actions, arithmetic, direct intents, and ")
            append(SkillCatalog.all.size).append(" skill recipes (").append(categories)
            append(") across ").append(AppIntentRegistry.profiles.size).append(" known apps.\n")
            append("Planner actions (one per turn): ").append(actions).append(".\n")
            append("Answers: factual questions use web-search snippets; crypto prices use a live keyless feed; weather uses Open-Meteo (opt-in coarse location or saved city); calendar can be read today/tomorrow/week (opt-in, read-only) and events created via composer. Direct-action chains (e.g. YouTube copy link to WhatsApp) compose only from the registry and stop before send.\n")
            append(
                "Hard limits: foreground only, no background execution; messaging/calendar/sharing open a " +
                    "composer the user confirms (never claim sent/saved); calls/sensitive actions need " +
                    "confirmation; " +
                    "bring-your-own-key or local model."
            )
        }
        // Cap is a safety net if the action/recipe lists grow; test asserts the untruncated block fits.
        return if (text.length <= MAX_CHARS) text else text.take(MAX_CHARS - 1).trimEnd() + "\u2026"
    }
}
