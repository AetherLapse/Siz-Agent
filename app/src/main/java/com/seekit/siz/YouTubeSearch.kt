package com.seekit.siz

import java.net.URI
import java.util.Locale

internal object YouTubeSearch {
    val videoId = Regex("[A-Za-z0-9_-]{11}")

    fun linkId(query: String): String? = runCatching {
        val uri = URI(query.trim())
        if (uri.scheme !in setOf("http", "https")) return null
        val path = uri.path.orEmpty().trim('/')
        val id = when (uri.host?.lowercase(Locale.ROOT)) {
            // Real share links: youtu.be/<id>?si=... (query ignored), sometimes
            // with a trailing path segment. Only the first segment is the ID.
            "youtu.be", "www.youtu.be" -> path.substringBefore('/')
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
            "youtube-nocookie.com", "www.youtube-nocookie.com" -> when {
                path == "watch" -> uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
                path.substringBefore('/') in setOf("shorts", "embed", "live", "v") ->
                    path.substringAfter('/').substringBefore('/')
                else -> null
            }
            else -> null
        }
        id?.takeIf(videoId::matches)
    }.getOrNull()

    fun title(raw: String) = raw.replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").trim()

    // Preserve provider order on ties. Prefer an exact title or a title containing every query word.
    fun rank(query: String, title: String): Int {
        fun words(text: String) = Regex("""[\p{L}\p{N}]+""").findAll(text.lowercase(Locale.ROOT)).map { it.value }.toList()
        val requested = words(query)
        val actual = words(title)
        if (requested.isEmpty()) return 0
        if (requested == actual) return 100
        val coverage = 80 * requested.count { it in actual } / requested.size
        val variant = listOf("cover", "karaoke", "remix", "shorts", "reaction").any { it in actual && it !in requested }
        return coverage - (if (variant) 18 else 0) + (if ("official" in actual) 5 else 0)
    }
}
