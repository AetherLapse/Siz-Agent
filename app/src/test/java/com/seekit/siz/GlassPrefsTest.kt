package com.seekit.siz

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassPrefsTest {
    @Test fun `blur is disabled when the preference is off`() {
        assertFalse(GlassPrefs.shouldApplyLiveBlur(false, 31, true))
    }

    @Test fun `blur is disabled on Android API 30`() {
        assertFalse(GlassPrefs.shouldApplyLiveBlur(true, 30, true))
    }

    @Test fun `blur is disabled when the device disables cross-window blur`() {
        assertFalse(GlassPrefs.shouldApplyLiveBlur(true, 31, false))
    }

    @Test fun `blur is enabled on Android API 31 with the preference and cross-window blur on`() {
        assertTrue(GlassPrefs.shouldApplyLiveBlur(true, 31, true))
    }
}
