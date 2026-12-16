package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class DirectCommandParserTest {
    @Test fun whyNotMeIsAnUnnamedPlaybackRequest() {
        assertEquals(DirectAction.PlayMedia("why not me"), DirectCommandParser.parse("play why not me"))
    }

    @Test fun providerAndCourtesyVariantsKeepTheQuery() {
        listOf(
            "Play despacito on youtube for me",
            "please play despacito on YouTube please",
            "PLAY despacito ON YOUTUBE",
        ).forEach {
            assertEquals(DirectAction.PlayMedia("despacito", "youtube"), DirectCommandParser.parse(it)?.let { action ->
                (action as? DirectAction.PlayMedia)?.copy(app = action.app?.lowercase(), query = action.query.lowercase())
            })
        }
        assertEquals(DirectAction.PlayMedia("For Me", "Spotify"),
            DirectCommandParser.parse("play For Me on Spotify"))
    }

    @Test fun invalidTimeAndOverflowNeverSetAClockAction() {
        assertEquals(null, DirectCommandParser.parse("set alarm for 13 pm"))
        assertEquals(null, DirectCommandParser.parse("set timer for 999999999 hours"))
        assertEquals(null, DirectCommandParser.parse("set timer for 0 minutes"))
    }

    @Test fun parsesCompoundSpotifyPlayback() {
        assertEquals(
            DirectAction.PlayMedia("Raabta", "Spotify"),
            DirectCommandParser.parse("Open Spotify and play Raabta")
        )
    }

    @Test fun parsesProviderPlayback() {
        assertEquals(
            DirectAction.PlayMedia("Raabta", "spotify"),
            DirectCommandParser.parse("play Raabta on spotify")
        )
    }

    @Test fun parsesYouTubePlaybackForDirectResolution() {
        assertEquals(
            DirectAction.PlayMedia("despacito", "youtube"),
            DirectCommandParser.parse("Play despacito on youtube")
        )
    }

    @Test fun parsesNavigation() {
        assertEquals(DirectAction.Navigate("India Gate"), DirectCommandParser.parse("navigate to India Gate"))
    }

    @Test fun parsesTimer() {
        assertEquals(DirectAction.SetTimer(600), DirectCommandParser.parse("set a timer for 10 minutes"))
    }

    @Test fun parsesAlarm() {
        assertEquals(DirectAction.SetAlarm(19, 30), DirectCommandParser.parse("set alarm for 7:30 pm"))
    }

    @Test fun parsesWhatsAppNumberMessage() {
        assertEquals(
            DirectAction.WhatsApp("+919876543210", "I am coming"),
            DirectCommandParser.parse("WhatsApp +91 98765 43210 saying I am coming")
        )
    }

    @Test fun registryContainsPopularIndianApps() {
        assertNotNull(AppIntentRegistry.find("Spotify"))
        assertNotNull(AppIntentRegistry.find("Spotify app"))
        assertNotNull(AppIntentRegistry.find("Zomato"))
        assertNotNull(AppIntentRegistry.find("PhonePe"))
        assertEquals("youtube music", AppIntentRegistry.findMentioned("open YouTube Music please")?.id)
    }

    @Test fun parsesMediaAndVolumeControls() {
        assertEquals(DirectAction.ControlMedia(MediaControl.PAUSE), DirectCommandParser.parse("pause music"))
        assertEquals(DirectAction.ControlMedia(MediaControl.NEXT), DirectCommandParser.parse("next song"))
        assertEquals(DirectAction.AdjustVolume(VolumeControl.DOWN), DirectCommandParser.parse("volume down"))
        assertEquals(DirectAction.AdjustVolume(VolumeControl.UNMUTE), DirectCommandParser.parse("unmute"))
    }

    @Test fun naturalVolumeCommandsStayOnTheLocalAudioRoute() {
        listOf("turn up volume", "turn up the volume", "turn the volume up",
            "raise the volume", "increase the volume", "make it louder",
            "please turn up the volume please!").forEach { phrase ->
            assertEquals("$phrase should never open Quick Settings",
                DirectAction.AdjustVolume(VolumeControl.UP), DirectCommandParser.parse(phrase))
        }
        listOf("turn down volume", "turn down the volume", "turn the volume down",
            "lower the volume", "decrease the volume", "make it quieter").forEach { phrase ->
            assertEquals("$phrase should never open Quick Settings",
                DirectAction.AdjustVolume(VolumeControl.DOWN), DirectCommandParser.parse(phrase))
        }
        assertEquals(null, DirectCommandParser.parse("turn up brightness"))
        assertEquals(null, DirectCommandParser.parse("turn up alarm volume"))
    }

    @Test fun parsesSafeConfirmationActions() {
        assertEquals(
            DirectAction.CalendarEvent("dinner with Sam"),
            DirectCommandParser.parse("add dinner with Sam to my calendar"),
        )
        assertEquals(DirectAction.ShareText("hello from Siz"), DirectCommandParser.parse("share text hello from Siz"))
    }

    @Test fun parsesPlayStoreSearch() {
        assertEquals(
            DirectAction.PlayStoreSearch("Notion"),
            DirectCommandParser.parse("find Notion on Play Store"),
        )
    }

    @Test fun parsesWebAndProviderFirstSearch() {
        assertEquals(DirectAction.Search("Kotlin coroutines"), DirectCommandParser.parse("google Kotlin coroutines"))
        assertEquals(
            DirectAction.Search("wireless headphones", "Amazon"),
            DirectCommandParser.parse("search Amazon for wireless headphones"),
        )
    }

    @Test fun expandedRegistryUsesExplicitSearchTemplates() {
        assertNotNull(AppIntentRegistry.find("LinkedIn"))
        assertNotNull(AppIntentRegistry.find("Reddit")?.searchUriTemplate)
        assertNotNull(AppIntentRegistry.find("Google Play")?.searchUriTemplate)
        assertNotNull(AppIntentRegistry.find("Uber"))
    }
}
