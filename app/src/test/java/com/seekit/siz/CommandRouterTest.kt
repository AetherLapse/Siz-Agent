package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandRouterTest {

    private fun decide(text: String, planner: Boolean = true, jev: Boolean = true) =
        CommandRouter.decide(text, planner, jev)

    @Test fun jevIsOff() {
        assertFalse("Jev must stay disabled until the alias tier proves itself", RouterFlags.USE_JEV)
    }

    @Test fun jevIsNeverChosenEvenWhenConfigured() {
        val decision = decide("open WhatsApp and then message mom", planner = false, jev = true)
        assertTrue(decision.kind != CommandRouter.Kind.JEV)
    }

    @Test fun shortActionPhrasesStayLocal() {
        listOf("go back", "home", "scroll down", "take a screenshot", "torch on").forEach { phrase ->
            val decision = decide(phrase)
            assertEquals("$phrase should not reach a network model", CommandRouter.Kind.ALIAS, decision.kind)
        }
    }

    @Test fun aliasCarriesTheRightTarget() {
        assertEquals(VoiceCommand.Back, decide("back").command)
        assertEquals(ExtensionCommand.Battery, decide("battery").extension)
    }

    @Test fun scriptedMultiStepStaysLocal() {
        val decision = decide("tap search and then type weather")
        assertEquals(CommandRouter.Kind.PLAN, decision.kind)
        assertTrue(decision.plan.isNotEmpty())
    }

    @Test fun complexPhrasesGoToThePlanner() {
        val decision = decide("open instagram and send a message to the first person in my chat list")
        assertEquals(CommandRouter.Kind.PLANNER, decision.kind)
        assertEquals("additional context chain", decision.note)
    }

    @Test fun unknownSimplePhraseFallsBackToThePlannerOnlyWhenConfigured() {
        val withKey = decide("do the thing with the account settings")
        assertEquals(CommandRouter.Kind.PLANNER, withKey.kind)

        val withoutKey = decide("do the thing with the account settings", planner = false)
        assertEquals(CommandRouter.Kind.SINGLE, withoutKey.kind)
    }

    @Test fun blankInputIsASingleStepNotANetworkCall() {
        val decision = decide("   ", planner = true)
        assertEquals(CommandRouter.Kind.SINGLE, decision.kind)
    }

    @Test fun aliasesBeatThePlannerEveryTime() {
        // "describe this screen" is 3 words but the alias tier must still own it.
        val decision = decide("describe this screen")
        assertEquals(CommandRouter.Kind.ALIAS, decision.kind)
        assertEquals(ExtensionCommand.Screen(), decision.extension)
    }

    @Test fun punctuationAndCaseDoNotMatter() {
        assertEquals(CommandRouter.Kind.ALIAS, decide("Go Back.").kind)
        assertEquals(CommandRouter.Kind.ALIAS, decide("SCROLL DOWN!").kind)
    }

    @Test fun noteExplainsTheDecision() {
        assertTrue(decide("back").note.startsWith("alias"))
        assertEquals("complex phrase", decide("open settings and then turn on wifi and then go back and then open chrome").note)
    }
}
