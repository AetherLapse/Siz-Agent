package com.seekit.siz

import org.json.JSONArray
import org.json.JSONObject

/**
 * "Suggest me some songs" — rows come from the user's configured model as structured JSON,
 * never from a hardcoded list. Each row's Play button routes through the existing PlayMedia flow.
 */
internal data class SongSuggestionRequest(val topic: String) {
    companion object {
        private val pattern = Regex(
            "^(?:please\\s+)?(?:suggest|recommend|give me|show me)\\s+(?:me\\s+)?(?:some\\s+|a few\\s+|\\d+\\s+)?" +
                "(.*?\\b(?:songs?|tracks?|music)\\b.*)$",
            RegexOption.IGNORE_CASE,
        )

        fun parse(raw: String): SongSuggestionRequest? {
            val match = pattern.matchEntire(raw.trim().trimEnd('.', '!', '?')) ?: return null
            // "play some songs" is playback, not a suggestion request; it never matches above.
            return SongSuggestionRequest(match.groupValues[1].trim().ifBlank { "songs" })
        }
    }
}

internal data class SongSuggestion(val title: String, val artist: String, val reason: String = "") {
    val playQuery: String get() = if (artist.isBlank()) title else "$title $artist"
}

internal object SongSuggestions {
    fun prompt(topic: String): String =
        "Suggest 6 real, well-known songs matching this request: \"$topic\". " +
            "Reply with ONLY a JSON array, no markdown fences, in this exact shape: " +
            "[{\"title\":\"Song name\",\"artist\":\"Artist\",\"reason\":\"one short line\"}]. " +
            "Use real songs and real artists only; do not invent tracks."

    /** Tolerant of code fences and a wrapping object; drops rows without a title, dedupes. */
    fun parse(raw: String, limit: Int = 8): List<SongSuggestion> {
        val cleaned = raw.trim()
            .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val array: JSONArray = runCatching {
            when {
                cleaned.startsWith("[") -> JSONArray(cleaned)
                cleaned.startsWith("{") -> {
                    val obj = JSONObject(cleaned)
                    obj.optJSONArray("songs") ?: obj.optJSONArray("results") ?: JSONArray()
                }
                else -> JSONArray()
            }
        }.getOrDefault(JSONArray())
        val seen = mutableSetOf<String>()
        val songs = mutableListOf<SongSuggestion>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val title = item.optString("title").trim()
            if (title.isBlank()) continue
            val artist = item.optString("artist").trim()
            if (!seen.add("$title|$artist".lowercase())) continue
            songs += SongSuggestion(title, artist, item.optString("reason").trim())
            if (songs.size >= limit) break
        }
        return songs
    }

    fun card(topic: String, songs: List<SongSuggestion>): SizListCard = SizListCard(
        title = "Song suggestions",
        headline = topic.replaceFirstChar { it.uppercase() },
        rows = songs.mapIndexed { index, song ->
            SizListRow(
                id = "song-$index",
                title = song.title,
                subtitle = listOf(song.artist, song.reason).filter { it.isNotBlank() }.joinToString(" · "),
                actionLabel = "▶ Play",
                action = SizRowAction.Play(song.playQuery),
            )
        },
        emptyText = "No usable suggestions came back. Try asking again.",
        footer = "Suggested by your model · tap Play to hear one",
    )
}
