package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParserTest {
    @Test fun parsesTap() = assertEquals(VoiceCommand.Tap("Search"), CommandParser.parse("tap Search"))
    @Test fun parsesType() = assertEquals(VoiceCommand.TypeText("hello there"), CommandParser.parse("type hello there"))
    @Test fun defaultsToQuestion() = assertTrue(CommandParser.parse("why is the sky blue") is VoiceCommand.Question)
    @Test fun plansYouTubeSearch() {
        val plan = CommandParser.plan("Open YouTube and search for SereneOS")
        assertTrue(plan.first() is VoiceCommand.OpenApp)
        assertTrue(plan.any { it is VoiceCommand.Tap && it.label == "search" })
        assertTrue(plan.any { it is VoiceCommand.TypeText && it.text == "SereneOS" })
        assertTrue(plan.last() is VoiceCommand.Submit)
    }
    @Test fun plansGoogleSearchWithoutLosingSecondClause() {
        val plan = CommandParser.plan("Open Google and Search for SereneOS")
        assertEquals(VoiceCommand.OpenApp("Google"), plan.first())
        assertTrue(plan.any { it == VoiceCommand.TypeText("SereneOS") })
        assertEquals(VoiceCommand.Submit, plan.last())
    }
    @Test fun stripsConversationalTapPrepositions() {
        assertEquals(VoiceCommand.Tap("ask Google"), CommandParser.parse("tap on ask Google"))
        assertEquals(VoiceCommand.Tap("search"), CommandParser.parse("tap on the search button"))
        assertEquals(VoiceCommand.Tap("profile"), CommandParser.parse("tap at the profile tab"))
    }
    @Test fun incompleteCompoundCommandIsDelegatedWhole() {
        assertTrue(CommandParser.plan("open WhatsApp and send Maria hello").isEmpty())
    }
    @Test fun recognizesGoalStyleTask() {
        assertTrue(CommandParser.looksLikeTask("play a song on YouTube"))
    }
    @Test fun localPlansDoNotUseFixedWaits() {
        val plan = CommandParser.plan("Open YouTube and search for Raabta")
        assertTrue(plan.none { it is VoiceCommand.Wait })
    }
    @Test fun parsesScreenshot() = assertEquals(VoiceCommand.Screenshot, CommandParser.parse("take a screenshot"))
    @Test fun parsesLockScreen() = assertEquals(VoiceCommand.LockScreen, CommandParser.parse("lock my phone"))
}
