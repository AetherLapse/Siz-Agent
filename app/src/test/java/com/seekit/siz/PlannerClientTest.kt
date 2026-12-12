package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Test

class PlannerClientTest {
    @Test fun parsesJsonDecision() {
        val decision = PlannerClient.parseDecision("""{"action":"tap","target":"Ask Google","status":"Opening search","reason":"Open search"}""")
        assertEquals(VoiceCommand.Tap("Ask Google"), decision.toCommand())
        assertEquals("Opening search", decision.status)
    }

    @Test fun parsesFencedJsonDecision() {
        val decision = PlannerClient.parseDecision("""```json
            {"action":"open_app","target":"YouTube"}
            ```""".trimIndent())
        assertEquals(VoiceCommand.OpenApp("YouTube"), decision.toCommand())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownActions() {
        PlannerClient.parseDecision("""{"action":"run_shell","target":"anything"}""")
    }

    @Test fun parsesDirectMediaTool() {
        val decision = PlannerClient.parseDecision(
            """{"action":"play_media","target":"Raabta","app":"spotify","status":"Playing Raabta"}"""
        )
        assertEquals(DirectAction.PlayMedia("Raabta", "spotify"), decision.toDirectAction())
    }

    @Test fun acceptsPlannerOpenAppNameInAppField() {
        val decision = PlannerClient.parseDecision(
            """{"action":"open_app","target":"","app":"Spotify","status":"Opening Spotify"}"""
        )
        assertEquals(VoiceCommand.OpenApp("Spotify"), decision.toCommand())
    }

    @Test fun parsesDeviceAndMediaTools() {
        assertEquals(
            DirectAction.ControlMedia(MediaControl.NEXT),
            PlannerClient.parseDecision("""{"action":"media_control","target":"next"}""").toDirectAction(),
        )
        assertEquals(
            DirectAction.AdjustVolume(VolumeControl.MUTE),
            PlannerClient.parseDecision("""{"action":"volume","target":"mute"}""").toDirectAction(),
        )
        assertEquals(
            VoiceCommand.Screenshot,
            PlannerClient.parseDecision("""{"action":"screenshot"}""").toCommand(),
        )
    }

    @Test fun parsesConfirmationAndDiscoveryTools() {
        assertEquals(
            DirectAction.CalendarEvent("dentist appointment"),
            PlannerClient.parseDecision("""{"action":"calendar_event","target":"dentist appointment"}""").toDirectAction(),
        )
        assertEquals(
            DirectAction.PlayStoreSearch("Notion"),
            PlannerClient.parseDecision("""{"action":"play_store_search","target":"Notion"}""").toDirectAction(),
        )
        assertEquals(
            DirectAction.ShareText("hello"),
            PlannerClient.parseDecision("""{"action":"share_text","message":"hello"}""").toDirectAction(),
        )
    }
}
