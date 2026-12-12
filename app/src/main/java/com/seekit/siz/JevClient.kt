package com.seekit.siz

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

enum class JevIntent {
    OPEN_APP, TAP, LONG_PRESS, TYPE_TEXT, SUBMIT, SCROLL_DOWN, SCROLL_UP, SWIPE_LEFT, SWIPE_RIGHT,
    BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, GENERAL_QUESTION, NO_ACTION
}

data class JevRoute(val intent: JevIntent, val confidence: Double)

class JevClient(private val context: Context) {
    private val prefs = context.getSharedPreferences("siz", Context.MODE_PRIVATE)

    private fun apiKey(): String = prefs.getString("jevApiKey", "").orEmpty().trim()
        .ifBlank { BundledConfig.jevApiKey(context) }

    fun isConfigured(): Boolean = apiKey().isNotBlank()

    fun route(transcript: String): Result<JevRoute> = runCatching {
        val apiKey = apiKey()
        require(apiKey.isNotBlank()) { "Jev API key is not configured" }
        val criteria = JSONObject()
            .put("open_app", "Open, launch, or switch to a named installed application.")
            .put("tap", "Tap, press, choose, select, or click a visible control.")
            .put("long_press", "Press and hold a visible control.")
            .put("type_text", "Enter text into the currently focused field.")
            .put("submit", "Submit the current field, press Enter, search, go, or send.")
            .put("scroll_down", "Move the current screen downward or forward.")
            .put("scroll_up", "Move the current screen upward or backward.")
            .put("swipe_left", "Swipe horizontally to the left.")
            .put("swipe_right", "Swipe horizontally to the right.")
            .put("back", "Perform Android Back navigation.")
            .put("home", "Return to the Android home screen.")
            .put("recents", "Open the Android recent-apps overview.")
            .put("notifications", "Open the Android notification shade.")
            .put("quick_settings", "Open Android quick settings.")
            .put("general_question", "Ask for information or a conversational answer.")
            .put("no_action", "Incomplete, unclear, or not one of the supported actions.")
        val question = JSONObject()
            .put("type", "choice")
            .put("instructions", "Which single phone-assistant action best matches this spoken transcript?")
            .put("criteria", criteria)
        val body = JSONObject()
            .put("state", transcript)
            .put("model", "jev-latest")
            .put("questions", JSONObject().put("intent", question))

        val connection = URL("https://api.typesafe.ai/v1/systemone").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $apiKey")
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val ok = connection.responseCode in 200..299
            val response = (if (ok) connection.inputStream else connection.errorStream)
                .bufferedReader().use { it.readText() }
            require(ok) { "HTTP ${connection.responseCode}: ${safeError(response)}" }
            val answer = JSONObject(response).getJSONObject("answers").getJSONObject("intent")
            JevRoute(answer.getString("choice").toIntent(), answer.optDouble("confidence", 0.0))
        } finally {
            connection.disconnect()
        }
    }

    private fun String.toIntent(): JevIntent = when (this) {
        "open_app" -> JevIntent.OPEN_APP
        "tap" -> JevIntent.TAP
        "long_press" -> JevIntent.LONG_PRESS
        "type_text" -> JevIntent.TYPE_TEXT
        "submit" -> JevIntent.SUBMIT
        "scroll_down" -> JevIntent.SCROLL_DOWN
        "scroll_up" -> JevIntent.SCROLL_UP
        "swipe_left" -> JevIntent.SWIPE_LEFT
        "swipe_right" -> JevIntent.SWIPE_RIGHT
        "back" -> JevIntent.BACK
        "home" -> JevIntent.HOME
        "recents" -> JevIntent.RECENTS
        "notifications" -> JevIntent.NOTIFICATIONS
        "quick_settings" -> JevIntent.QUICK_SETTINGS
        "general_question" -> JevIntent.GENERAL_QUESTION
        else -> JevIntent.NO_ACTION
    }

    private fun safeError(body: String): String = runCatching {
        JSONObject(body).optString("detail").ifBlank { "Request rejected" }
    }.getOrDefault("Request rejected")
}
