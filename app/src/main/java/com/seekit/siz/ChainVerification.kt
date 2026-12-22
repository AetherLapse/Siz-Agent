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

    // Scheme-ful URLs, plus bare YouTube hosts (some share sheets / clipboard
    // managers strip the scheme: "youtu.be/<id>?si=...").
    private val urlRegex = Regex(
        """(?:https?://[^\s"'<>]+|(?:www\.|m\.|music\.)?(?:youtube\.com|youtube-nocookie\.com|youtu\.be)/[^\s"'<>]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val videoIdRegex = Regex("[A-Za-z0-9_-]{11}")
    private val slugRegex = Regex("[a-z]+(?:-[a-z]+)+")

    /** Extract a verified YouTube watch URL from [text], or null. */
    fun verifiedYoutubeUrl(text: String?, query: String? = null): String? {
        if (text.isNullOrBlank()) return null
        for (match in urlRegex.findAll(text)) {
            val raw = match.value.trimEnd('.', ',', ')', ']', '}', '!', '?')
            val candidate = if (raw.contains("://")) raw else "https://$raw"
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

    /**
     * Why a clipboard read-back failed verification, stated honestly. An
     * empty read is NOT a slug link: Android 10+ returns null/empty to apps
     * without window focus, and Siz's overlay is FLAG_NOT_FOCUSABLE while
     * awake — the "Copied" snackbar showed, yet verify blamed a slug and
     * the planner looped on verify_clipboard. Keep the causes distinct so
     * the receipt (and the planner) reacts to the real one.
     */
    fun clipboardFailureReason(clip: String?, expected: String): String = when {
        clip.isNullOrBlank() ->
            "clipboard read-back empty/unreadable (Android focus restriction); " +
                "retry copy via Share once, then verify once; do not repeat verify_clipboard without copying again"
        containsYoutubeUrl(clip) ->
            "clipboard is not a verified YouTube video URL (slug/invented link rejected); " +
                "retry copy via Share once, then verify once; never paste unverified"
        else ->
            "clipboard read-back mismatch for \"$expected\"; retry copy once, then verify once"
    }

    /** How many verify_clipboard failures this run has already recorded. */
    fun clipboardVerifyFailures(history: List<String>): Int =
        history.count { it.startsWith("verify_clipboard FAILED") }

    /**
     * True when the planner wants to verify again after a failure without
     * any intervening copy step. Re-verifying an unchanged clipboard can
     * never pass — that was the turn 6-10 loop. A copy step is a verified
     * "Copy link"/"Copy" tap or a youtube_search/google_search copy_link.
     */
    fun verifyRepeatWithoutCopy(history: List<String>): Boolean {
        val lastFailure = history.indexOfLast { it.startsWith("verify_clipboard FAILED") }
        if (lastFailure < 0) return false
        val copiedSince = history.drop(lastFailure + 1).any { entry ->
            val e = entry.lowercase(Locale.ROOT)
            (e.contains("copy link") || e.contains("copy_link") || e.contains("tap \"copy\"")) &&
                e.contains("verified")
        }
        return !copiedSince
    }

    /** "find paper rings on YouTube and send..." -> "paper rings", for one auto copy-retry. */
    fun youtubeQueryFromGoal(goal: String): String? {
        val m = Regex(
            """\b(?:find|search(?:\s+for)?|play|open)\s+(.+?)\s+on\s+youtube\b""",
            RegexOption.IGNORE_CASE,
        ).find(goal) ?: return null
        return m.groupValues[1].trim().trim('"', '\'').takeIf(String::isNotBlank)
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
        "then send", "then copy", "then share",
        "open the first", "first result and", "download it",
    )

    private val andVerb = Regex("""\b(?:and|,)\s+(?:copy|send|share|paste|forward|open|download|play)\b|\bthen\s+(?:copy|send|share|paste|forward|download|play)\b""")
    private val searchStarts = arrayOf("search", "find", "google", "look up", "youtube")

    fun hasAdditionalContext(text: String): Boolean {
        val t = text.lowercase(Locale.ROOT)
        if (additionalMarkers.any { t.contains(it) }) return true
        // "search X and <verb>" / "find X, copy/send/share..."
        return andVerb.containsMatchIn(t)
    }

    fun isPlainSearch(text: String): Boolean {
        val t = text.trim().lowercase(Locale.ROOT)
        val searchLike = searchStarts.any { t.startsWith(it) }
        return searchLike && !hasAdditionalContext(t)
    }
}
