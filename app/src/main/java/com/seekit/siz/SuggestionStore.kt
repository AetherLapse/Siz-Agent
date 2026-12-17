package com.seekit.siz

import android.app.KeyguardManager
import android.content.Context
import android.os.BatteryManager
import java.util.Calendar

internal class SuggestionStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("suggestions", Context.MODE_PRIVATE)
    private var app = ""

    fun captureApp() {
        app = runCatching {
            VoiceAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString().orEmpty()
        }.getOrDefault("")
    }

    private fun locked() = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    fun remember(text: String) {
        if (locked()) return
        val habit = ListeningSuggestions.remember(text, Calendar.getInstance()[Calendar.HOUR_OF_DAY], app) ?: return
        val rows = prefs.getString("history", "").orEmpty().lines().filter { it.isNotBlank() }.takeLast(63)
        prefs.edit().putString("history", (rows + "${habit.hour}|${habit.app}|${habit.command}").joinToString("\n")).apply()
    }

    fun suggestions(): List<String> {
        val now = Calendar.getInstance()
        val history = if (locked()) emptyList() else prefs.getString("history", "").orEmpty().lines().mapNotNull {
            val parts = it.split('|')
            if (parts.size != 3) null else ListeningSuggestions.Habit(parts[0].toIntOrNull() ?: return@mapNotNull null, parts[1], parts[2])
        }
        return ListeningSuggestions.choose(
            now[Calendar.HOUR_OF_DAY], now[Calendar.DAY_OF_WEEK] in listOf(Calendar.SATURDAY, Calendar.SUNDAY),
            if (locked()) "" else app,
            context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
            history,
        )
    }
}
