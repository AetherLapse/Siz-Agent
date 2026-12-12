package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaProviderPickerTest {

    @Test fun prefersYouTubeMusicThenSpotify() {
        assertEquals("youtube music", MediaProviderPicker.pick(listOf("spotify", "youtube music")))
        assertEquals("spotify", MediaProviderPicker.pick(listOf("youtube", "spotify")))
    }

    @Test fun fallsBackToWhicheverIsInstalled() {
        assertEquals("youtube", MediaProviderPicker.pick(listOf("youtube")))
    }

    @Test fun nothingInstalledMeansNoTarget() {
        assertNull(MediaProviderPicker.pick(emptyList()))
    }

    @Test fun unknownPlayerStillGetsPickedInsteadOfAChooser() {
        assertEquals("bitchord", MediaProviderPicker.pick(listOf("bitchord")))
    }
}
