package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationMemoryTest {

    private val now = 1_000_000L

    @Test fun followUpEllipsisInheritsSubject() {
        val memory = ConversationMemory()
        memory.record("what's the price of Realme P4 Power", "Realme P4 Power", "answered from search", now)
        assertEquals("Realme P4 Power 256GB variant", memory.expand("and the 256GB variant?", now + 1_000))
    }

    @Test fun pronounIsReplacedWithSubject() {
        val memory = ConversationMemory()
        memory.record("what's the price of Realme P4 Power", "Realme P4 Power", "answered", now)
        assertEquals("what's Realme P4 Power's price?", memory.expand("what's its price?", now + 500))
    }

    @Test fun unrelatedQuestionIsUntouched() {
        val memory = ConversationMemory()
        memory.record("what's the price of Realme P4 Power", "Realme P4 Power", "answered", now)
        assertEquals("weather in Meerut", memory.expand("weather in Meerut", now + 500))
    }

    @Test fun nothingRecentMeansNoExpansion() {
        val memory = ConversationMemory(windowMs = 1_000L)
        memory.record("price of Realme P4 Power", "Realme P4 Power", "answered", now)
        assertEquals("and the variant?", memory.expand("and the variant?", now + 5_000))
        assertNull(memory.lastSubject(now + 5_000))
    }

    @Test fun memoryIsBounded() {
        val memory = ConversationMemory(maxTurns = 3)
        repeat(6) { i -> memory.record("phrase $i", "subject $i", "detail", now + i) }
        val line = memory.contextLine(now + 10)
        assertEquals(3, Regex("→").findAll(line).count()) // maxTurns = 3
    }

    @Test fun contextLineIsEmptyWhenFresh() {
        assertTrue(ConversationMemory().contextLine(now).isEmpty())
    }
}

class QuestionSubjectTest {

    @Test fun stripsPricePreamble() {
        assertEquals("Realme P4 Power", QuestionSubject.of("what's the price of Realme P4 Power?"))
        assertEquals("Realme P4 Power", QuestionSubject.of("how much does Realme P4 Power cost"))
    }

    @Test fun stripsFollowUpLead() {
        assertEquals("256GB variant", QuestionSubject.of("and the 256GB variant?"))
    }

    @Test fun rejectsNoise() {
        assertNull(QuestionSubject.of("?"))
        assertNull(QuestionSubject.of("hi there friend how are you doing today ok"))
    }
}

class ConversationPersistenceTest {

    private val now = 5_000_000L

    @Test fun snapshotRestoresTheThread() {
        val memory = ConversationMemory()
        memory.record("what's the price of Realme P4 Power", "Realme P4 Power", "answered", now)
        val saved = memory.snapshot()

        val revived = ConversationMemory()
        revived.restore(saved, now + 60_000)
        assertEquals("Realme P4 Power", revived.lastSubject(now + 60_000))
        assertEquals("Realme P4 Power 256GB variant", revived.expand("and the 256GB variant?", now + 60_000))
    }

    @Test fun staleTurnsAreDroppedOnRestore() {
        val memory = ConversationMemory()
        memory.record("old question", "Old Subject", "answered", now)
        val revived = ConversationMemory()
        revived.restore(memory.snapshot(), now + 7 * 60 * 60_000)
        assertNull(revived.lastSubject(now + 7 * 60 * 60_000))
    }

    @Test fun clearForgetsEverything() {
        val memory = ConversationMemory()
        memory.record("q", "Subject", "detail", now)
        memory.clear()
        assertTrue(memory.snapshot().isEmpty())
        assertNull(memory.lastSubject(now))
    }
}
