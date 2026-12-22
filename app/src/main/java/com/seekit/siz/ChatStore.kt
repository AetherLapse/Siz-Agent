package com.seekit.siz

import android.content.Context
import android.content.SharedPreferences
import com.seekit.siz.ChatThreads.Message
import com.seekit.siz.ChatThreads.Role
import com.seekit.siz.ChatThreads.Thread
import org.json.JSONArray
import org.json.JSONObject

class ChatStore(context: Context) {
    private val prefs = context.getSharedPreferences("siz_chat_threads", Context.MODE_PRIVATE)

    fun create(): Thread = synchronized(lock) {
        val existing = readAll()
        val now = System.currentTimeMillis()
        val thread = ChatThreads.create(maxOf(now, (existing.maxOfOrNull { it.updatedAt } ?: 0) + 1))
        val kept = ChatThreads.prune(existing + thread).mapTo(HashSet()) { it.id }
        val editor = prefs.edit().putString(thread.id, encode(thread))
        existing.filterNot { it.id in kept }.forEach { editor.remove(it.id) }
        editor.apply()
        thread
    }

    fun list(): List<Thread> = synchronized(lock) {
        ChatThreads.newestFirst(readAll())
    }

    fun load(id: String): Thread? = synchronized(lock) { prefs.getString(id, null)?.let { decode(id, it) } }

    /** Returns the history immediately before this message, for building the next request's context. */
    fun append(id: String, message: Message): Thread? = synchronized(lock) {
        val thread = load(id) ?: return null
        prefs.edit().putString(id, encode(ChatThreads.append(thread, message))).apply()
        thread
    }

    fun clearAll() = synchronized(lock) {
        prefs.edit().clear().apply()
    }

    fun register(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unregister(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    private fun readAll(): List<Thread> = prefs.all.mapNotNull { (id, value) ->
        (value as? String)?.let { decode(id, it) }
    }

    private fun decode(id: String, raw: String): Thread? = runCatching {
        val item = JSONObject(raw)
        val messages = item.getJSONArray("messages")
        Thread(id, item.getLong("updatedAt"), item.optString("firstUserTitle").takeIf { it.isNotEmpty() },
            (0 until messages.length()).map { index ->
                val message = messages.getJSONObject(index)
                Message(Role.valueOf(message.getString("role")), message.getString("text"), message.getLong("at"))
            },
        )
    }.getOrNull()

    private fun encode(thread: Thread): String {
        val messages = JSONArray()
        thread.messages.forEach { message ->
            messages.put(JSONObject().put("role", message.role.name).put("text", message.text).put("at", message.at))
        }
        return JSONObject()
            .put("updatedAt", thread.updatedAt)
            .put("firstUserTitle", thread.firstUserTitle.orEmpty())
            .put("messages", messages)
            .toString()
    }

    private companion object {
        val lock = Any()
    }
}
