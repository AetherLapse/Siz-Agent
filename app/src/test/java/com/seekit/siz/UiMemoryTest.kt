package com.seekit.siz

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiMemoryTest {

    @After fun cleanUp() = UiMemory.clear()

    @Test fun rememberedPointComesBack() {
        UiMemory.remember("com.whatsapp", "search", 120, 340, 1_000L)
        val entry = UiMemory.recall("com.whatsapp", "search", 1_500L)
        assertNotNull(entry)
        assertEquals(120, entry!!.point.x)
        assertEquals(340, entry.point.y)
    }

    @Test fun staleEntriesExpire() {
        UiMemory.remember("com.whatsapp", "search", 10, 20, 1_000L)
        assertNull(UiMemory.recall("com.whatsapp", "search", 1_000L + UiMemory.DEFAULT_TTL_MS + 1))
    }

    @Test fun entryFromAnotherAppIsNeverUsed() {
        UiMemory.remember("com.whatsapp", "search", 10, 20, 1_000L)
        assertNull(UiMemory.recall("com.instagram.android", "search", 1_100L))
    }

    @Test fun queryNormalisationIgnoredCaseAndPunctuation() {
        UiMemory.remember("com.whatsapp", "Search!", 5, 6, 1_000L)
        assertNotNull(UiMemory.recall("com.whatsapp", "search", 1_100L))
    }

    @Test fun forgettingRemovesTheEntry() {
        UiMemory.remember("com.whatsapp", "search", 5, 6, 1_000L)
        UiMemory.forget("com.whatsapp", "search")
        assertNull(UiMemory.recall("com.whatsapp", "search", 1_100L))
    }

    @Test fun switchingAppsDropsEverythingElse() {
        UiMemory.remember("com.whatsapp", "search", 5, 6, 1_000L)
        UiMemory.remember("com.instagram.android", "like", 7, 8, 1_000L)
        UiMemory.forgetAllExcept("com.instagram.android")
        assertNull(UiMemory.recall("com.whatsapp", "search", 1_100L))
        assertNotNull(UiMemory.recall("com.instagram.android", "like", 1_100L))
    }

    @Test fun capacityIsBounded() {
        repeat(200) { index -> UiMemory.remember("com.example", "label$index", index, index, 1_000L + index) }
        assertTrue("capacity grew unbounded: ${UiMemory.size()}", UiMemory.size() <= 64)
    }

    @Test fun blankQueriesAreIgnored() {
        UiMemory.remember("com.whatsapp", "   ", 1, 2, 1_000L)
        assertEquals(0, UiMemory.size())
    }
}
