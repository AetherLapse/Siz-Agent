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

internal object MediaUiHeuristics {
    // Visible Pause control is stronger evidence than merely opening a player page.
    private val playbackLabels = setOf("pause", "pause video", "pause playback", "pause music")

    fun hasPlaybackEvidence(snapshot: String): Boolean {
        return snapshot.lineSequence().any { line ->
            line.trim().removePrefix("- ").removePrefix("[tap] ")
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
