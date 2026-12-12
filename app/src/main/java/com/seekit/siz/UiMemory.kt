package com.seekit.siz

/**
 * Remembers where a label was tapped, so a repeated command does not walk the accessibility tree again.
 *
 * The tree walk is the slow part of every tap: `activateBestMatch` visits every visible node and scores it against
 * the label, which is milliseconds on a small screen and much worse on a chat list. Most commands are repeats —
 * "back", "search", "send" — so a short-lived coordinate cache removes the walk from the hot path.
 *
 * Deliberately conservative:
 *  - scoped to one package, so a remembered point is never used in another app
 *  - expires quickly (default 60 s) because layouts move
 *  - the caller falls back to the full walk when a tap on the remembered point fails, and forgets the entry then
 *
 * Pure Kotlin: no android.* imports, so `testDebugUnitTest` covers it.
 */
object UiMemory {

    const val DEFAULT_TTL_MS = 60_000L
    private const val CAPACITY = 64

    data class Point(val x: Int, val y: Int)

    data class Entry(
        val packageName: String,
        val query: String,
        val point: Point,
        val recordedAt: Long,
    )

    private val entries = LinkedHashMap<String, Entry>()

    fun normalizeQuery(raw: String): String = raw.lowercase()
        .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun key(packageName: String, query: String) = "$packageName|${normalizeQuery(query)}"

    @Synchronized
    fun remember(packageName: String, query: String, x: Int, y: Int, now: Long) {
        val clean = normalizeQuery(query)
        if (packageName.isBlank() || clean.isBlank()) return
        val k = key(packageName, clean)
        entries.remove(k)
        entries[k] = Entry(packageName, clean, Point(x, y), now)
        while (entries.size > CAPACITY) {
            val oldest = entries.entries.minByOrNull { it.value.recordedAt } ?: break
            entries.remove(oldest.key)
        }
    }

    @Synchronized
    fun recall(packageName: String, query: String, now: Long, ttlMs: Long = DEFAULT_TTL_MS): Entry? {
        val k = key(packageName, query)
        val entry = entries[k] ?: return null
        if (now - entry.recordedAt > ttlMs) {
            entries.remove(k)
            return null
        }
        return entry
    }

    @Synchronized
    fun forget(packageName: String, query: String) {
        entries.remove(key(packageName, query))
    }

    /** Cleared when the foreground package changes: a layout is only trustworthy inside its own app. */
    @Synchronized
    fun forgetAllExcept(packageName: String) {
        entries.entries.removeAll { it.value.packageName != packageName }
    }

    @Synchronized
    fun clear() = entries.clear()

    @Synchronized
    fun size(): Int = entries.size
}
