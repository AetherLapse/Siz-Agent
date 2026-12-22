package com.seekit.siz

import org.junit.Assert.*
import org.junit.Test

class MemoryVoiceInstallPendingTest {

    @Test fun ocrMishearingsRouteLocally() {
        listOf("rakt text from this image", "extract text from this image", "copy text from this screen",
            "what does this say", "read this", "text from this image", "scan this photo").forEach {
            assertTrue(it, VoiceRequests.readScreen(it))
        }
        assertFalse(VoiceRequests.readScreen("read notifications"))
        val block = CapabilityCatalog.block().lowercase()
        assertTrue(block.contains("on-device ocr"))
        assertTrue(block.contains("never claim ocr unavailable"))
        assertTrue(block.length <= CapabilityCatalog.MAX_CHARS)
    }

    @Test fun persistentMemoryParseAddRemoveEncode() {
        assertEquals(PersistentMemoryLogic.Command.Remember("my gym is at 6am"),
            PersistentMemoryLogic.parse("remember that my gym is at 6am"))
        assertNull(PersistentMemoryLogic.parse("remember to send the file"))
        assertEquals(PersistentMemoryLogic.Command.List, PersistentMemoryLogic.parse("what do you remember"))
        assertEquals(PersistentMemoryLogic.Command.ForgetAll, PersistentMemoryLogic.parse("forget everything"))
        var facts = PersistentMemoryLogic.add(emptyList(), "gym at 6am")
        facts = PersistentMemoryLogic.add(facts, "Gym at 6am")
        assertEquals(1, facts.size)
        facts = PersistentMemoryLogic.add(facts, "dog is Bruno")
        val (kept, removed) = PersistentMemoryLogic.remove(facts, "gym")
        assertEquals(1, removed); assertEquals(listOf("dog is Bruno"), kept)
        assertEquals(facts, PersistentMemoryLogic.decode(PersistentMemoryLogic.encode(facts)))
        assertTrue(PersistentMemoryLogic.promptBlock(facts).contains("Bruno"))
    }

    @Test fun sessionMemoryKeepsCommandsAndOutcomes() {
        val memory = SessionMemory()
        memory.record("User", "translate this page", 1_000)
        memory.record("Action outcome", "Opened Google Slides", 2_000)
        val context = memory.context(3_000)
        assertTrue(context.contains("translate this page"))
        assertTrue(context.contains("Opened Google Slides"))
        assertEquals("translate this page", memory.lastCommand(3_000))
        assertTrue(memory.context(1_000 + 61 * 60_000L).isEmpty())
    }

    @Test fun pendingQuestionResumesOriginalTask() {
        val pending = PendingQuestion()
        val (question, template) = PendingQuestion.missingSlot("translate this page")!!
        assertTrue(question.contains("language"))
        pending.ask("translate this page", question, template, now = 1_000)
        assertEquals("translate this page into Hindi", pending.consume("Hindi", 2_000))
        // A fresh command is never swallowed as an answer.
        pending.ask("translate this page", question, template, now = 1_000)
        assertNull(pending.consume("open WhatsApp", 2_000))
        // Generic planner ask_user folds the answer into the goal.
        pending.ask("send the file", "To whom?", now = 1_000)
        assertTrue(pending.consume("Krishna", 2_000)!!.contains("Krishna"))
        // Expired pending does not resume.
        pending.ask("translate this page", question, template, now = 1_000)
        assertNull(pending.consume("Hindi", 1_000 + 6 * 60_000L))
    }

    @Test fun installCatalogExactSlidesNotSponsoredSearch() {
        val slides = InstallCatalog.find("slides")!!
        assertEquals("com.google.android.apps.docs.editors.slides", slides.packageName)
        assertEquals("Google LLC", slides.publisher)
        assertEquals(slides, InstallCatalog.find("Google Slides app"))
        assertEquals("org.telegram.messenger", InstallCatalog.find("telegram")!!.packageName)
        assertNull(InstallCatalog.find("some unknown app xyz"))
        assertTrue(InstallCatalog.detail(slides).contains("Google LLC"))
        assertTrue(InstallCatalog.SEARCH_DETAIL.contains("sponsored"))
    }

    @Test fun voiceChoicesAreBounded() {
        assertEquals(1.0f, SizSettings.ttsRate(1))
        assertTrue(SizSettings.ttsRate(99) > 1.0f)
        assertTrue(SizSettings.ttsPitch(-5) < 1.0f)
        assertEquals(SizSettings.ttsRateLabels.size - 1, SizSettings.ttsRateIndex(99))
    }
}
