package com.seekit.siz

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Chat history for the in-app chat screen.
 *
 * Separate from [ConversationStore]: that one is short-term subject memory for the voice flow, this one is the
 * transcript a person reads. Capped so the preference cannot grow without bound.
 */
class ChatStore(context: Context) {

    data class Message(val fromUser: Boolean, val text: String, val at: Long)

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): List<Message> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val text = item.optString("text")
                if (text.isBlank()) null
                else Message(item.optBoolean("user"), text, item.optLong("at"))
            }
        }.getOrDefault(emptyList())
    }

    fun append(message: Message): List<Message> {
        val messages = (load() + message).takeLast(LIMIT)
        save(messages)
        return messages
    }

    fun clear() = prefs.edit().remove(KEY).apply()

    private fun save(messages: List<Message>) {
        val array = JSONArray()
        messages.forEach { message ->
            array.put(
                JSONObject()
                    .put("user", message.fromUser)
                    .put("text", message.text)
                    .put("at", message.at),
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val PREFS = "siz"
        const val KEY = "chatMessages"
        const val LIMIT = 300
    }
}
