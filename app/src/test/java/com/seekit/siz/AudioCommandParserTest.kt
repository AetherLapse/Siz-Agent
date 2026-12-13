package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioCommandParserTest {

    @Test fun absolutePercent() {
        assertEquals(AudioCommand.SetPercent(10), AudioCommandParser.parse("set volume to 10%"))
        assertEquals(AudioCommand.SetPercent(35), AudioCommandParser.parse("volume 35"))
        assertEquals(AudioCommand.SetPercent(100), AudioCommandParser.parse("turn the media volume to 100 percent"))
    }

    @Test fun relativeSteps() {
        assertEquals(AudioCommand.StepPercent(50), AudioCommandParser.parse("raise volume by 50%"))
        assertEquals(AudioCommand.StepPercent(-20), AudioCommandParser.parse("lower the volume by 20 percent"))
        assertEquals(AudioCommand.StepPercent(10), AudioCommandParser.parse("turn up volume by 10%"))
    }

    @Test fun muteAndUnmute() {
        assertEquals(AudioCommand.Mute(true), AudioCommandParser.parse("mute volume"))
        assertEquals(AudioCommand.Mute(true), AudioCommandParser.parse("mute"))
        assertEquals(AudioCommand.Mute(false), AudioCommandParser.parse("unmute volume"))
    }

    @Test fun ringerModes() {
        assertEquals(AudioCommand.Ringer(AudioCommand.RingerMode.VIBRATE), AudioCommandParser.parse("set phone to vibrate"))
        assertEquals(AudioCommand.Ringer(AudioCommand.RingerMode.VIBRATE), AudioCommandParser.parse("vibrate mode"))
        assertEquals(AudioCommand.Ringer(AudioCommand.RingerMode.SILENT), AudioCommandParser.parse("put phone on silent"))
        assertEquals(AudioCommand.Ringer(AudioCommand.RingerMode.NORMAL), AudioCommandParser.parse("ring mode"))
    }

    @Test fun ordinaryPhrasesAreNotAudioCommands() {
        assertNull(AudioCommandParser.parse("call mom"))
        assertNull(AudioCommandParser.parse("play guzarish"))
        assertNull(AudioCommandParser.parse("volume up"))
        assertNull(AudioCommandParser.parse("set volume to 150%"))
    }
}
