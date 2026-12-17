package com.seekit.siz

import org.junit.Assert.*
import org.junit.Test

class DeviceResultTest {
    @Test fun shortResultsSurviveAnswerCleaning() {
        listOf("Battery 93% · charging", "Setting alarm for 07:00", "Starting the timer", "42", "Opening settings").forEach {
            assertEquals(it, AnswerSanitizer.usable(it))
        }
    }

    @Test fun batteryVariantsStayLocal() {
        listOf("Check the battery", "Check my battery.", "Check battery level", "Battery").forEach {
            assertEquals(ExtensionCommand.Battery, ExtensionCommandParser.parse(it))
        }
    }

    @Test fun batteryReportsActualState() {
        val result = DeviceResult.battery(93, true, false)
        assertEquals("93%", result.value)
        assertEquals(93, result.percent)
        assertEquals("Charging · Battery saver off", result.status)
        assertNull(DeviceResult.battery(-1, false, false).percent)
        assertEquals("Not charging · Battery saver on", DeviceResult.battery(15, false, true).status)
    }

    @Test fun spokenAlarmsShowCorrectTimeAndHandoff() {
        mapOf("7am" to "7:00 AM", "7:30 p.m." to "7:30 PM", "12 am" to "12:00 AM", "12 pm" to "12:00 PM").forEach { (input, time) ->
            val alarm = DirectCommandParser.parse("Set alarm for $input") as DirectAction.SetAlarm
            val card = DeviceResult.direct(alarm, "")
            assertEquals(time, card.value)
            assertEquals("Request sent to Clock", card.status)
        }
    }

    @Test fun timerRetainsLabelAndDuration() {
        val timer = DirectCommandParser.parse("Set a timer for 90 minutes called Laundry") as DirectAction.SetTimer
        val card = DeviceResult.direct(timer, "")
        assertEquals("1 hr 30 min", card.value)
        assertTrue(card.status.contains("Laundry"))
    }
}
