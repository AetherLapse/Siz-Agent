package com.seekit.siz

import android.content.Context

internal class ModelSettings(private val context: Context) {
    private val prefs = context.getSharedPreferences("siz", Context.MODE_PRIVATE)
    val local get() = prefs.getBoolean("localMode", false)

    // Individual key reads, not prefs.all: the shared "siz" file also holds
    // caches/drafts, and copying the whole map per call grows with use.
    // Branch is chosen first and each branch only reads its own fields,
    // so a settings change cannot pair a cloud key with a LAN URL.
    fun current(): ModelEndpoint {
        fun field(key: String) = prefs.getString(key, "").orEmpty().trim()
        if (prefs.getBoolean("localMode", false)) {
            return ModelEndpoint(ModelEndpoint.localUrl(field("localUrl")), field("localModel"), "", true)
        }
        val url = ModelEndpoint.cloudUrl(field("endpoint").ifBlank { BundledConfig.plannerEndpoint(context) })
        val key = field("apiKey").ifBlank {
            if (url == BundledConfig.plannerEndpoint(context)) BundledConfig.deepSeekApiKey(context) else ""
        }
        return ModelEndpoint(url, field("model").ifBlank { BundledConfig.plannerModel(context) }, key, false)
    }

    fun configured() = runCatching { current().configured }.getOrDefault(false)
}
