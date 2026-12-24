package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerIntentTest {

    @Test fun priceQuestionsAreFactual() {
        assertTrue(AnswerIntent.looksFactual("what's the price of Realme P4 power"))
        assertTrue(AnswerIntent.looksFactual("how much does the Realme P4 Power cost"))
        assertTrue(AnswerIntent.looksFactual("what is the weather in Meerut today"))
    }

    @Test fun phoneActionsAreNotFactual() {
        assertFalse(AnswerIntent.looksFactual("play Enchanted in YouTube"))
        assertFalse(AnswerIntent.looksFactual("open WhatsApp and message the first chat"))
        assertFalse(AnswerIntent.looksFactual("go back"))
        assertFalse(AnswerIntent.looksFactual("set an alarm for seven"))
    }

    @Test fun deviceWordsBeatFactWords() {
        // "open chrome and search the price" is an action even though it mentions a price.
        assertFalse(AnswerIntent.looksFactual("open chrome and search the price of Realme P4 power"))
    }

    @Test fun shortBlurbsAreIgnored() {
        assertFalse(AnswerIntent.looksFactual("hi"))
        assertFalse(AnswerIntent.looksFactual(""))
    }

    @Test fun smallTalkIsConversationalNeverFactual() {
        for (phrase in listOf(
            "how are you?", "how are you", "what's up", "hi", "hello Siz", "good morning",
            "who are you", "what can you do", "can you check my calendar", "tell me a joke",
            "what do you think about Android", "thank you", "how old are you",
        )) {
            assertTrue(phrase, AnswerIntent.isConversational(phrase))
            assertFalse(phrase, AnswerIntent.looksFactual(phrase))
            assertEquals(phrase, AnswerIntent.Route.CONVERSATIONAL, AnswerIntent.route(phrase))
        }
    }

    @Test fun factualAndActionRoutingUnchanged() {
        assertEquals(AnswerIntent.Route.FACTUAL, AnswerIntent.route("bitcoin price today"))
        assertEquals(AnswerIntent.Route.FACTUAL, AnswerIntent.route("what is the weather in Meerut"))
        // Greeting wrapped around an action is still an action.
        assertEquals(AnswerIntent.Route.OTHER, AnswerIntent.route("hey, open Chrome"))
        assertEquals(AnswerIntent.Route.OTHER, AnswerIntent.route("open chrome and search the price of bitcoin"))
        assertEquals(AnswerIntent.Route.OTHER, AnswerIntent.route("can you open Chrome"))
        assertFalse(AnswerIntent.isConversational("play Enchanted in YouTube"))
    }
}
