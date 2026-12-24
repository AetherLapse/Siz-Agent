package com.seekit.siz

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object DiagnosticSanitizer {
    private val googleApiKey = Regex("AIza[0-9A-Za-z_-]{20,}")
    private val secretToken = Regex("(?i)\\b(?:sk|key|token)-[0-9A-Za-z_-]{16,}")
    private val bearer = Regex("(?i)Bearer\\s+[0-9A-Za-z._~-]{12,}")
    private val jsonSecret = Regex("(?i)(\\\"(?:api[_-]?key|authorization|token)\\\"\\s*:\\s*\\\")[^\\\"]+")

    fun sanitize(value: String): String = value
        .replace(googleApiKey, "[redacted Google API key]")
        .replace(secretToken, "[redacted secret]")
        .replace(bearer, "Bearer [redacted]")
        .replace(jsonSecret, "$1[redacted]")
}

class SizDiagnostics(context: Context) {
    private val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
        .getOrNull().orEmpty()
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val lines = mutableListOf<String>()
    private var active = false

    @Synchronized
    fun start(goal: String) {
        lines.clear()
        active = true
        lines += "Siz v$version command diagnostics"
        lines += "Started: ${timestamp()}"
        lines += "Goal: ${DiagnosticSanitizer.sanitize(goal).take(500)}"
        persist("RUNNING")
    }

    @Synchronized
    fun record(event: String) {
        if (!active || lines.isEmpty()) return
        lines += "• ${DiagnosticSanitizer.sanitize(event).replace('\n', ' ').take(1_600)}"
        trimToLimit()
        persist("RUNNING")
    }

    @Synchronized
    fun finish(outcome: String) {
        if (!active || lines.isEmpty()) return
        lines += "Outcome: ${DiagnosticSanitizer.sanitize(outcome).take(500)}"
        lines += "Finished: ${timestamp()}"
        trimToLimit()
        persist(outcome.uppercase(Locale.ROOT).take(60))
        active = false
    }

    fun lastReport(): String = prefs.getString(KEY_REPORT, "").orEmpty()

    private fun trimToLimit() {
        // Running length instead of re-joining the whole report per line.
        var length = lines.sumOf { it.length + 1 }
        if (length <= CONTENT_LIMIT) return
        if (lines.getOrNull(3) != OMITTED) {
            lines.add(3, OMITTED)
            length += OMITTED.length + 1
        }
        while (length > CONTENT_LIMIT && lines.size > 6) {
            length -= lines.removeAt(4).length + 1
        }
    }

    private fun persist(status: String) {
        val report = buildString {
            appendLine(lines.joinToString("\n"))
            append("Status: $status")
        }.take(MAX_REPORT_CHARS)
        prefs.edit().putString(KEY_REPORT, report).apply()
    }

    private fun timestamp(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())

    companion object {
        private const val PREFS = "siz_diagnostics"
        private const val KEY_REPORT = "last_report"
        private const val MAX_REPORT_CHARS = 12_000
        private const val CONTENT_LIMIT = MAX_REPORT_CHARS - 200
        private const val OMITTED = "• [older events omitted]"
    }
}
