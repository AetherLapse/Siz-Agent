package com.seekit.siz

import android.content.Context
import org.json.JSONObject

/**
 * Install-safe defaults bundled at the user's request. Values saved from the
 * setup screen always override these defaults.
 */
internal object BundledConfig {
    private const val FILE_NAME = "siz_config.json"
    @Volatile private var cached: JSONObject? = null

    fun plannerEndpoint(context: Context): String = value(context, "planner_endpoint")
    fun plannerModel(context: Context): String = value(context, "planner_model")
    fun deepSeekApiKey(context: Context): String = value(context, "deepseek_api_key")
    fun jevApiKey(context: Context): String = value(context, "jev_api_key")
    fun youtubeApiKey(context: Context): String = value(context, "youtube_api_key")
    fun visionModel(context: Context): String = value(context, "vision_model")

    private fun value(context: Context, key: String): String = config(context)
        .optString(key)
        .trim()

    private fun config(context: Context): JSONObject {
        cached?.let { return it }
        return synchronized(this) {
            cached ?: runCatching {
                context.assets.open(FILE_NAME).bufferedReader().use { JSONObject(it.readText()) }
            }.getOrElse { JSONObject() }.also { cached = it }
        }
    }
}
