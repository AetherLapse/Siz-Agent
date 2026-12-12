package com.seekit.siz

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * Keyless web lookup for factual questions ("what's the price of Realme P4 Power").
 *
 * The planner has no browsing, so it would answer a price question from training data — wrong by a year. This
 * fetches the top results from DuckDuckGo's HTML endpoint, which needs no key, and hands the snippets to the
 * planner as sources. [parse] is pure so the HTML handling is unit-tested.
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

    /** Network call. Returns an empty list on any failure — a missing search must never break an answer. */
    fun search(query: String, limit: Int = 5): List<Result> = runCatching {
        val connection = URL("https://html.duckduckgo.com/html/").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 6_000
            connection.readTimeout = 9_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android 17; Mobile) Siz/0.9")
            connection.outputStream.use { it.write("q=${URLEncoder.encode(query, "UTF-8")}".toByteArray()) }
            if (connection.responseCode !in 200..299) return emptyList()
            val html = connection.inputStream.bufferedReader().use { it.readText() }
            parse(html, limit)
        } finally {
            connection.disconnect()
        }
    }.getOrDefault(emptyList())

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
