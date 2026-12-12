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
        assertEquals(ExtensionCommand.Notifications(false), ExtensionCommandParser.parse("read notifications"))
        assertEquals(ExtensionCommand.Notifications(true), ExtensionCommandParser.parse("summarize notifications"))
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
