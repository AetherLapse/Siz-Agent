package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchClientTest {

    private val serp = """
        <div class="result results_links results_links_deep web-result">
          <h2 class="result__title">
            <a rel="nofollow" class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fwww.flipkart.com%2Frealme-p4-power&amp;rut=abc">Realme P4 Power 5G ( 8GB, 256GB ) - Flipkart</a>
          </h2>
          <a class="result__snippet" href="#">Realme P4 Power price in India starts at <b>Rs. 21,999</b> for the 8GB/256GB variant.</a>
        </div>
        <div class="result results_links web-result">
          <h2 class="result__title">
            <a rel="nofollow" class="result__a" href="https://www.91mobiles.com/realme-p4-power-price">Realme P4 Power Price in India, Specifications</a>
          </h2>
          <a class="result__snippet" href="#">Latest price Rs. 22,499. Launched with a 7000mAh battery.</a>
        </div>
    """.trimIndent()

    @Test fun parsesTitlesSnippetsAndUnwrapsRedirects() {
        val results = WebSearchClient.parse(serp)
        assertEquals(2, results.size)
        assertEquals("Realme P4 Power 5G ( 8GB, 256GB ) - Flipkart", results[0].title)
        assertEquals("https://www.flipkart.com/realme-p4-power", results[0].url)
        assertTrue(results[0].snippet.contains("Rs. 21,999"))
        assertEquals("https://www.91mobiles.com/realme-p4-power-price", results[1].url)
        assertTrue(results[1].snippet.contains("22,499"))
    }

    @Test fun markupIsStrippedFromText() {
        val results = WebSearchClient.parse(serp)
        assertFalse(results[0].snippet.contains("<b>"))
        assertFalse(results[0].title.contains("&amp;"))
    }

    @Test fun emptyHtmlYieldsNothing() {
        assertTrue(WebSearchClient.parse("").isEmpty())
        assertTrue(WebSearchClient.parse("<html><body>no results</body></html>").isEmpty())
    }

    @Test fun sourcesBlockIsBoundedAndNumbered() {
        val block = WebSearchClient.sourcesBlock(WebSearchClient.parse(serp))
        assertTrue(block.startsWith("[1]"))
        assertTrue(block.contains("[2]"))
        assertTrue(WebSearchClient.sourcesBlock(emptyList()) == "(no results)")
        val tiny = WebSearchClient.sourcesBlock(WebSearchClient.parse(serp), budget = 40)
        assertTrue("budget ignored: $tiny", tiny.length <= 40)
    }

    @Test fun rewriteSharpensPriceWeatherAndNewsQueries() {
        assertEquals(
            "what is the bitcoin price today INR",
            WebSearchClient.rewriteQuery("what is the bitcoin price"),
        )
        // Named currency / recency are not duplicated.
        assertEquals(
            "bitcoin price in USD today",
            WebSearchClient.rewriteQuery("bitcoin price in USD today"),
        )
        assertEquals(
            "weather in Meerut forecast today",
            WebSearchClient.rewriteQuery("weather in Meerut"),
        )
        assertEquals(
            "Android news latest today",
            WebSearchClient.rewriteQuery("Android news"),
        )
        assertEquals("who is Ada Lovelace", WebSearchClient.rewriteQuery("who is Ada Lovelace?"))
    }

    @Test fun parsesLiteFallbackResults() {
        val lite = """
            <table>
              <tr><td><a rel="nofollow" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fbtc&amp;rut=x" class='result-link'>Bitcoin price today</a></td></tr>
              <tr><td class='result-snippet'>Bitcoin trades at <b>Rs. 81,23,456</b> today.</td></tr>
            </table>
        """.trimIndent()
        val results = WebSearchClient.parseLite(lite)
        assertEquals(1, results.size)
        assertEquals("Bitcoin price today", results[0].title)
        assertEquals("https://example.com/btc", results[0].url)
        assertTrue(results[0].snippet.contains("81,23,456"))
        assertTrue(WebSearchClient.parseLite("").isEmpty())
    }

    @Test fun fallbackIsNeverABareRefusal() {
        val empty = WebSearchClient.fallbackMessage("bitcoin price", emptyList(), canOpenSearch = true)
        assertTrue(empty.contains("couldn't pull a live result"))
        assertTrue(empty.contains("search the web for bitcoin price"))

        val withResults = WebSearchClient.fallbackMessage(
            "bitcoin price", WebSearchClient.parse(serp), canOpenSearch = false,
        )
        assertTrue(withResults.contains("Closest:"))
        assertTrue(withResults.contains("Realme P4 Power"))
        assertTrue(withResults.contains("Try asking again"))

        assertTrue(WebSearchClient.looksUnconfirmed("I could not confirm the price."))
        assertFalse(WebSearchClient.looksUnconfirmed("Flipkart lists it at Rs. 21,999."))
    }
}
