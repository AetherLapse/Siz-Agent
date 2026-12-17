package com.seekit.siz

internal enum class PermissionPrompt {
    GRANTED, REQUEST, SETTINGS;

    companion object {
        /** Android returns false for rationale both before the first request and after a permanent denial. */
        fun decide(missing: List<String>, asked: (String) -> Boolean, canRetry: (String) -> Boolean) = when {
            missing.isEmpty() -> GRANTED
            missing.any { asked(it) && !canRetry(it) } -> SETTINGS
            else -> REQUEST
        }
    }
}
