package com.seekit.siz

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Keeps the conversation across service restarts.
 *
 * Android kills background services whenever it feels like it, so an in-memory transcript quietly vanished and Siz
 * "forgot" mid-conversation. The transcript now lives in SharedPreferences and is only cleared when the user
 * actually dismisses or stops Siz — not when the system reclaims the process.
 */
class ConversationStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): List<ConversationMemory.Turn> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                ConversationMemory.Turn(
                    phrase = item.optString("phrase"),
                    subject = item.optString("subject").takeIf { it.isNotBlank() },
                    detail = item.optString("detail"),
                    at = item.optLong("at"),
                )
            }.filter { it.phrase.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun save(turns: List<ConversationMemory.Turn>) {
        val array = JSONArray()
        turns.forEach { turn ->
            array.put(
                JSONObject()
                    .put("phrase", turn.phrase)
                    .put("subject", turn.subject.orEmpty())
                    .put("detail", turn.detail)
                    .put("at", turn.at),
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    fun clear() = prefs.edit().remove(KEY).apply()

    private companion object {
        const val PREFS = "siz"
        const val KEY = "conversationTurns"
    }
}
