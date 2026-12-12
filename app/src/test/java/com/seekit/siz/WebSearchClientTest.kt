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
}
