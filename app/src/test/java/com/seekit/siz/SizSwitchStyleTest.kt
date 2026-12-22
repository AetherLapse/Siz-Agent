package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Test

class SizSwitchStyleTest {
    @Test fun endpointsAreGlassOffAndRedOn() {
        assertEquals(SizSwitchStyle.TRACK_OFF, SizSwitchStyle.trackColor(0f))
        assertEquals(SizSwitchStyle.TRACK_ON, SizSwitchStyle.trackColor(1f))
        assertEquals(SizSwitchStyle.TRACK_STROKE_OFF, SizSwitchStyle.trackStrokeColor(0f))
        assertEquals(SizSwitchStyle.TRACK_STROKE_ON, SizSwitchStyle.trackStrokeColor(1f))
        assertEquals(SizSwitchStyle.THUMB_STROKE_OFF, SizSwitchStyle.thumbStrokeColor(0f))
        assertEquals(SizSwitchStyle.THUMB_STROKE_ON, SizSwitchStyle.thumbStrokeColor(1f))
    }

    @Test fun fractionIsClamped() {
        assertEquals(SizSwitchStyle.trackColor(0f), SizSwitchStyle.trackColor(-2f))
        assertEquals(SizSwitchStyle.trackColor(1f), SizSwitchStyle.trackColor(3f))
    }

    @Test fun blendInterpolatesEveryChannel() {
        assertEquals(0x80808080.toInt(), SizSwitchStyle.blend(0x00000000, 0xFFFFFFFF.toInt(), .5f))
        assertEquals(0xFF000000.toInt(), SizSwitchStyle.blend(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0f))
    }

    @Test fun thumbStaysWhite() {
        assertEquals(0xFFFFFFFF.toInt(), SizSwitchStyle.THUMB)
    }
}
