package com.seekit.siz

import com.seekit.siz.ChatThreads.Message
import com.seekit.siz.ChatThreads.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatThreadsTest {
    @Test
    fun titlesComeFromTheFirstUserMessage() {
        val empty = ChatThreads.create(1)
        val withError = ChatThreads.append(empty, Message(Role.ERROR, "No speech detected", 2))
        val titled = ChatThreads.append(withError, Message(Role.USER, "   Open\n  WhatsApp  ", 3))
        val followedUp = ChatThreads.append(titled, Message(Role.USER, "Open Settings", 4))

        assertEquals("New chat", withError.title)
        assertEquals("Open WhatsApp", followedUp.title)
        assertEquals("New chat", ChatThreads.append(empty, Message(Role.USER, " \n ", 2)).title)
        assertNotEquals(empty.id, ChatThreads.create(1).id)
    }

    @Test
    fun titleAndPreviewUseOneLineAndFitTheirLimits() {
        val message = "🌱".repeat(41)
        val titled = ChatThreads.append(ChatThreads.create(1), Message(Role.USER, message, 2))
        val thread = ChatThreads.append(titled, Message(Role.ANSWER, " Line one\nline two  " + "x".repeat(120), 3))

        assertEquals("🌱".repeat(39) + "…", thread.title)
        val preview = ChatThreads.preview(thread)
        assertTrue(preview.startsWith("Line one line two"))
        assertTrue(preview.endsWith("…"))
        assertEquals(100, preview.length)
        assertEquals("No messages yet", ChatThreads.preview(ChatThreads.create(0)))
    }

    @Test
    fun appendingMovesAThreadAheadOfOlderThreads() {
        val first = ChatThreads.create(1)
        val second = ChatThreads.create(2)
        val updated = ChatThreads.append(first, Message(Role.ACTION, "Opened Settings", 3))

        assertEquals(listOf(second, first), ChatThreads.newestFirst(listOf(first, second)))
        assertEquals(listOf(updated, second), ChatThreads.newestFirst(listOf(second, updated)))
    }

    @Test
    fun pruningKeepsOnlyTheFiftyNewestThreads() {
        val threads = (1L..55L).map(ChatThreads::create)
        val kept = ChatThreads.prune(threads.reversed())

        assertEquals((55L downTo 6L).toList(), kept.map { it.updatedAt })
    }

    @Test
    fun pruningMessagesKeepsTheMostRecentThreeHundredAndPreservesTheTitle() {
        val thread = (1..305).fold(ChatThreads.create(0)) { chat, step ->
            ChatThreads.append(chat, Message(Role.USER, "Question $step", step.toLong()))
        }

        assertEquals("Question 1", thread.title)
        assertEquals(300, thread.messages.size)
        assertEquals("Question 6", thread.messages.first().text)
        assertEquals("Question 305", thread.messages.last().text)
    }

    @Test
    fun contextKeepsAllOutcomesFromTheRequestedExchangesAndStaysInItsThread() {
        val first = ChatThreads.create(1).copy(messages = listOf(
            Message(Role.USER, "Open Settings", 1),
            Message(Role.ACTION, "Opened Settings", 2),
            Message(Role.USER, "Play music", 3),
            Message(Role.ACTION, "Opened Spotify", 4),
            Message(Role.ERROR, "Playback timed out", 5),
            Message(Role.ANSWER, "Try again", 6),
        ))
        val second = ChatThreads.append(ChatThreads.create(1), Message(Role.USER, "Navigate home", 2))

        assertEquals(
            "User: Play music\nAction outcome: Opened Spotify\nError: Playback timed out\nSiz: Try again",
            ChatThreads.context(first, exchanges = 1),
        )
        assertEquals("User: Navigate home", ChatThreads.context(second))
        assertFalse(ChatThreads.context(first).contains("Navigate home"))
        assertEquals("", ChatThreads.context(first, exchanges = 0))
    }

    @Test
    fun aFollowUpSearchUsesOnlyTheSelectedThreadsSubject() {
        val first = ChatThreads.append(
            ChatThreads.create(1), Message(Role.USER, "What's the price of Realme P4 Power?", 2)
        )
        val second = ChatThreads.append(
            ChatThreads.create(1), Message(Role.USER, "What's the price of Pixel 9?", 2)
        )
        val followUp = "and the 256GB variant?"

        assertEquals("Realme P4 Power 256GB variant", ChatThreads.searchQuery(first, followUp, 3))
        assertEquals("Pixel 9 256GB variant", ChatThreads.searchQuery(second, followUp, 3))
        assertNull(ChatThreads.searchQuery(ChatThreads.create(3), followUp, 4))
    }

    @Test
    fun aSavedChatCanResolveAChainOfFollowUpsDaysLater() {
        val first = ChatThreads.append(
            ChatThreads.create(1), Message(Role.USER, "What's the price of Pixel 9?", 2)
        )
        val thread = ChatThreads.append(first, Message(Role.USER, "and the 256GB variant?", 3))
        val daysLater = 7 * 24 * 60 * 60_000L

        assertEquals("what's Pixel 9's battery capacity?", ChatThreads.searchQuery(thread, "what's its battery capacity?", daysLater))
    }

    @Test
    fun exportFormatsThreadsWithRolesAndSeparators() {
        val first = ChatThreads.create(1).copy(firstUserTitle = "First", messages = listOf(
            Message(Role.USER, "hello", 10),
            Message(Role.ANSWER, "hi there", 20),
            Message(Role.ACTION, "Opened Settings", 30),
        ))
        val second = ChatThreads.create(2).copy(messages = listOf(
            Message(Role.ERROR, "No speech detected", 40),
        ))
        assertEquals(
            "First\n[t10] You: hello\n[t20] Siz: hi there\n[t30] Action: Opened Settings" +
                "\n\n---\n\nNew chat\n[t40] Error: No speech detected",
            ChatThreads.export(listOf(first, second)) { "t$it" },
        )
        assertEquals("", ChatThreads.export(emptyList()) { "t$it" })
    }
}
