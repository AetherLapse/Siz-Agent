package com.seekit.siz

import kotlin.math.abs

/**
 * Preference keys and the pure choice/sanitiser logic behind the settings UI.
 * Every key here has a real consumer; settings that cannot be wired honestly
 * (confirmation strictness, wake sensitivity, diagnostics auto-copy) are not listed.
 * No android.* imports, so unit tests cover the mapping logic.
 */
internal object SizSettings {
    // Stored in the "siz" preferences file unless noted.
    const val SPEAK_ANSWERS = "speakAnswers"
    const val SHOW_SUGGESTIONS = "showSuggestions"
    const val HAPTICS_ON_WAKE = "hapticsOnWake"
    const val PLANNER_MAX_TURNS = "plannerMaxTurns"
    const val OVERLAY_PILL_SIZE = "overlayPillSize"
    const val PERSISTENT_MEMORY = "persistentMemory"
    const val TTS_VOICE = "ttsVoiceName"
    const val TTS_RATE = "ttsRateIndex"
    const val TTS_PITCH = "ttsPitchIndex"

    val ttsRateLabels = listOf("Slower", "Normal", "Faster", "Fastest")
    const val DEFAULT_TTS_RATE = 1
    fun ttsRateIndex(stored: Int): Int = stored.coerceIn(ttsRateLabels.indices)
    fun ttsRate(stored: Int): Float = when (ttsRateIndex(stored)) {
        0 -> 0.85f; 2 -> 1.15f; 3 -> 1.3f; else -> 1.0f
    }

    val ttsPitchLabels = listOf("Lower", "Normal", "Higher")
    const val DEFAULT_TTS_PITCH = 1
    fun ttsPitchIndex(stored: Int): Int = stored.coerceIn(ttsPitchLabels.indices)
    fun ttsPitch(stored: Int): Float = when (ttsPitchIndex(stored)) {
        0 -> 0.85f; 2 -> 1.15f; else -> 1.0f
    }

    const val CHAT_TIMES = "chatTimes"
    const val CHAT_LARGE = "chatLarge"
    const val CHAT_ENTER_TO_SEND = "chatEnterToSend"
    const val CHAT_KEEP_DRAFT = "chatKeepDraft"
    const val CHAT_AUTO_SCROLL = "chatAutoScroll"
    const val CHAT_SHOW_ACTIONS = "chatShowActions"
    const val CHAT_RESUME_LAST = "chatResumeLast"
    const val CHAT_SPEAK_REPLIES = "chatSpeakReplies"
    const val CHAT_DRAFT_PREFIX = "chatDraft."

    // Glass intensity lives in the "siz_glass" file next to glass_enabled (see GlassPrefs).
    const val GLASS_INTENSITY = "glass_intensity"

    val plannerTurnChoices = listOf(10, 20, 30)
    const val DEFAULT_PLANNER_TURNS = 20

    /** Snaps any stored value to the nearest offered choice, so a stale pref can never wedge the planner. */
    fun plannerTurns(stored: Int): Int =
        plannerTurnChoices.minByOrNull { abs(it - stored) } ?: DEFAULT_PLANNER_TURNS

    fun plannerTurnsIndex(stored: Int): Int = plannerTurnChoices.indexOf(plannerTurns(stored))

    val overlayPillSizeLabels = listOf("Compact", "Standard", "Large")
    const val DEFAULT_OVERLAY_PILL_SIZE = 1

    fun overlayPillSizeIndex(stored: Int): Int = stored.coerceIn(overlayPillSizeLabels.indices)

    /** Pill width in dp; Standard matches the previous hard-coded 326dp. */
    fun overlayPillWidthDp(stored: Int): Int = when (overlayPillSizeIndex(stored)) {
        0 -> 286
        2 -> 366
        else -> 326
    }

    val glassIntensityLabels = listOf("Subtle", "Standard", "Strong")
    const val DEFAULT_GLASS_INTENSITY = 1

    fun glassIntensityIndex(stored: Int): Int = stored.coerceIn(glassIntensityLabels.indices)

    /** Lens opacity for AppGlass; Standard matches the previous hard-coded values. */
    fun glassAlpha(stored: Int, isDock: Boolean): Float = when (glassIntensityIndex(stored)) {
        0 -> if (isDock) .38f else .50f
        2 -> if (isDock) .70f else .84f
        else -> if (isDock) .54f else .68f
    }

    fun glassBlur(stored: Int, isDock: Boolean): Float = when (glassIntensityIndex(stored)) {
        0 -> if (isDock) 3f else 2f
        2 -> if (isDock) 8f else 5f
        else -> if (isDock) 5f else 3f
    }

    fun glassTint(stored: Int, isDock: Boolean): Int = when (glassIntensityIndex(stored)) {
        0 -> 0x0DFFFFFF
        2 -> 0x33FFFFFF
        else -> if (isDock) 0x16FFFFFF else 0x20FFFFFF
    }
}
