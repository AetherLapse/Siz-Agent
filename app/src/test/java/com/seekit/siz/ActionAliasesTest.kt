package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionAliasesTest {

    @Test fun exactPhrasesResolveToTheCanonicalAction() {
        assertEquals(VoiceCommand.Back, (ActionAliases.match("go back")?.entry?.action as ActionAliases.Target.Command).command)
        assertEquals(VoiceCommand.Home, (ActionAliases.match("home")?.entry?.action as ActionAliases.Target.Command).command)
        assertEquals(VoiceCommand.Recents, (ActionAliases.match("recent apps")?.entry?.action as ActionAliases.Target.Command).command)
        assertEquals(VoiceCommand.ScrollDown, (ActionAliases.match("scroll down")?.entry?.action as ActionAliases.Target.Command).command)
    }

    @Test fun fillerAndPolitenessDoNotChangeTheMatch() {
        listOf("please go back", "could you go back please", "hey siz go back", "kindly go back now").forEach { phrase ->
            val match = ActionAliases.match(phrase)
            assertNotNull("no match for: $phrase", match)
            assertEquals(VoiceCommand.Back, (match!!.entry.action as ActionAliases.Target.Command).command)
        }
    }

    @Test fun extensionActionsAreRecognised() {
        assertEquals(ExtensionCommand.Battery, (ActionAliases.match("battery level")?.entry?.action as ActionAliases.Target.Extension).command)
        assertEquals(ExtensionCommand.Torch(true), (ActionAliases.match("turn on the flashlight")?.entry?.action as ActionAliases.Target.Extension).command)
        assertEquals(ExtensionCommand.Rotation(false), (ActionAliases.match("turn off rotation")?.entry?.action as ActionAliases.Target.Extension).command)
    }

    @Test fun slurredSingleWordsStillMatch() {
        // Speech recognition mangles short words far more than long ones.
        listOf("bak" to VoiceCommand.Back, "hme" to VoiceCommand.Home, "hom" to VoiceCommand.Home).forEach { (said, expected) ->
            val match = ActionAliases.match(said)
            assertNotNull("no fuzzy match for: $said", match)
            assertEquals(expected, (match!!.entry.action as ActionAliases.Target.Command).command)
        }
    }

    @Test fun unrelatedSentencesDoNotMatchAnything() {
        listOf(
            "book a cab to the airport tomorrow morning",
            "what is the weather in Meerut",
            "reply to mom saying I will call later",
            "set an alarm for six thirty",
        ).forEach { phrase ->
            assertNull("unexpected match for: $phrase", ActionAliases.match(phrase))
        }
    }

    @Test fun compoundPhrasesAreFlaggedForThePlanner() {
        assertTrue(ActionAliases.isComplex("open WhatsApp and then send a message to mom"))
        assertTrue(ActionAliases.isComplex("turn on the torch after that open the camera"))
        assertTrue(ActionAliases.isComplex("open the settings and enable developer options and then go back"))
        assertTrue(!ActionAliases.isComplex("go back"))
    }

    @Test fun similarityIsSymmetricAndBounded() {
        assertEquals(ActionAliases.similarity("go back", "back"), ActionAliases.similarity("back", "go back"), 0.0001)
        listOf("go back" to "back", "scroll down" to "scroll up", "home" to "recents").forEach { (a, b) ->
            val score = ActionAliases.similarity(a, b)
            assertTrue("score out of range for $a/$b: $score", score in 0.0..1.0)
        }
        assertEquals(1.0, ActionAliases.similarity("Go Back!", "go back"), 0.0001)
    }

    @Test fun editDistanceHandlesCommonTypos() {
        assertEquals(1, ActionAliases.editDistance("back", "bak"))
        assertEquals(0, ActionAliases.editDistance("home", "home"))
        assertEquals(6, ActionAliases.editDistance("home", "recents"))
    }
}
