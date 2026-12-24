package com.seekit.siz

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * Keyless web lookup for factual questions ("what's the price of Realme P4 Power").
 *
 * The planner has no browsing, so it would answer a price question from training data — wrong by a year. This
 * fetches the top results from DuckDuckGo's HTML endpoint, which needs no key, and hands the snippets to the
 * planner as sources. Queries are rewritten for price/weather/news, a failed/empty HTML search is retried
 * against DuckDuckGo Lite, and [parse]/[parseLite]/[rewriteQuery] are pure so the handling is unit-tested.
 */
object WebSearchClient {

    data class Result(val title: String, val url: String, val snippet: String)

    private val resultLink = Regex(
        """(?s)<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
    )
    private val resultSnippet = Regex(
        """(?s)class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</a>""",
    )
    private val tag = Regex("""<[^>]+>""")
    private val redirectPrefix = "//duckduckgo.com/l/?uddg="
    private val liteLink = Regex(
        """(?s)<a[^>]*class=['"][^'"]*result-link[^'"]*['"][^>]*href=['"]([^'"]+)['"][^>]*>(.*?)</a>""" +
            """|(?s)<a[^>]*href=['"]([^'"]+)['"][^>]*class=['"][^'"]*result-link[^'"]*['"][^>]*>(.*?)</a>""",
    )
    private val liteSnippet = Regex(
        """(?s)class=['"][^'"]*result-snippet[^'"]*['"][^>]*>(.*?)</td>""",
    )

    /** Parses the DuckDuckGo HTML SERP. Tolerant of markup drift: anything unparseable is simply skipped. */
    fun parse(html: String, limit: Int = 5): List<Result> {
        if (html.isBlank()) return emptyList()
        val snippets = resultSnippet.findAll(html).map { clean(it.groupValues[1]) }.toList()
        return resultLink.findAll(html)
            .mapIndexed { index, match ->
                Result(
                    title = clean(match.groupValues[2]),
                    url = unwrap(match.groupValues[1]),
                    snippet = snippets.getOrElse(index) { "" },
                )
            }
            .filter { it.title.isNotBlank() }
            .take(limit)
            .toList()
    }

    /**
     * Sharpens a spoken question into a query whose snippets actually contain the figure. Price questions get
     * "today" (and INR unless a currency was named), weather gets "forecast", news gets "latest". Pure.
     */
    fun rewriteQuery(query: String): String {
        val text = query.trim().trimEnd('?', '.')
        if (text.isBlank()) return text
        val lower = text.lowercase()
        val additions = mutableListOf<String>()
        when {
            Regex("""\b(price|prices|cost|how much|worth|rate)\b""").containsMatchIn(lower) -> {
                if (!lower.contains("price")) additions += "price"
                if (!Regex("""\b(today|now|current|latest)\b""").containsMatchIn(lower)) additions += "today"
                if (!Regex("""\b(inr|usd|rupees?|dollars?)\b|₹|\$""").containsMatchIn(lower)) additions += "INR"
            }
            Regex("""\b(weather|forecast|temperature|rain)\b""").containsMatchIn(lower) -> {
                if (!lower.contains("forecast")) additions += "forecast"
                if (!Regex("""\b(today|tomorrow|now|current)\b""").containsMatchIn(lower)) additions += "today"
            }
            Regex("""\b(news|headlines?)\b""").containsMatchIn(lower) -> {
                if (!Regex("""\b(latest|today|current)\b""").containsMatchIn(lower)) additions += "latest today"
            }
        }
        return (listOf(text) + additions).joinToString(" ")
    }

    /** Parses DuckDuckGo Lite SERP (the fallback source). Same tolerance rules as [parse]. */
    fun parseLite(html: String, limit: Int = 5): List<Result> {
        if (html.isBlank()) return emptyList()
        val snippets = liteSnippet.findAll(html).map { clean(it.groupValues[1]) }.toList()
        return liteLink.findAll(html)
            .mapIndexed { index, match ->
                val href = match.groupValues[1].ifBlank { match.groupValues[3] }
                val title = match.groupValues[2].ifBlank { match.groupValues[4] }
                Result(clean(title), unwrap(href), snippets.getOrElse(index) { "" })
            }
            .filter { it.title.isNotBlank() }
            .take(limit)
            .toList()
    }

    /** True when a sourced answer gave up; the caller then shows [fallbackMessage] instead of a bare refusal. */
    fun looksUnconfirmed(answer: String): Boolean {
        val lower = answer.lowercase()
        return listOf(
            "could not confirm", "couldn't confirm", "could not find", "couldn't find",
            "no results", "not contain the answer", "unable to confirm",
        ).any { lower.contains(it) }
    }

    /**
     * Honest fallback when search/planner could not pin down the figure: say what was found (closest result)
     * and offer the browser search — never a bare "couldn't find". Pure.
     */
    fun fallbackMessage(query: String, results: List<Result>, canOpenSearch: Boolean): String {
        val offer = if (canOpenSearch) {
            " Say \u201csearch the web for ${query.trim().take(60)}\u201d and I'll open the full results."
        } else {
            " Try asking again in a bit."
        }
        val closest = results.firstOrNull { it.snippet.isNotBlank() } ?: results.firstOrNull()
        return if (closest == null) {
            "I couldn't pull a live result for \u201c${query.trim().take(60)}\u201d just now.$offer"
        } else {
            val detail = closest.snippet.ifBlank { closest.title }.take(160).trim()
            "The results I found don't pin down an exact figure. Closest: ${closest.title} — $detail.$offer"
        }
    }

    /**
     * Network call with one retry on a second source: rewritten query on DuckDuckGo HTML first, then the same
     * query on DuckDuckGo Lite if that came back empty/blocked. Returns an empty list on any failure — a
     * missing search must never break an answer. Two attempts max, so the voice watchdog still fits.
     */
    fun search(query: String, limit: Int = 5): List<Result> {
        val rewritten = rewriteQuery(query)
        val htmlResults = fetch("https://html.duckduckgo.com/html/", rewritten)?.let { parse(it, limit) }
        if (!htmlResults.isNullOrEmpty()) return htmlResults
        val liteResults = fetch("https://lite.duckduckgo.com/lite/", rewritten)?.let { parseLite(it, limit) }
        return liteResults.orEmpty()
    }

    private fun fetch(endpoint: String, query: String): String? = runCatching {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 5_000
            connection.readTimeout = 7_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android 17; Mobile) Siz/0.9")
            connection.outputStream.use { it.write("q=${URLEncoder.encode(query, "UTF-8")}".toByteArray()) }
            if (connection.responseCode !in 200..299) return@runCatching null
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    /** Compact source block for the planner prompt: title, snippet and URL, three lines each. */
    fun sourcesBlock(results: List<Result>, budget: Int = 1_600): String {
        if (results.isEmpty()) return "(no results)"
        val builder = StringBuilder()
        results.forEachIndexed { index, result ->
            val entry = buildString {
                append("[").append(index + 1).append("] ").append(result.title).append('\n')
                if (result.snippet.isNotBlank()) append(result.snippet).append('\n')
                append(result.url).append('\n')
            }
            if (builder.length + entry.length > budget) return@forEachIndexed
            builder.append(entry).append('\n')
        }
        return builder.toString().trim().ifBlank { "(no results)" }
    }

    private fun unwrap(href: String): String {
        val normalised = if (href.startsWith("//")) "https:$href" else href
        val marker = normalised.indexOf(redirectPrefix)
        if (marker < 0) return normalised
        val encoded = normalised.substring(marker + redirectPrefix.length).substringBefore('&')
        return runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(normalised)
    }

    private fun clean(raw: String): String = tag.replace(raw, " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#x27;", "'")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private object URLEncoder {
        fun encode(value: String, charset: String): String =
            java.net.URLEncoder.encode(value, charset)
    }
}
