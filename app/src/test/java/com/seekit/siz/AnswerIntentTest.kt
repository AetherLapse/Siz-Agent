package com.seekit.siz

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
}
