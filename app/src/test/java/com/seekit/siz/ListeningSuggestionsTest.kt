package com.seekit.siz

import org.junit.Assert.*
import org.junit.Test

class ListeningSuggestionsTest {
    @Test fun speechAndLaterWakesInvalidateOldCallbacks() {
        val window = SuggestionWindow()
        val first = window.start()
        assertTrue(window.accepts(first))
        window.cancel()
        assertFalse(window.accepts(first))
        val next = window.start()
        assertFalse(window.accepts(first))
        assertTrue(window.accepts(next))
    }

    @Test fun alwaysHasThreeOrFourDistinctOptions() {
        for (hour in 0..23) for (battery in listOf(-1, 0, 20, 100)) {
            val result = ListeningSuggestions.choose(hour, false, "", battery, emptyList())
            assertTrue(result.size in 3..4)
            assertEquals(result.size, result.distinct().size)
        }
    }

    @Test fun lowBatteryAndPlayerOutrankGenericOptions() {
        val choices = ListeningSuggestions.choose(7, true, "com.google.android.youtube", 12, emptyList())
        assertEquals("Open battery saver", choices.first())
        assertTrue(choices.containsAll(listOf("Resume music", "Next song", "What's the weather today?")))
    }

    @Test fun weekdayAndWeekendAlarmsDiffer() {
        assertTrue("Set an alarm for 7 am" in ListeningSuggestions.choose(8, false, "", 80, emptyList()))
        assertTrue("Set an alarm for 8 am" in ListeningSuggestions.choose(8, true, "", 80, emptyList()))
    }

    @Test fun sameAppAndHourHabitWinsOverRecency() {
        val history = listOf("next song", "next song", "volume up").map {
            ListeningSuggestions.remember(it, 15, "player")!!
        }
        assertEquals("Next song", ListeningSuggestions.choose(15, false, "player", 99, history).first())
        assertEquals("Volume up", ListeningSuggestions.choose(15, false, "other", 99, history).first())
    }

    @Test fun neverSavesPersonalCommandContent() {
        assertNull(ListeningSuggestions.remember("Call Alex", 12, "contacts"))
        assertEquals("Resume music", ListeningSuggestions.remember("Play private playlist", 12, "")?.command)
    }

    @Test fun providerAndTitleAreKeptSeparate() {
        assertEquals(DirectAction.PlayMedia("Dancing in the Dark"), DirectCommandParser.parse("play Dancing in the Dark"))
        assertEquals(DirectAction.PlayMedia("Lean on Me", "Spotify"), DirectCommandParser.parse("play Lean on Me on Spotify."))
        assertEquals("com.music.bitchord", AppIntentRegistry.find("Bit Chord")?.packageNames?.first())
        assertEquals("youtube music", AppIntentRegistry.find("YT Music")?.id)
    }

    @Test fun playingQueriesStayDistinctFromSearch() {
        assertTrue(MediaDisplay.isQuery("What’s playing?"))
        assertTrue(MediaDisplay.isQuery("what is playing"))
        assertFalse(MediaDisplay.isQuery("play What's Playing"))
    }

    @Test fun clockTracksSpeedPauseAndEnd() {
        assertEquals("1:42", MediaDisplay.time(102000))
        assertEquals(12000L, MediaDisplay.elapsed(10000, 1000, 2000, 2f, true, 18000))
        assertEquals(10000L, MediaDisplay.elapsed(10000, 1000, 2000, 2f, false, 18000))
        assertEquals(18000L, MediaDisplay.elapsed(10000, 1000, 9000, 2f, true, 18000))
        assertEquals(0L, MediaDisplay.elapsed(10000, 1000, 9000, 2f, true, -1))
    }
}
