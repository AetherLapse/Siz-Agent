package com.seekit.siz

/** Jev classifies broad categories; only execute UI primitives if the words support them. */
internal object JevRoutePolicy {
    fun allows(route: JevRoute, raw: String): Boolean {
        if (route.confidence < .55 || route.intent == JevIntent.NO_ACTION) return false
        val text = CommandText.normalize(raw).lowercase().trim().trimEnd('.', '?', '!')
        // Compound and conversational goals belong to the planner, not a single tap/open.
        if (Regex("""\b(?:and then|then|and also)\b""").containsMatchIn(text)) return false
        return when (route.intent) {
            JevIntent.QUICK_SETTINGS -> text in setOf("quick settings", "open quick settings", "show quick settings", "pull down quick settings")
            JevIntent.NOTIFICATIONS -> text in setOf("notifications", "show notifications", "open notifications", "show my notifications")
            JevIntent.OPEN_APP -> Regex("""^(?:open|launch|start|switch to)\s+.+$""").matches(text)
            JevIntent.TAP -> Regex("""^(?:tap|press|choose|select|click)\s+.+$""").matches(text)
            JevIntent.LONG_PRESS -> Regex("""^(?:long press|press and hold)\s+.+$""").matches(text)
            JevIntent.TYPE_TEXT -> Regex("""^(?:type|write|enter|input)\s+.+$""").matches(text)
            JevIntent.SUBMIT -> text in setOf("submit", "hit enter", "press enter", "search now", "send it")
            JevIntent.SCROLL_DOWN -> text in setOf("scroll down", "go down")
            JevIntent.SCROLL_UP -> text in setOf("scroll up", "go up")
            JevIntent.SWIPE_LEFT -> text in setOf("swipe left", "slide left")
            JevIntent.SWIPE_RIGHT -> text in setOf("swipe right", "slide right")
            JevIntent.BACK -> text in setOf("back", "go back")
            JevIntent.HOME -> text in setOf("home", "go home")
            JevIntent.RECENTS -> text in setOf("recents", "show recents", "open recents", "recent apps")
            JevIntent.GENERAL_QUESTION -> !CommandParser.looksLikeTask(text)
            JevIntent.NO_ACTION -> false
        }
    }
}
