package com.seekit.siz

import java.util.Locale

internal enum class RepeatActionDecision {
    EXECUTE,
    REPLAN,
    STOP,
}

/**
 * Prevents an agent from hammering the same control without turning a single
 * duplicate proposal into a user-visible failure. The first duplicate is sent
 * back to the planner as feedback; only a persistent no-progress loop stops.
 */
internal class PlannerLoopGuard(
    private val allowedReplans: Int = 2,
) {
    private val attempts = mutableMapOf<String, Int>()

    fun evaluate(signature: String, screen: String): RepeatActionDecision {
        val key = "${normalize(signature)}|${screenFingerprint(screen)}"
        val previousAttempts = attempts[key] ?: 0
        attempts[key] = previousAttempts + 1
        return when {
            previousAttempts == 0 -> RepeatActionDecision.EXECUTE
            previousAttempts <= allowedReplans -> RepeatActionDecision.REPLAN
            else -> RepeatActionDecision.STOP
        }
    }

    private fun normalize(value: String): String = value
        .lowercase(Locale.ROOT)
        .replace(Regex("\\s+"), " ")
        .trim()

    companion object {
        internal fun screenFingerprint(screen: String): Int = screen
            .lineSequence()
            .map(String::trim)
            .filter(String::isNotBlank)
            .map { it.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ") }
            .distinct()
            .sorted()
            .joinToString("\n")
            .hashCode()
    }
}

/** Strips observation state tags ([tap][edit][focused]...) from a snapshot label. */
internal fun stripSnapshotTags(label: String): String =
    label.replace(Regex("""^(\[(tap|edit|focused|checked|selected|disabled|scroll)\])+\s*"""), "")

internal object MediaUiHeuristics {
    // Visible Pause control is stronger evidence than merely opening a player page.
    private val playbackLabels = setOf("pause", "pause video", "pause playback", "pause music")

    fun hasPlaybackEvidence(snapshot: String): Boolean {
        return snapshot.lineSequence().any { line ->
            stripSnapshotTags(line.trim().removePrefix("- "))
                .lowercase(Locale.ROOT) in playbackLabels
        }
    }

    fun hasProviderPlaybackEvidence(snapshot: String, provider: AppIntentProfile?): Boolean {
        if (provider == null || !hasPlaybackEvidence(snapshot)) return false
        val active = snapshot.lineSequence().firstOrNull()?.removePrefix("Package: ")?.trim() ?: return false
        return active in provider.packageNames
    }

    fun isInternalLoopRefusal(message: String): Boolean {
        val normalized = message.lowercase(Locale.ROOT).replace('’', '\'')
        return (normalized.contains("same action") || normalized.contains("repeat the action")) &&
            (normalized.contains("can't") || normalized.contains("cannot") || normalized.contains("won't"))
    }
}

/**
 * Pure rules for which on-screen nodes a generic control tap may activate.
 *
 * The planner deleting its own search text came from here: "search" matched the
 * editable search field itself (hint text / view id), tapping it cleared or
 * selected the query. Generic control words therefore never activate an
 * editable node, and a clear-query (✕) node is never a substitute for
 * search/send/submit. Kept Android-free so the rules are unit-testable.
 */
internal object TapTargetPolicy {
    private val genericControlWords = setOf(
        "search", "send", "submit", "go", "search now", "send message",
    )

    private val clearQueryLabels = setOf(
        "clear search query", "clear query", "clear search", "clear text",
        "clear input", "clear field", "delete query", "✕", "×",
    )

    fun normalize(value: String): String = value.lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    /** True when [query] is a generic control word that must not tap an editable field. */
    fun excludeEditableFor(query: String): Boolean = normalize(query) in genericControlWords

    fun isClearQueryLabel(label: String): Boolean {
        val trimmed = label.trim().lowercase(Locale.ROOT)
        if (trimmed in clearQueryLabels) return true
        val normalized = normalize(label)
        return normalized in clearQueryLabels ||
            (normalized.startsWith("clear ") &&
                listOf("search", "query", "text", "input", "field").any { it in normalized })
    }

    /**
     * Whether a candidate node must be skipped for [query].
     *
     * @param labels the node's own labels (text/description/hint/view id), not neighbours'
     * @param excludeEditable skip editable nodes (generic search/send/submit taps)
     * @param excludeLabels normalized labels that must never be tapped, e.g. the
     *   focused field's hint/current text when submitting
     */
    fun shouldExclude(
        query: String,
        labels: List<String>,
        nodeEditable: Boolean,
        actionNodeEditable: Boolean,
        excludeEditable: Boolean,
        excludeLabels: Set<String> = emptySet(),
    ): Boolean {
        if (excludeEditable && (nodeEditable || actionNodeEditable)) return true
        val normalizedQuery = normalize(query)
        val normalizedLabels = labels.map(::normalize).filter(String::isNotBlank)
        if (normalizedLabels.any { it in excludeLabels }) return true
        // Never let a clear-query button stand in for another control; only an
        // explicit clear/✕ request may tap it.
        val explicitClear = "clear" in normalizedQuery ||
            query.trim().lowercase(Locale.ROOT) in clearQueryLabels
        if (!explicitClear && labels.any(::isClearQueryLabel)) return true
        return false
    }

    /** Exact generic-button labels accepted when submitting (no fuzzy "go"→"Google"). */
    fun isExactGenericLabel(query: String, label: String): Boolean {
        val normalizedLabel = normalize(label)
        if (normalizedLabel.isBlank()) return false
        return when (normalize(query)) {
            "search" -> normalizedLabel in setOf("search", "search now", "search button")
            "send" -> normalizedLabel in setOf("send", "send message", "submit", "send button")
            "submit" -> normalizedLabel in setOf("submit", "send", "search", "submit button")
            "go" -> normalizedLabel in setOf("go", "go button")
            else -> normalizedLabel == normalize(query)
        }
    }

    /**
     * Whether [actual] field text proves [expected] landed. A field still
     * showing only its hint, or blank, has not accepted the text. Containment
     * counts because some fields keep a prefix or append a suggestion.
     */
    fun typedTextLanded(expected: String, actual: String?, hint: String? = null): Boolean {
        val expectedNormalized = normalize(expected)
        val actualNormalized = normalize(actual.orEmpty())
        if (expectedNormalized.isBlank()) {
            return actualNormalized.isBlank() || actualNormalized == normalize(hint.orEmpty())
        }
        if (actualNormalized.isBlank()) return false
        if (hint != null && actualNormalized == normalize(hint)) return false
        if (actualNormalized == expectedNormalized) return true
        // Containment for kept prefixes / appended suggestions, compared
        // space-free so formatted fields (e.g. grouped phone digits) count.
        // Short expectations need an exact match to avoid false positives.
        val expectedCompact = expectedNormalized.replace(" ", "")
        return expectedCompact.length >= 3 &&
            expectedCompact in actualNormalized.replace(" ", "")
    }
}

/**
 * Postcondition receipts fed back into planner history. A receipt states what
 * was verified on screen after the step, not merely that Android accepted it,
 * so the planner does not repeat a step that already worked (or re-tap the
 * search field after a verified submit and delete its own query).
 */
internal object ActionReceipts {

    fun receipt(
        command: VoiceCommand,
        before: String,
        after: String,
        fieldTextAfter: String? = null,
    ): String {
        val added = labels(after) - labels(before)
        val removed = labels(before) - labels(after)
        val packageChanged = packageOf(before) != packageOf(after) &&
            packageOf(after).isNotBlank() && packageOf(after) != "unknown"
        val diff = diffSummary(added, removed, packageChanged)
        return when (command) {
            is VoiceCommand.TypeText -> {
                val landed = TapTargetPolicy.typedTextLanded(command.text, fieldTextAfter) ||
                    labels(after).any { TapTargetPolicy.typedTextLanded(command.text, it) }
                if (landed) {
                    "VERIFIED: field now contains \"${command.text.take(80)}\"; do not type it again, submit or tap the result next"
                } else {
                    "FAILED: typed text \"${command.text.take(80)}\" is not visible in the field; focus the editable field and retry typing, do not submit yet"
                }
            }
            VoiceCommand.Submit -> {
                if (packageChanged || added.size + removed.size >= 2) {
                    "VERIFIED: submit changed the screen ($diff); do not tap search/send again for this query, tap a result or finish"
                } else {
                    "FAILED: submit had no visible effect ($diff); do not tap the editable field or its clear button, use a visible non-editable search/send button or re-check the field text"
                }
            }
            is VoiceCommand.Tap -> tapReceipt("tap", command.label, added, removed, packageChanged, diff)
            is VoiceCommand.LongPress -> tapReceipt("long-press", command.label, added, removed, packageChanged, diff)
            is VoiceCommand.OpenApp -> when {
                packageChanged -> "VERIFIED: opened ${command.name} ($diff)"
                added.isNotEmpty() || removed.isNotEmpty() ->
                    "UNVERIFIED: opening ${command.name} changed labels but not the foreground package ($diff); check the current screen before repeating"
                else -> "FAILED: opening ${command.name} had no visible effect ($diff); choose a different route"
            }
            else -> if (packageChanged || added.isNotEmpty() || removed.isNotEmpty()) {
                "VERIFIED: ${commandName(command)} changed the screen ($diff)"
            } else {
                "FAILED: ${commandName(command)} had no visible effect ($diff); choose a different visible control instead of repeating it"
            }
        }
    }

    private fun tapReceipt(
        verb: String,
        label: String,
        added: Set<String>,
        removed: Set<String>,
        packageChanged: Boolean,
        diff: String,
    ): String = if (packageChanged || added.isNotEmpty() || removed.isNotEmpty()) {
        "VERIFIED: $verb \"$label\" changed the screen ($diff); do not repeat it on this screen"
    } else {
        "FAILED: $verb \"$label\" had no visible effect ($diff); choose a different visible control instead of repeating it"
    }

    private fun commandName(command: VoiceCommand): String = when (command) {
        VoiceCommand.ScrollDown -> "scroll down"
        VoiceCommand.ScrollUp -> "scroll up"
        VoiceCommand.Back -> "back"
        VoiceCommand.Home -> "home"
        VoiceCommand.Recents -> "recents"
        VoiceCommand.Notifications -> "notifications"
        VoiceCommand.QuickSettings -> "quick settings"
        is VoiceCommand.Swipe -> "swipe ${command.direction.name.lowercase(Locale.ROOT)}"
        else -> "action"
    }

    fun packageOf(snapshot: String): String = snapshot.lineSequence()
        .firstOrNull { it.startsWith("Package: ") }
        ?.removePrefix("Package: ")?.trim().orEmpty()

    fun labels(snapshot: String): Set<String> = snapshot.lineSequence()
        .map(String::trim)
        .filter { it.startsWith("- ") }
        .map { stripSnapshotTags(it.removePrefix("- ")).trim() }
        .filter(String::isNotBlank)
        .toSet()

    private fun diffSummary(added: Set<String>, removed: Set<String>, packageChanged: Boolean): String {
        fun sample(values: Set<String>): String =
            values.take(4).joinToString(", ") { "\"${it.take(40)}\"" }
        val parts = mutableListOf<String>()
        if (packageChanged) parts += "foreground package changed"
        if (added.isNotEmpty()) parts += "added: ${sample(added)}"
        if (removed.isNotEmpty()) parts += "removed: ${sample(removed)}"
        return if (parts.isEmpty()) "no label changes" else parts.joinToString("; ")
    }
}
