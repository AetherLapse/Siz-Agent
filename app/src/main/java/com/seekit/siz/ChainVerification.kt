package com.seekit.siz

import java.util.Locale

/**
 * Pure verification helpers for direct-action chains.
 *
 * A planner receipt is only VERIFIED when the thing it claims was read back:
 * a real YouTube video URL (not a slug invented from the query), the exact
 * text present in the WhatsApp compose field, or a search results page.
 * "paper-rings" is 11 characters, so length alone cannot reject
 * https://youtu.be/paper-rings — slug-shaped IDs must be rejected too.
 */
internal object ChainVerification {

    private val urlRegex = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val videoIdRegex = Regex("[A-Za-z0-9_-]{11}")
    private val slugRegex = Regex("[a-z]+(?:-[a-z]+)+")

    /** Extract a verified YouTube watch URL from [text], or null. */
    fun verifiedYoutubeUrl(text: String?, query: String? = null): String? {
        if (text.isNullOrBlank()) return null
        for (match in urlRegex.findAll(text)) {
            val candidate = match.value.trimEnd('.', ',', ')', ']', '}', '!', '?')
            val id = YouTubeSearch.linkId(candidate) ?: continue
            if (!videoIdRegex.matches(id)) continue
            if (isSlugId(id, query)) continue
            return "https://youtu.be/$id"
        }
        return null
    }

    fun containsYoutubeUrl(text: String): Boolean =
        text.contains("youtu.be/", ignoreCase = true) ||
            text.contains("youtube.com/", ignoreCase = true)

    /**
     * True when [text] carries a YouTube URL that is not exactly the
     * clipboard-verified one. Such text must never be typed/pasted.
     */
    fun hasUnverifiedYoutubeUrl(text: String, verifiedClipboard: String?): Boolean {
        if (!containsYoutubeUrl(text)) return false
        val verified = verifiedYoutubeUrl(verifiedClipboard) ?: return true
        return verifiedYoutubeUrl(text) != verified
    }

    private fun isSlugId(id: String, query: String?): Boolean {
        val slug = query?.lowercase(Locale.ROOT)
            ?.replace(Regex("[^a-z0-9]+"), "-")?.trim('-')
        if (!slug.isNullOrBlank() && id.equals(slug, ignoreCase = true)) return true
        // Dictionary-word slugs (paper-rings, raabta-song) are invented links,
        // not video IDs. A real ID matching this shape is vanishingly unlikely.
        return slugRegex.matches(id)
    }

    /** Paste/type proof: the compose field itself must contain [expected]. */
    fun pasteVerified(fieldText: String?, expected: String): Boolean {
        val field = fieldText?.trim().orEmpty()
        val want = expected.trim()
        if (field.isBlank() || want.isBlank()) return false
        // WhatsApp hint text ("Message") is not content.
        if (field.equals("Message", ignoreCase = true)) return false
        return field.contains(want)
    }

    /**
     * Search-submit proof: screen changed, query is visible, and we are no
     * longer just sitting in the editable search box with suggestions.
     */
    fun searchResultsVerified(
        before: String,
        after: String,
        query: String,
        stillEditing: Boolean,
    ): Boolean {
        if (after.isBlank() || after == before) return false
        if (stillEditing) return false
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) return false
        val screen = after.lowercase(Locale.ROOT)
        val queryVisible = q.split(Regex("\\s+")).filter { it.length > 2 }
            .all { screen.contains(it) }
        val resultsMarker = listOf(
            "results", "all", "images", "videos", "news", "maps", "shopping",
            "people also ask", "top stories", "web results",
        ).any { screen.contains(it) }
        return queryVisible && resultsMarker
    }

    /**
     * A planner "done" message must not claim copy/paste/send success that
     * no VERIFIED receipt in [history] supports.
     */
    fun unsupportedDoneClaim(message: String, history: List<String>): Boolean {
        val m = message.lowercase(Locale.ROOT)
        val joined = history.joinToString("\n")
        val claimsPaste = listOf("pasted", "paste it", "in your whatsapp chat", "in the chat with", "draft is ready", "review it and tap send")
            .any { m.contains(it) }
        if (claimsPaste && !joined.contains("whatsapp_send VERIFIED") &&
            !joined.contains("paste VERIFIED")
        ) return true
        val claimsCopied = m.contains("copied") || m.contains("link is ready")
        if (claimsCopied && !joined.contains("youtube_search VERIFIED") &&
            !joined.contains("verify_clipboard VERIFIED")
        ) return true
        val claimsSent = m.contains("sent to") || m.contains("message sent")
        if (claimsSent && !joined.contains("whatsapp_send VERIFIED")) return true
        return false
    }
}

/**
 * Routing guard: plain search is a quick direct action; search with
 * additional context (copy link, send, share, then...) is a chain and
 * must go to the planner / direct-action registry, never the quick search
 * that would swallow the extra steps into the query.
 */
internal object ChainRouting {

    private val additionalMarkers = listOf(
        "copy link", "copy the link", "copy its link", "copy url",
        "send it", "send to", "send the link", "share it", "share the link",
        "paste", "whatsapp", "telegram", "forward",
        "and then", "then send", "then copy", "then share", "after that",
        "open the first", "first result and", "download it",
    )

    fun hasAdditionalContext(text: String): Boolean {
        val t = text.lowercase(Locale.ROOT)
        if (additionalMarkers.any { t.contains(it) }) return true
        // "search X and <verb>" / "find X, copy/send/share..."
        return Regex("""\b(?:and|,)\s+(?:copy|send|share|paste|forward|open|download)\b""")
            .containsMatchIn(t)
    }

    fun isPlainSearch(text: String): Boolean {
        val t = text.trim().lowercase(Locale.ROOT)
        val searchLike = listOf("search", "find", "google", "look up", "youtube")
            .any { t.startsWith(it) }
        return searchLike && !hasAdditionalContext(t)
    }
}
