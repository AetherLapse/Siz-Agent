package com.seekit.siz

import android.content.Context

object ActivationMode {
    const val KEY = "activationMode"
    const val WAKE_WORD = "wake_word"
    const val SYSTEM_ASSISTANT = "system_assistant"

    fun current(context: Context): String = context
        .getSharedPreferences("siz", Context.MODE_PRIVATE)
        .getString(KEY, WAKE_WORD)
        .orEmpty()
        .ifBlank { WAKE_WORD }

    fun usesWakeWord(context: Context): Boolean = current(context) == WAKE_WORD
}
