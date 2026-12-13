package com.seekit.siz

import org.junit.Assert.*
import org.junit.Test

class ExtensionCommandTest {
    @Test fun preservesReplyBodyAndExactSender() {
        assertEquals(ExtensionCommand.Reply("Mom", "I'll be home soon for me"),
            ExtensionCommandParser.parse("reply to Mom saying I'll be home soon for me"))
    }

    @Test fun directCallRequiresAnExplicitRecipient() {
        assertEquals(ExtensionCommand.Call("Mom"), ExtensionCommandParser.parse("call Mom"))
        assertNull(ExtensionCommandParser.parse("call"))
    }

    @Test fun recognizesVisualAndNotificationRequestsSeparately() {
        assertEquals(ExtensionCommand.Screen("Hindi"),
            ExtensionCommandParser.parse("translate this page into Hindi"))
        assertEquals(ExtensionCommand.Screen("French"),
            ExtensionCommandParser.parse("translate my screen to French"))
        assertEquals(ExtensionCommand.Notifications(false), ExtensionCommandParser.parse("read notifications"))
        assertEquals(ExtensionCommand.Notifications(true), ExtensionCommandParser.parse("summarize notifications"))
    }

    @Test fun recognizesScreenRequestVariants() {
        listOf(
            "summarise my screen",
            "Summarize my screen",
            "summarise this screen.",
            "describe my screen",
            "what's on my screen",
            "what is on my display",
            "read my screen",
            "what do you see",
            "what can you see please",
            "(Please scan the screenshot for me!)",
            "explain page",
            "analyse this display",
            "analyze image",
            "what’s on the display?",
        ).forEach { phrase ->
            assertEquals(phrase, ExtensionCommand.Screen(), ExtensionCommandParser.parse(phrase))
        }
    }

    @Test fun leavesNonScreenSummaryUnmatched() {
        assertNull(ExtensionCommandParser.parse("summarize this article into bullet points"))
    }

    @Test fun catalogStaysSparseAndItsEntriesStayUnique() {
        assertTrue(SkillCatalog.all.size >= 100)
        assertEquals(SkillCatalog.all.size, SkillCatalog.all.map { it.id }.toSet().size)
        assertTrue(SkillCatalog.shortlist("call Mom").size <= 8)
        assertTrue(SkillCatalog.shortlist("call Mom").any { it.id == "call.contact" })
    }

    @Test fun sensitiveNotificationTextIsFiltered() {
        assertTrue(SensitiveText.isSensitive("verification code 123456"))
        assertFalse(SensitiveText.isSensitive("Your parcel is arriving today"))
    }
}
