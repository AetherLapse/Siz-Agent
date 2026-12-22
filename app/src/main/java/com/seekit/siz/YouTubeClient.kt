package com.seekit.siz

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

internal data class YouTubeVideo(
    val videoId: String,
    val title: String,
)

/** Resolves a spoken query to one concrete public YouTube video. */
internal class YouTubeClient(private val context: Context) {
    private data class CachedVideo(val video: YouTubeVideo, val storedAt: Long)

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val cache = object : LinkedHashMap<String, CachedVideo>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedVideo>?): Boolean =
            size > CACHE_SIZE
    }

    fun isConfigured(): Boolean = apiKey().isNotBlank()

    fun resolveFirstVideo(query: String): Result<YouTubeVideo> = runCatching {
        val cleanQuery = query.trim().replace(Regex("\\s+"), " ")
        require(cleanQuery.isNotBlank()) { "YouTube search query is empty" }
        cached(cleanQuery)?.let { return@runCatching it }
        val key = apiKey()
        require(key.isNotBlank()) { "Add your YouTube Data API key in Siz settings" }

        val language = Locale.getDefault().language.takeIf { it.length == 2 }.orEmpty()
        val parameters = linkedMapOf(
            "part" to "snippet",
            "type" to "video",
            "maxResults" to "5",
            "order" to "relevance",
            "safeSearch" to "moderate",
            "fields" to "items(id/videoId,snippet/title)",
            "q" to cleanQuery,
            "key" to key,
        ).apply {
            if (language.isNotBlank()) put("relevanceLanguage", language)
            if (Locale.getDefault().country.length == 2) put("regionCode", Locale.getDefault().country)
        }
        val queryString = parameters.entries.joinToString("&") { (name, value) ->
            "${encode(name)}=${encode(value)}"
        }
        val connection = URL("$SEARCH_ENDPOINT?$queryString").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("X-Android-Package", context.packageName)
            signingCertificateSha1()?.let { connection.setRequestProperty("X-Android-Cert", it) }

            val successful = connection.responseCode in 200..299
            val response = (if (successful) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (!successful) {
                val apiMessage = runCatching {
                    JSONObject(response).getJSONObject("error").optString("message")
                }.getOrNull().orEmpty()
                error(apiMessage.ifBlank { "YouTube search failed (${connection.responseCode})" })
            }

            parseSearchResponse(response, cleanQuery).also { store(cleanQuery, it) }
        } finally {
            connection.disconnect()
        }
    }

    @Synchronized
    private fun cached(query: String): YouTubeVideo? {
        val key = "v2:${Locale.getDefault().toLanguageTag()}:${query.lowercase(Locale.ROOT)}"
        cache[key]?.let { entry ->
            if (System.currentTimeMillis() - entry.storedAt <= CACHE_TTL_MS) return entry.video
            cache.remove(key)
        }
        val stored = prefs.getString(cachePreferenceKey(key), "").orEmpty()
        if (stored.isBlank()) return null
        return runCatching {
            val json = JSONObject(stored)
            val storedAt = json.getLong("storedAt")
            if (System.currentTimeMillis() - storedAt > CACHE_TTL_MS) {
                prefs.edit().remove(cachePreferenceKey(key)).apply()
                return@runCatching null
            }
            val video = YouTubeVideo(json.getString("videoId"), json.getString("title"))
            if (!VIDEO_ID.matches(video.videoId)) return@runCatching null
            cache[key] = CachedVideo(video, storedAt)
            video
        }.getOrNull()
    }

    @Synchronized
    private fun store(query: String, video: YouTubeVideo) {
        val key = "v2:${Locale.getDefault().toLanguageTag()}:${query.lowercase(Locale.ROOT)}"
        val storedAt = System.currentTimeMillis()
        cache[key] = CachedVideo(video, storedAt)
        val json = JSONObject()
            .put("videoId", video.videoId)
            .put("title", video.title)
            .put("storedAt", storedAt)
        prefs.edit().putString(cachePreferenceKey(key), json.toString()).apply()
    }

    private fun cachePreferenceKey(query: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(query.toByteArray(StandardCharsets.UTF_8))
        return "youtubeCache_${digest.take(12).joinToString("") { "%02x".format(it.toInt() and 0xFF) }}"
    }

    private fun apiKey(): String = prefs.getString(PREF_KEY, "").orEmpty().trim()
        .ifBlank { BundledConfig.youtubeApiKey(context) }

    @Suppress("DEPRECATION")
    private fun signingCertificateSha1(): String? = runCatching {
        val packageInfo = if (Build.VERSION.SDK_INT >= 28) {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
        val signature = if (Build.VERSION.SDK_INT >= 28) {
            packageInfo.signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            packageInfo.signatures?.firstOrNull()
        } ?: return@runCatching null
        MessageDigest.getInstance("SHA-1").digest(signature.toByteArray())
            .joinToString("") { byte -> "%02X".format(byte.toInt() and 0xFF) }
    }.getOrNull()

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    companion object {
        const val PREF_KEY = "youtubeApiKey"
        private const val PREFS_NAME = "siz"
        private const val SEARCH_ENDPOINT = "https://www.googleapis.com/youtube/v3/search"
        private const val CONNECT_TIMEOUT_MS = 3_000
        private const val READ_TIMEOUT_MS = 4_000
        private const val CACHE_SIZE = 32
        private const val CACHE_TTL_MS = 6 * 60 * 60_000L
        private val VIDEO_ID = YouTubeSearch.videoId

        internal fun parseSearchResponse(response: String, fallbackTitle: String): YouTubeVideo {
            val items = JSONObject(response).optJSONArray("items")
            check(items != null && items.length() > 0) { "YouTube returned no playable video" }
            val videos = (0 until items.length()).mapNotNull { index ->
                val item = items.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optJSONObject("id")?.optString("videoId").orEmpty()
                if (!VIDEO_ID.matches(id)) return@mapNotNull null
                val title = YouTubeSearch.title(item.optJSONObject("snippet")?.optString("title").orEmpty())
                YouTubeVideo(id, title)
            }
            val best = requireNotNull(videos.maxByOrNull { YouTubeSearch.rank(fallbackTitle, it.title) }) {
                "YouTube returned an invalid video ID"
            }
            return best.copy(title = best.title.ifBlank { fallbackTitle })
        }
    }
}
