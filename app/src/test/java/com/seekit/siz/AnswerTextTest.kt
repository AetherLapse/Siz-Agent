package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerTextTest {

    @Test fun boldMarkersAreRemoved() {
        assertEquals("Budget (rough range)", AnswerText.plain("**Budget** (rough range)"))
        assertEquals("Two things: price and size", AnswerText.plain("**Two things**: price and size"))
    }

    @Test fun bulletsBecomeMiddots() {
        val raw = "- **Budget** (rough range)\n- **OS preference** — Android or iPhone"
        assertEquals("· Budget (rough range)\n· OS preference — Android or iPhone", AnswerText.plain(raw))
    }

    @Test fun headingsLoseTheirHashes() {
        assertEquals("Picks\nSome text", AnswerText.plain("## Picks\nSome text"))
    }

    @Test fun inlineCodeAndFencesAreStripped() {
        assertEquals("run assembleDebug now", AnswerText.plain("run `assembleDebug` now"))
        assertEquals("code here", AnswerText.plain("```\ncode here\n```"))
    }

    @Test fun italicsAreUnwrappedButArithmeticIsLeftAlone() {
        assertEquals("really good", AnswerText.plain("*really* good"))
        assertEquals("2 * 3 * 4", AnswerText.plain("2 * 3 * 4"))
    }

    @Test fun theExactAnswerFromThePhoneIsCleaned() {
        val raw = """I can help with that, but a good pick depends on a few things:

- **Budget** (rough range)
- **OS preference** — Android or iPhone
- **What matters most** — camera, battery life, gaming/performance"""
        val clean = AnswerText.plain(raw)
        assertFalse("markers survived: $clean", clean.contains("**"))
        assertTrue(clean.startsWith("I can help with that"))
        assertTrue(clean.contains("· Budget (rough range)"))
        assertTrue(clean.contains("· OS preference"))
    }

    @Test fun plainTextPassesThroughUnchanged() {
        val plain = "Done — the video is playing."
        assertEquals(plain, AnswerText.plain(plain))
    }

    @Test fun extraBlankLinesCollapse() {
        assertEquals("a\n\nb", AnswerText.plain("a\n\n\n\nb"))
    }

    @Test fun detectsMarkup() {
        assertTrue(AnswerText.looksMarkedUp("- **x**"))
        assertFalse(AnswerText.looksMarkedUp("just a sentence"))
    }

    @Test fun rowsKeepBulletsAndBoldRanges() {
        val rows = AnswerText.rows("- **Budget** (rough range)\n- OS preference")
        assertEquals(2, rows.size)
        assertTrue(rows[0].bullet)
        assertEquals("Budget (rough range)", rows[0].text)
        assertEquals(listOf(0 until 6), rows[0].bold)
        assertTrue(rows[1].bullet)
        assertEquals("OS preference", rows[1].text)
        assertTrue(rows[1].bold.isEmpty())
    }

    @Test fun rowsDropHeadingsAndFences() {
        val rows = AnswerText.rows("## Picks\n\n```\nignore me\n```\nReal line")
        assertEquals(listOf("Picks", "", "Real line"), rows.map { it.text })
    }

    @Test fun rowsHandlePlainParagraphs() {
        val rows = AnswerText.rows("One sentence.\nAnother sentence.")
        assertEquals(2, rows.size)
        assertFalse(rows[0].bullet)
        assertTrue(rows[0].bold.isEmpty())
    }

    @Test fun boldOffsetsSurviveInlineCodeAndItalics() {
        // The regression that broke the card: ranges measured before stripping markers pointed past the text.
        val rows = AnswerText.rows("**Rs. 21,999** for `8GB` and *256GB* storage")
        assertEquals(1, rows.size)
        assertEquals("Rs. 21,999 for 8GB and 256GB storage", rows[0].text)
        val span = rows[0].bold.single()
        assertEquals("Rs. 21,999", rows[0].text.substring(span.first, span.last + 1))
        assertTrue(span.last < rows[0].text.length)
    }

    @Test fun everyBoldRangeIsInBounds() {
        val raw = "- **Bold** then `code` then *italic*\n- **All bold item**\nPlain **tail** end"
        assertEquals(3, AnswerText.rows(raw).size)
        AnswerText.rows(raw).forEach { row ->
            row.bold.forEach { range ->
                assertTrue("range $range outside ${row.text}", range.last < row.text.length && range.first >= 0)
            }
        }
    }
}
