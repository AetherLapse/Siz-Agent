package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SizPhraseParserTest {
    @Test fun continuousWakeCommandIsStripped() {
        assertEquals("open Google", SizPhraseParser.stripWakePhrase("Sis, open Google"))
    }

    @Test fun wakeOnlyReturnsEmptyCommand() {
        assertEquals("", SizPhraseParser.stripWakePhrase("Sis"))
    }

    @Test fun ordinarySessionCommandIsNotAWakePhrase() {
        assertNull(SizPhraseParser.stripWakePhrase("open Google"))
    }

    @Test fun sleepPhrasesAreRecognized() {
        assertTrue(SizPhraseParser.isSleepPhrase("stop"))
        assertTrue(SizPhraseParser.isSleepPhrase("Sis, stop"))
        assertTrue(SizPhraseParser.isSleepPhrase("stop listening"))
        assertTrue(SizPhraseParser.isSleepPhrase("Go to sleep!"))
    }
}
