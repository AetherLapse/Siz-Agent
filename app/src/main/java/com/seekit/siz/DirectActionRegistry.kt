package com.seekit.siz

/**
 * The single catalogue of actions a planner may compose into a chain.
 *
 * Why this exists: today the planner surface is three overlapping lists that can drift —
 * [VoiceCommand] (local screen steps), [DirectAction] (intent-based actions) and the
 * `ALLOWED_ACTIONS` set inside PlannerClient. This registry projects all three into one
 * declarative table where every entry states its parameters, precondition, postcondition,
 * how completion is verified, and whether execution must stop for user confirmation
 * before committing. The planner composes *only* registry entries; anything else is
 * rejected by [DirectActionRegistry.validate] before it reaches an executor.
 *
 * New composite actions that no single existing command covers:
 *  - `youtube_search(query, mode=play|copy_link)` — search YouTube, take the first
 *    relevant result, then either play it or copy its link to the clipboard.
 *  - `verify_clipboard(expected_contains?)` — read the clipboard back and check it,
 *    binding the verified value to `$clipboard`.
 *  - `whatsapp_open_chat(contact)` — open the named contact's WhatsApp chat.
 *  - `whatsapp_send(text)` — type [text] into the open chat and stop before committing;
 *    the send itself only happens after explicit user confirmation.
 *
 * That makes chains like the following representable and checkable up front:
 *   youtube_search(query="paper rings", mode=copy_link)
 *   verify_clipboard(expected_contains="youtube")
 *   whatsapp_open_chat(contact="Krishna Raj")
 *   whatsapp_send(text=$clipboard)            // stops for confirmation before sending
 *
 * Pure Kotlin on purpose: no android.* imports, so it is covered by `testDebugUnitTest`.
 * Executors (intents, accessibility, clipboard) live elsewhere and report back through
 * [ActionReceipt]; [DirectActionRegistry.decideAfterReceipts] turns receipts into the
 * next move (continue / await confirmation / replan / stop / complete).
 */

enum class ParamType { TEXT, ENUM, INTEGER, BOOLEAN }

data class ActionParam(
    val name: String,
    val type: ParamType = ParamType.TEXT,
    val required: Boolean = true,
    /** Allowed wire values when [type] is [ParamType.ENUM]. */
    val allowedValues: List<String> = emptyList(),
    val description: String = "",
)

/**
 * Whether an executor may commit the action on its own.
 *
 * [STOP_BEFORE_COMMIT] means: prepare everything (open the chat, fill the compose box,
 * show the review screen) and then stop. The committing step — sending, calling,
 * saving — happens only after the user explicitly confirms that step.
 */
enum class Confirmation { NONE, STOP_BEFORE_COMMIT }

/** A `$variable` an action binds for later steps, optionally only for given param values. */
data class ProducedVariable(
    val name: String,
    /** Param values that must hold for the variable to be bound, e.g. `mode=copy_link`. */
    val whenParams: Map<String, String> = emptyMap(),
)

data class RegistryEntry(
    val name: String,
    val params: List<ActionParam> = emptyList(),
    val precondition: String,
    val postcondition: String,
    /** How an executor proves the postcondition; "intent accepted" is never proof. */
    val verify: String,
    val confirmation: Confirmation = Confirmation.NONE,
    val produces: List<ProducedVariable> = emptyList(),
    /**
     * Names this entry answers to in PlannerClient's `ALLOWED_ACTIONS`.
     * Empty = local-only (alias/parser surface), not offered to the planner.
     * Most entries map 1:1; `swipe` covers the four legacy `swipe_*` names.
     */
    val plannerNames: List<String> = listOf(name),
    val description: String = "",
) {
    fun param(name: String): ActionParam? = params.firstOrNull { it.name == name }
}

/** One step of a planner-composed chain. Arg values may reference `$variables`. */
data class ActionInvocation(
    val name: String,
    val args: Map<String, String> = emptyMap(),
)

data class ActionChain(val steps: List<ActionInvocation>)

enum class ChainErrorCode {
    EMPTY_CHAIN,
    TOO_MANY_STEPS,
    UNKNOWN_ACTION,
    MISSING_PARAM,
    UNKNOWN_PARAM,
    BLANK_PARAM,
    INVALID_ENUM_VALUE,
    INVALID_INTEGER,
    INVALID_BOOLEAN,
    UNBOUND_VARIABLE,
    PRECONDITION_UNMET,
}

data class ChainError(
    val stepIndex: Int,
    val action: String,
    val code: ChainErrorCode,
    val detail: String,
)

sealed interface ChainValidation {
    data object Valid : ChainValidation
    data class Invalid(val errors: List<ChainError>) : ChainValidation
    val isValid: Boolean get() = this is Valid
}

// ReceiptStatus is declared once in AgentHarness.kt (VERIFIED, FAILED,
// UNVERIFIED, BLOCKED, INFO); registry receipts use VERIFIED/FAILED.

/**
 * What an executor reports after attempting one step.
 *
 * [ReceiptStatus.VERIFIED] means the entry's verify check actually passed — not that an
 * intent was accepted. [outputs] carries bound variable values (e.g. `clipboard` to the
 * copied link); outputs on a FAILED receipt are ignored. Set [retryable] to false for
 * failures replanning cannot fix, e.g. the user declined a confirmation.
 */
data class ActionReceipt(
    val stepIndex: Int,
    val action: String,
    val status: ReceiptStatus,
    val detail: String = "",
    val outputs: Map<String, String> = emptyMap(),
    val retryable: Boolean = true,
)

enum class ReplanDecision {
    /** Execute [ReplanOutcome.nextStepIndex]. */
    CONTINUE,

    /** Next step is stop-before-commit and not yet confirmed; ask the user first. */
    AWAIT_CONFIRMATION,

    /** Last step failed but may succeed another way; ask the planner for a revised tail. */
    REPLAN,

    /** Give up: unretryable failure, replan budget spent, or a protocol violation. */
    STOP,

    /** Every step verified; the goal chain is done. */
    COMPLETE,
}

data class ReplanOutcome(
    val decision: ReplanDecision,
    val nextStepIndex: Int? = null,
    val reason: String = "",
)

enum class YoutubeSearchMode(val wire: String) {
    PLAY("play"),
    COPY_LINK("copy_link"),
}

object DirectActionRegistry {

    /** Planner control verbs: they end or pause a chain, they are not registry actions. */
    val plannerControlActions: Set<String> = setOf("done", "ask_user", "answer")

    const val MAX_CHAIN_STEPS = 12

    /** Default replan budget, aligned with PlannerLoopGuard's allowedReplans. */
    const val DEFAULT_MAX_REPLANS = 2

    private val variableRef = Regex("""\$([a-z][a-z0-9_]*)""")

    // ------------------------------------------------------------------ entries

    private fun param(
        name: String,
        required: Boolean = true,
        type: ParamType = ParamType.TEXT,
        allowed: List<String> = emptyList(),
        description: String = "",
    ) = ActionParam(name, type, required, allowed, description)

    private fun entry(
        name: String,
        precondition: String,
        postcondition: String,
        verify: String,
        params: List<ActionParam> = emptyList(),
        confirmation: Confirmation = Confirmation.NONE,
        produces: List<ProducedVariable> = emptyList(),
        plannerNames: List<String> = listOf(name),
        description: String = "",
    ) = RegistryEntry(name, params, precondition, postcondition, verify, confirmation, produces, plannerNames, description)

    val entries: List<RegistryEntry> = listOf(
        // ---- new composite actions -------------------------------------------
        entry(
            name = "youtube_search",
            params = listOf(
                param("query", description = "what to search YouTube for"),
                param("mode", type = ParamType.ENUM, allowed = listOf("play", "copy_link"),
                    description = "play the first relevant result, or copy its link"),
            ),
            precondition = "YouTube is installed or reachable; query is non-blank",
            postcondition = "mode=play: the first relevant result is playing in YouTube. " +
                "mode=copy_link: that result's watch link is on the clipboard, bound to \$clipboard",
            verify = "mode=play: playback evidence (music audio active / Pause control in YouTube), " +
                "not merely the results screen. mode=copy_link: clipboard read back contains a " +
                "youtube watch URL for the chosen result",
            produces = listOf(ProducedVariable("clipboard", whenParams = mapOf("mode" to "copy_link"))),
            description = "Search YouTube and play the first relevant result, or copy its link",
        ),
        entry(
            name = "google_search",
            params = listOf(
                param("query", description = "what to search Google for"),
                param("mode", type = ParamType.ENUM, allowed = listOf("search", "copy_link"),
                    description = "search only, or search and copy the Google search link"),
            ),
            precondition = "Query is non-blank",
            postcondition = "Google results page for the query is visible. " +
                "mode=copy_link: the Google search URL is on the clipboard, bound to \$clipboard",
            verify = "Results page read back (query + result tabs, not still editing). " +
                "mode=copy_link: clipboard read back equals the Google search URL",
            produces = listOf(ProducedVariable("clipboard", whenParams = mapOf("mode" to "copy_link"))),
            description = "Search Google, optionally copying the search link for a chain",
        ),
        entry(
            name = "verify_clipboard",
            params = listOf(
                param("expected_contains", required = false,
                    description = "substring the clipboard must contain, case-insensitive"),
            ),
            precondition = "A previous step (or the user) put text on the clipboard",
            postcondition = "Clipboard holds non-blank text matching expected_contains when given; " +
                "the verified value is bound to \$clipboard",
            verify = "Clipboard read back directly; blank or non-matching content is FAILED, never assumed",
            produces = listOf(ProducedVariable("clipboard")),
            description = "Read the clipboard back and check it before anything uses it",
        ),
        entry(
            name = "whatsapp_open_chat",
            params = listOf(param("contact", description = "contact name as saved, e.g. Krishna Raj")),
            precondition = "WhatsApp is installed and the contact exists / resolves unambiguously",
            postcondition = "WhatsApp is foreground with that contact's chat open and the message box focused",
            verify = "Foreground package is WhatsApp and the visible chat title matches the contact; " +
                "an ambiguous contact match is FAILED, not a guess",
            produces = listOf(ProducedVariable("whatsapp_contact")),
            description = "Open a named contact's WhatsApp chat",
        ),
        entry(
            name = "whatsapp_send",
            params = listOf(param("text", description = "message text, may be \$clipboard")),
            precondition = "whatsapp_open_chat verified earlier in this chain; text is non-blank once resolved",
            postcondition = "After user confirmation only: the message is sent in the open chat. " +
                "Before confirmation the text sits unsent in the message box",
            verify = "Before commit: message box contains exactly the resolved text. After the confirmed " +
                "send: the message appears in the chat history",
            confirmation = Confirmation.STOP_BEFORE_COMMIT,
            description = "Put text in the open WhatsApp chat and stop for confirmation before sending",
        ),

        entry(
            name = "create_artifact",
            params = listOf(
                param("title", description = "artifact title / file name"),
                param("content", description = "full text content you composed"),
                param("format", required = false, type = ParamType.ENUM,
                    allowed = listOf("md", "txt", "html", "csv", "json", "ics")),
            ),
            precondition = "Content is composed and non-blank; no app needs to be open",
            postcondition = "A file exists in Siz's workspace and its name is bound to \$artifact",
            verify = "File written and read back with non-zero size; progress shown as a background job",
            produces = listOf(ProducedVariable("artifact")),
            description = "Create a document/note/draft file in Siz's workspace (background job with progress)",
        ),

        // ---- screen steps (VoiceCommand / planner) ---------------------------
        entry("open_app", "App is installed", "App is foreground",
            "Foreground package matches the app",
            params = listOf(param("app", description = "app name"))),
        entry("tap", "Label is visible on the current screen", "The control was activated",
            "Screen changed or the control's effect is visible; a tap with no visible change is unverified",
            params = listOf(param("label", description = "exact visible label"))),
        entry("long_press", "Label is visible on the current screen", "Long-press menu/action appeared",
            "A context menu or selection state is visible",
            params = listOf(param("label", description = "exact visible label"))),
        entry("type_text", "An editable field is focused", "Field contains the text",
            "Field read back contains the typed text",
            params = listOf(param("text"))),
        entry("submit", "A form/search field is filled", "The form was submitted",
            "Results/next screen visible, or the field cleared",
            ),
        entry("scroll_down", "Screen is scrollable", "Content scrolled down",
            "Visible labels changed"),
        entry("scroll_up", "Screen is scrollable", "Content scrolled up",
            "Visible labels changed"),
        entry("swipe", "Screen accepts swipes", "Content swiped in the given direction",
            "Visible labels changed",
            params = listOf(param("direction", type = ParamType.ENUM,
                allowed = listOf("up", "down", "left", "right"))),
            plannerNames = listOf("swipe_up", "swipe_down", "swipe_left", "swipe_right")),
        entry("back", "None", "Previous screen shown", "Foreground screen changed"),
        entry("home", "None", "Launcher shown", "Foreground package is the launcher"),
        entry("recents", "None", "Recents overview shown", "Recents UI visible"),
        entry("notifications", "None", "Notification shade open", "Shade visible"),
        entry("quick_settings", "None", "Quick settings open", "Quick settings tiles visible"),
        entry("screenshot", "User explicitly asked for a screenshot", "Screenshot captured",
            "System screenshot confirmation / file exists"),
        entry("lock_screen", "User explicitly asked to lock", "Screen locked",
            "Device reports locked / screen off"),
        entry("wait", "None", "Waited the requested time", "Elapsed time reached the request",
            params = listOf(param("milliseconds", type = ParamType.INTEGER)),
            plannerNames = emptyList()),

        // ---- direct intent actions (DirectAction / planner) ------------------
        entry("play_media", "A player for the provider is installed",
            "Matching media is playing (or the provider's results are shown awaiting a tap)",
            "Music audio active; opening a search screen alone is not playback",
            params = listOf(param("query"), param("app", required = false,
                description = "provider, e.g. spotify, youtube"))),
        entry("search_app", "Provider has a verified search intent",
            "Provider shows results for the query",
            "Foreground package is the provider and results are visible",
            params = listOf(param("query"), param("app", required = false))),
        entry("web_search", "A browser/search handler exists", "Web results for the query are shown",
            "Browser foreground with the query visible",
            params = listOf(param("query"))),
        entry("navigate", "Maps/navigation handler exists", "Navigation to the destination started",
            "Maps foreground showing the route/destination",
            params = listOf(param("destination"))),
        entry("dial", "Number is dialable", "Dialler open with the number filled; no call placed",
            "Dialler foreground showing the number",
            params = listOf(param("number")),
            confirmation = Confirmation.STOP_BEFORE_COMMIT),
        entry("sms", "Number is textable", "SMS compose open with recipient and message; nothing sent",
            "Compose screen shows the recipient and message",
            params = listOf(param("recipient"), param("message", required = false)),
            confirmation = Confirmation.STOP_BEFORE_COMMIT),
        entry("whatsapp", "WhatsApp installed; recipient is a phone number",
            "WhatsApp chat open with the message prefilled; nothing sent. " +
                "Prefer whatsapp_open_chat + whatsapp_send for named contacts",
            "WhatsApp foreground, correct chat, message box contains the text",
            params = listOf(param("recipient", description = "phone number"),
                param("message", required = false)),
            confirmation = Confirmation.STOP_BEFORE_COMMIT),
        entry("telegram", "Telegram installed", "Telegram chat open; message not sent",
            "Telegram foreground on the right chat",
            params = listOf(param("recipient", description = "username without @"),
                param("message", required = false)),
            confirmation = Confirmation.STOP_BEFORE_COMMIT),
        entry("email", "Mail handler exists", "Compose open with recipient/subject/body; nothing sent",
            "Compose screen shows the filled fields",
            params = listOf(param("recipient"), param("subject", required = false),
                param("message", required = false)),
            confirmation = Confirmation.STOP_BEFORE_COMMIT),
        entry("set_alarm", "Clock app accepts alarm intents", "Alarm requested from the Clock app",
            "Clock app accepted the intent; scheduling itself is not directly observable",
            params = listOf(param("time", description = "natural time, e.g. 7:30 am"))),
        entry("set_timer", "Clock app accepts timer intents", "Timer requested from the Clock app",
            "Clock app accepted the intent; countdown itself is not directly observable",
            params = listOf(param("duration", description = "natural duration, e.g. 10 minutes"))),
        entry("open_url", "URL is http(s)", "URL open in its handler app",
            "Handler foreground showing the page",
            params = listOf(param("url"))),
        entry("camera", "Camera app exists", "Camera open in the requested mode",
            "Camera foreground",
            params = listOf(param("mode", required = false, type = ParamType.ENUM,
                allowed = listOf("photo", "video")))),
        entry("settings", "None", "Requested settings panel open",
            "Settings foreground on the panel",
            params = listOf(param("panel", required = false,
                description = "wifi, bluetooth, display, sound, notification, battery"))),
        entry("play_store_search", "Play Store installed", "Play Store results for the query",
            "Play Store foreground with results",
            params = listOf(param("query"))),
        entry("calendar_event", "Calendar app exists",
            "Event editor open for review; nothing saved yet",
            "Editor shows the title",
            params = listOf(param("title")),
            confirmation = Confirmation.STOP_BEFORE_COMMIT),
        entry("share_text", "Text is non-blank", "Share sheet open; nothing shared yet",
            "Share sheet visible",
            params = listOf(param("text")),
            confirmation = Confirmation.STOP_BEFORE_COMMIT),
        entry("media_control", "A media session is active", "Active player obeyed the control",
            "Playback state/audio activity matches the control",
            params = listOf(param("control", type = ParamType.ENUM,
                allowed = listOf("play", "pause", "play_pause", "next", "previous", "stop")))),
        entry("volume", "None", "Music volume moved as requested",
            "Stream volume read back changed (or mute state matches)",
            params = listOf(param("direction", type = ParamType.ENUM,
                allowed = listOf("up", "down", "mute", "unmute")))),

        // ---- local-only projections (ExtensionCommand / audio / profiles) ----
        entry("app_info", "App is installed", "App info screen open", "Settings shows the app",
            params = listOf(param("app")), plannerNames = emptyList()),
        entry("call", "Recipient resolves to a number", "Call placed to the recipient",
            "Telecom reports an outgoing call to the number",
            params = listOf(param("recipient"),
                param("sim_slot", required = false, type = ParamType.INTEGER)),
            confirmation = Confirmation.STOP_BEFORE_COMMIT, plannerNames = emptyList()),
        entry("brightness", "Siz may write system settings", "Brightness set to the percent",
            "Setting read back equals the request",
            params = listOf(param("percent", type = ParamType.INTEGER)), plannerNames = emptyList()),
        entry("rotation", "Siz may write system settings", "Auto-rotation matches the request",
            "Setting read back matches",
            params = listOf(param("enabled", type = ParamType.BOOLEAN)), plannerNames = emptyList()),
        entry("torch", "Device has a flash", "Torch matches the request",
            "Camera torch callback / state read back",
            params = listOf(param("enabled", type = ParamType.BOOLEAN)), plannerNames = emptyList()),
        entry("battery", "None", "Battery level known", "Level read from the battery intent",
            plannerNames = emptyList()),
        entry("read_notifications", "Notification access granted", "Notifications read/summarised",
            "Listener returned the active notifications",
            params = listOf(param("summarize", type = ParamType.BOOLEAN)), plannerNames = emptyList()),
        entry("reply_notification", "A replyable notification from the sender exists",
            "Reply sent via the notification's remote input",
            "Remote input accepted the reply",
            params = listOf(param("sender"), param("text")),
            confirmation = Confirmation.STOP_BEFORE_COMMIT, plannerNames = emptyList()),
        entry("describe_screen", "Screen content is readable", "Screen described to the user",
            "Accessibility/OCR snapshot produced text",
            params = listOf(param("language", required = false)), plannerNames = emptyList()),
        entry("instagram_profile", "Instagram installed or web fallback", "Profile open",
            "Instagram/browser foreground on the profile",
            params = listOf(param("username")), plannerNames = emptyList()),
        entry("audio_set_percent", "None", "Music volume at the percent",
            "Stream index read back equals the converted percent",
            params = listOf(param("percent", type = ParamType.INTEGER)), plannerNames = emptyList()),
        entry("audio_step_percent", "None", "Music volume stepped by the signed percent",
            "Stream index read back equals the target",
            params = listOf(param("delta", type = ParamType.INTEGER)), plannerNames = emptyList()),
        entry("audio_mute", "None", "Music stream mute state matches",
            "isStreamMute read back matches",
            params = listOf(param("muted", type = ParamType.BOOLEAN)), plannerNames = emptyList()),
        entry("ringer_mode", "Do Not Disturb does not block the change", "Ringer mode matches",
            "Ringer mode read back matches",
            params = listOf(param("mode", type = ParamType.ENUM,
                allowed = listOf("normal", "vibrate", "silent"))), plannerNames = emptyList()),
    )

    private val byName: Map<String, RegistryEntry> = entries.associateBy { it.name }

    val names: Set<String> get() = byName.keys

    /** Every name PlannerClient may accept: registry planner names + control verbs. */
    val plannerAllowedNames: Set<String> =
        entries.flatMap { it.plannerNames }.toSet() + plannerControlActions

    fun get(name: String): RegistryEntry? = byName[name.trim().lowercase()]

    // ------------------------------------------------------------- builders

    fun youtubeSearch(query: String, mode: YoutubeSearchMode): ActionInvocation =
        ActionInvocation("youtube_search", mapOf("query" to query, "mode" to mode.wire))

    fun googleSearch(query: String, copyLink: Boolean): ActionInvocation =
        ActionInvocation("google_search", mapOf("query" to query, "mode" to if (copyLink) "copy_link" else "search"))

    fun verifyClipboard(expectedContains: String? = null): ActionInvocation =
        ActionInvocation(
            "verify_clipboard",
            if (expectedContains.isNullOrBlank()) emptyMap()
            else mapOf("expected_contains" to expectedContains),
        )

    fun whatsappOpenChat(contact: String): ActionInvocation =
        ActionInvocation("whatsapp_open_chat", mapOf("contact" to contact))

    fun whatsappSend(text: String): ActionInvocation =
        ActionInvocation("whatsapp_send", mapOf("text" to text))

    // ------------------------------------------------------------ validation

    /**
     * Check a planner-composed chain before anything executes: only registry actions,
     * known/required/typed params, `$variables` bound by an earlier step (or declared in
     * [initialVariables]), and ordering preconditions such as whatsapp_send needing an
     * earlier whatsapp_open_chat.
     *
     * Enum/integer/boolean checks are skipped for values containing a `$variable`;
     * re-validate the resolved chain (see [resolveArgs]) before executing such a step.
     */
    fun validate(
        chain: ActionChain,
        initialVariables: Set<String> = emptySet(),
    ): ChainValidation {
        val errors = mutableListOf<ChainError>()
        if (chain.steps.isEmpty()) {
            return ChainValidation.Invalid(
                listOf(ChainError(-1, "", ChainErrorCode.EMPTY_CHAIN, "chain has no steps"))
            )
        }
        if (chain.steps.size > MAX_CHAIN_STEPS) {
            errors += ChainError(-1, "", ChainErrorCode.TOO_MANY_STEPS,
                "${chain.steps.size} steps exceeds the $MAX_CHAIN_STEPS step limit")
        }

        val bound = initialVariables.toMutableSet()
        var whatsappChatOpen = false

        chain.steps.forEachIndexed { index, step ->
            val name = step.name.trim().lowercase()
            val entry = byName[name]
            if (entry == null) {
                errors += ChainError(index, step.name, ChainErrorCode.UNKNOWN_ACTION,
                    "'${step.name}' is not in the registry; the planner may compose registry actions only")
                return@forEachIndexed
            }

            for (key in step.args.keys) {
                if (entry.param(key) == null) {
                    errors += ChainError(index, name, ChainErrorCode.UNKNOWN_PARAM,
                        "$name has no param '$key' (has: ${entry.params.joinToString { it.name }})")
                }
            }
            for (param in entry.params) {
                val value = step.args[param.name]
                if (value == null) {
                    if (param.required) {
                        errors += ChainError(index, name, ChainErrorCode.MISSING_PARAM,
                            "$name requires param '${param.name}'")
                    }
                    continue
                }
                if (value.isBlank()) {
                    errors += ChainError(index, name, ChainErrorCode.BLANK_PARAM,
                        "$name param '${param.name}' is blank")
                    continue
                }
                if (!value.contains('$')) {
                    when (param.type) {
                        ParamType.ENUM -> if (value !in param.allowedValues) {
                            errors += ChainError(index, name, ChainErrorCode.INVALID_ENUM_VALUE,
                                "$name param '${param.name}' must be one of ${param.allowedValues}, was '$value'")
                        }
                        ParamType.INTEGER -> if (value.trim().toIntOrNull() == null) {
                            errors += ChainError(index, name, ChainErrorCode.INVALID_INTEGER,
                                "$name param '${param.name}' must be an integer, was '$value'")
                        }
                        ParamType.BOOLEAN -> if (value.trim().lowercase() !in setOf("true", "false")) {
                            errors += ChainError(index, name, ChainErrorCode.INVALID_BOOLEAN,
                                "$name param '${param.name}' must be true or false, was '$value'")
                        }
                        ParamType.TEXT -> Unit
                    }
                }
            }

            for (value in step.args.values) {
                for (match in variableRef.findAll(value)) {
                    val variable = match.groupValues[1]
                    if (variable !in bound) {
                        errors += ChainError(index, name, ChainErrorCode.UNBOUND_VARIABLE,
                            "\$$variable is not bound by an earlier step")
                    }
                }
            }

            if (name == "whatsapp_send" && !whatsappChatOpen) {
                errors += ChainError(index, name, ChainErrorCode.PRECONDITION_UNMET,
                    "whatsapp_send needs a verified whatsapp_open_chat earlier in the chain")
            }

            // Bind this step's outputs for later steps only.
            if (name == "whatsapp_open_chat") whatsappChatOpen = true
            for (produced in entry.produces) {
                if (produced.whenParams.all { (key, expected) -> step.args[key] == expected }) {
                    bound += produced.name
                }
            }
        }

        return if (errors.isEmpty()) ChainValidation.Valid else ChainValidation.Invalid(errors)
    }

    // ------------------------------------------------- variables and receipts

    /** Variables bound so far, from VERIFIED receipts only; later bindings win. */
    fun boundVariables(receipts: List<ActionReceipt>): Map<String, String> =
        receipts.filter { it.status == ReceiptStatus.VERIFIED }
            .fold(emptyMap()) { acc, receipt -> acc + receipt.outputs }

    /**
     * Substitute `$variables` in a step's args. Returns null if any referenced variable
     * is unbound — the step must not execute with a literal `$clipboard` in it.
     */
    fun resolveArgs(step: ActionInvocation, variables: Map<String, String>): Map<String, String>? {
        var unbound = false
        val resolved = step.args.mapValues { (_, value) ->
            variableRef.replace(value) { match ->
                val replacement = variables[match.groupValues[1]]
                if (replacement == null) {
                    unbound = true
                    match.value
                } else replacement
            }
        }
        return if (unbound) null else resolved
    }

    /**
     * Decide the next move for [chain] given the receipts of the current attempt.
     *
     * Receipts must be the sequential prefix of the chain (step 0, 1, 2, ...). On
     * [ReplanDecision.REPLAN] the caller asks the planner for a revised remaining chain
     * and starts a fresh receipt list for it, carrying [replansUsed] forward.
     * A stop-before-commit step that somehow verified without being in
     * [confirmedSteps] is a protocol violation and stops the chain.
     */
    fun decideAfterReceipts(
        chain: ActionChain,
        receipts: List<ActionReceipt>,
        confirmedSteps: Set<Int> = emptySet(),
        replansUsed: Int = 0,
        maxReplans: Int = DEFAULT_MAX_REPLANS,
    ): ReplanOutcome {
        receipts.forEachIndexed { position, receipt ->
            val step = chain.steps.getOrNull(receipt.stepIndex)
            if (receipt.stepIndex != position || step == null ||
                step.name.trim().lowercase() != receipt.action.trim().lowercase()
            ) {
                return ReplanOutcome(ReplanDecision.STOP,
                    reason = "receipt ${receipt.stepIndex}/${receipt.action} does not match the chain at $position")
            }
            if (receipt.status == ReceiptStatus.VERIFIED &&
                get(receipt.action)?.confirmation == Confirmation.STOP_BEFORE_COMMIT &&
                receipt.stepIndex !in confirmedSteps
            ) {
                return ReplanOutcome(ReplanDecision.STOP,
                    reason = "${receipt.action} committed without user confirmation")
            }
        }

        val last = receipts.lastOrNull()
        if (last != null && last.status == ReceiptStatus.FAILED) {
            return when {
                !last.retryable -> ReplanOutcome(ReplanDecision.STOP,
                    reason = "${last.action} failed and is not retryable: ${last.detail}")
                replansUsed < maxReplans -> ReplanOutcome(ReplanDecision.REPLAN,
                    nextStepIndex = last.stepIndex,
                    reason = "${last.action} failed (${last.detail}); replan ${replansUsed + 1} of $maxReplans")
                else -> ReplanOutcome(ReplanDecision.STOP,
                    reason = "${last.action} failed and the replan budget ($maxReplans) is spent: ${last.detail}")
            }
        }

        val nextIndex = receipts.size
        if (nextIndex >= chain.steps.size) {
            return ReplanOutcome(ReplanDecision.COMPLETE, reason = "all ${chain.steps.size} steps verified")
        }
        val next = chain.steps[nextIndex]
        if (get(next.name)?.confirmation == Confirmation.STOP_BEFORE_COMMIT &&
            nextIndex !in confirmedSteps
        ) {
            return ReplanOutcome(ReplanDecision.AWAIT_CONFIRMATION, nextIndex,
                "${next.name} is prepared but must stop before committing until the user confirms")
        }
        return ReplanOutcome(ReplanDecision.CONTINUE, nextIndex, "execute ${next.name}")
    }

    // ------------------------------------------------------------- catalogue

    /**
     * Planner-facing catalogue: one line per planner-exposed entry. Embed this in the
     * planner prompt instead of a hand-maintained action list, so prompt and registry
     * cannot drift.
     */
    /**
     * Relevance-filtered catalogue for one goal/screen: detailed lines for
     * core + goal-matching tools, names only for the rest. Same registry,
     * far fewer tokens per turn, and the model still knows every tool exists.
     */
    private val coreActions = setOf(
        "open_app", "tap", "type_text", "submit", "scroll_down", "scroll_up",
        "back", "home", "verify_clipboard", "create_artifact",
    )
    // Entry text is constant: tokenize once, not on every planner turn.
    private val entryTokens: Map<String, Set<String>> by lazy {
        entries.associate { entry ->
            entry.name to AgentContext.tokens(
                entry.name.replace('_', ' ') + " " + entry.description + " " +
                    entry.params.joinToString(" ") { it.name + " " + it.description })
        }
    }
    private val exposedEntries: List<RegistryEntry> by lazy {
        entries.filter { it.plannerNames.isNotEmpty() }
    }
    // A chain re-asks with the same goal each turn; only the package changes.
    private var catalogCacheKey: String? = null
    private var catalogCacheValue: String = ""

    fun plannerCatalogFor(goal: String, screenPackage: String = "", maxDetailed: Int = 20): String {
        val cacheKey = "$maxDetailed|$screenPackage|$goal"
        if (cacheKey == catalogCacheKey) return catalogCacheValue
        val goalTokens = AgentContext.tokens(goal + " " + screenPackage.replace('.', ' '))
        fun score(entry: RegistryEntry): Int {
            if (entry.name in coreActions) return 100
            var s = entryTokens[entry.name].orEmpty().intersect(goalTokens).size * 10
            if (screenPackage.contains("whatsapp") && entry.name.startsWith("whatsapp")) s += 50
            if (screenPackage.contains("youtube") && entry.name.startsWith("youtube")) s += 50
            if (entry.confirmation == Confirmation.STOP_BEFORE_COMMIT) s += 1
            return s
        }
        val exposed = exposedEntries
        val detailed = exposed.map { it to score(it) }
            .sortedByDescending { it.second }.take(maxDetailed).map { it.first }
        val detailedNames = detailed.map { it.name }.toSet()
        val rest = exposed.filter { it.name !in detailedNames }
            .flatMap { it.plannerNames }.sorted()
        val catalog = buildString {
            appendLine("Compose chains using ONLY these actions. Args may reference \$variables bound by earlier steps.")
            appendLine("Detailed tools for this goal:")
            for (entry in detailed) appendLine(catalogLine(entry))
            if (rest.isNotEmpty()) {
                appendLine("Other available actions (names only; use when clearly needed): ${rest.joinToString(", ")}")
            }
            append("Control verbs (not actions): ${plannerControlActions.joinToString(", ")}.")
        }
        catalogCacheKey = cacheKey
        catalogCacheValue = catalog
        return catalog
    }

    private fun catalogLine(entry: RegistryEntry): String = buildString {
        val params = entry.params.joinToString(", ") { param ->
            val type = when (param.type) {
                ParamType.ENUM -> param.allowedValues.joinToString("|")
                else -> param.type.name.lowercase()
            }
            "${param.name}: $type" + if (param.required) "" else " (optional)"
        }
        append("- ${entry.name}($params)")
        if (entry.description.isNotBlank()) append(" — ${entry.description}")
        for (produced in entry.produces) {
            append(" [produces \$${produced.name}")
            if (produced.whenParams.isNotEmpty()) {
                append(" when " + produced.whenParams.entries.joinToString { "${it.key}=${it.value}" })
            }
            append("]")
        }
        if (entry.confirmation == Confirmation.STOP_BEFORE_COMMIT) {
            append(" [stops for user confirmation before committing]")
        }
        // Verify detail only where it changes planner behaviour (commit
        // stops and variable-producing chain steps); generic screen steps
        // would make the filtered catalogue longer than the full one.
        if (entry.confirmation == Confirmation.STOP_BEFORE_COMMIT || entry.produces.isNotEmpty()) {
            append(" [verify: ${entry.verify.take(80)}]")
        }
    }

    fun plannerCatalog(): String = buildString {
        appendLine("Compose chains using ONLY these actions. Args may reference \$variables bound by earlier steps.")
        for (entry in entries) {
            if (entry.plannerNames.isEmpty()) continue
            val params = entry.params.joinToString(", ") { param ->
                val type = when (param.type) {
                    ParamType.ENUM -> param.allowedValues.joinToString("|")
                    else -> param.type.name.lowercase()
                }
                "${param.name}: $type" + if (param.required) "" else " (optional)"
            }
            append("- ${entry.name}($params)")
            if (entry.description.isNotBlank()) append(" — ${entry.description}")
            for (produced in entry.produces) {
                append(" [produces \$${produced.name}")
                if (produced.whenParams.isNotEmpty()) {
                    append(" when " + produced.whenParams.entries.joinToString { "${it.key}=${it.value}" })
                }
                append("]")
            }
            if (entry.confirmation == Confirmation.STOP_BEFORE_COMMIT) {
                append(" [stops for user confirmation before committing]")
            }
            appendLine()
        }
        append("Control verbs (not actions): ${plannerControlActions.joinToString(", ")}.")
    }

    // ------------------------------------------------------------ projections

    /** Project a local screen step into the registry. Questions are not actions. */
    fun fromVoiceCommand(command: VoiceCommand): ActionInvocation? = when (command) {
        is VoiceCommand.OpenApp -> ActionInvocation("open_app", mapOf("app" to command.name))
        is VoiceCommand.Tap -> ActionInvocation("tap", mapOf("label" to command.label))
        is VoiceCommand.LongPress -> ActionInvocation("long_press", mapOf("label" to command.label))
        is VoiceCommand.TypeText -> ActionInvocation("type_text", mapOf("text" to command.text))
        is VoiceCommand.Swipe -> ActionInvocation("swipe",
            mapOf("direction" to command.direction.name.lowercase()))
        is VoiceCommand.Wait -> ActionInvocation("wait",
            mapOf("milliseconds" to command.milliseconds.toString()))
        VoiceCommand.Submit -> ActionInvocation("submit")
        VoiceCommand.ScrollDown -> ActionInvocation("scroll_down")
        VoiceCommand.ScrollUp -> ActionInvocation("scroll_up")
        VoiceCommand.Back -> ActionInvocation("back")
        VoiceCommand.Home -> ActionInvocation("home")
        VoiceCommand.Recents -> ActionInvocation("recents")
        VoiceCommand.Notifications -> ActionInvocation("notifications")
        VoiceCommand.QuickSettings -> ActionInvocation("quick_settings")
        VoiceCommand.Screenshot -> ActionInvocation("screenshot")
        VoiceCommand.LockScreen -> ActionInvocation("lock_screen")
        is VoiceCommand.Question -> null
    }

    /** Project an intent-based direct action into the registry. */
    fun fromDirectAction(action: DirectAction): ActionInvocation = when (action) {
        is DirectAction.PlayMedia -> ActionInvocation("play_media",
            mapOf("query" to action.query) + optionalArg("app", action.app))
        is DirectAction.Search -> ActionInvocation("search_app",
            mapOf("query" to action.query) + optionalArg("app", action.app))
        is DirectAction.Navigate -> ActionInvocation("navigate",
            mapOf("destination" to action.destination))
        is DirectAction.Dial -> ActionInvocation("dial", mapOf("number" to action.number))
        is DirectAction.Sms -> ActionInvocation("sms",
            mapOf("recipient" to action.number) + optionalArg("message", action.message))
        is DirectAction.WhatsApp -> ActionInvocation("whatsapp",
            mapOf("recipient" to action.number) + optionalArg("message", action.message))
        is DirectAction.Telegram -> ActionInvocation("telegram",
            mapOf("recipient" to action.username) + optionalArg("message", action.message))
        is DirectAction.InstagramProfile -> ActionInvocation("instagram_profile",
            mapOf("username" to action.username))
        is DirectAction.Email -> ActionInvocation("email",
            mapOf("recipient" to action.address) +
                optionalArg("subject", action.subject) + optionalArg("message", action.body))
        is DirectAction.SetAlarm -> ActionInvocation("set_alarm", mapOf(
            "time" to "%02d:%02d".format(action.hour, action.minute)))
        is DirectAction.SetTimer -> ActionInvocation("set_timer",
            mapOf("duration" to "${action.seconds} seconds"))
        is DirectAction.OpenUrl -> ActionInvocation("open_url", mapOf("url" to action.url))
        is DirectAction.Camera -> ActionInvocation("camera",
            mapOf("mode" to if (action.video) "video" else "photo"))
        is DirectAction.OpenSettings -> ActionInvocation("settings",
            optionalArg("panel", action.panel))
        is DirectAction.ControlMedia -> ActionInvocation("media_control",
            mapOf("control" to action.control.name.lowercase()))
        is DirectAction.AdjustVolume -> ActionInvocation("volume",
            mapOf("direction" to action.control.name.lowercase()))
        is DirectAction.Audio -> when (val audio = action.command) {
            is AudioCommand.SetPercent -> ActionInvocation("audio_set_percent",
                mapOf("percent" to audio.percent.toString()))
            is AudioCommand.StepPercent -> ActionInvocation("audio_step_percent",
                mapOf("delta" to audio.delta.toString()))
            is AudioCommand.Mute -> ActionInvocation("audio_mute",
                mapOf("muted" to audio.muted.toString()))
            is AudioCommand.Ringer -> ActionInvocation("ringer_mode",
                mapOf("mode" to audio.mode.name.lowercase()))
        }
        is DirectAction.CalendarEvent -> ActionInvocation("calendar_event",
            mapOf("title" to action.title))
        is DirectAction.ShareText -> ActionInvocation("share_text", mapOf("text" to action.text))
        is DirectAction.PlayStoreSearch -> ActionInvocation("play_store_search",
            mapOf("query" to action.query))
    }

    /** Project a local extension command into the registry. */
    fun fromExtensionCommand(command: ExtensionCommand): ActionInvocation = when (command) {
        is ExtensionCommand.AppInfo -> ActionInvocation("app_info", mapOf("app" to command.app))
        is ExtensionCommand.Call -> ActionInvocation("call",
            mapOf("recipient" to command.recipient) +
                optionalArg("sim_slot", command.simSlot?.toString()))
        is ExtensionCommand.Brightness -> ActionInvocation("brightness",
            mapOf("percent" to command.percent.toString()))
        is ExtensionCommand.Rotation -> ActionInvocation("rotation",
            mapOf("enabled" to command.enabled.toString()))
        is ExtensionCommand.Torch -> ActionInvocation("torch",
            mapOf("enabled" to command.enabled.toString()))
        ExtensionCommand.Battery -> ActionInvocation("battery")
        is ExtensionCommand.Notifications -> ActionInvocation("read_notifications",
            mapOf("summarize" to command.summarize.toString()))
        is ExtensionCommand.Reply -> ActionInvocation("reply_notification",
            mapOf("sender" to command.sender, "text" to command.text))
        is ExtensionCommand.Screen -> ActionInvocation("describe_screen",
            optionalArg("language", command.language))
    }

    private fun optionalArg(name: String, value: String?): Map<String, String> =
        if (value.isNullOrBlank()) emptyMap() else mapOf(name to value)
}
