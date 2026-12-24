package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SizThemeTest {
    @Test fun themeResolution() {
        assertTrue(SizTheme.resolveDark(0, systemNight = true))
        assertFalse(SizTheme.resolveDark(0, systemNight = false))
        assertFalse(SizTheme.resolveDark(1, systemNight = true))
        assertTrue(SizTheme.resolveDark(2, systemNight = false))
        assertEquals(0, SizTheme.modeIndex(-3))
        assertEquals(2, SizTheme.modeIndex(99))
        assertEquals(listOf("System", "Light", "Dark"), SizTheme.labels)
    }

    @Test fun palettesAreRedBlackWhiteAndReadable() {
        // Accent is red-dominant in both variants.
        for (palette in listOf(SizTheme.DARK, SizTheme.LIGHT)) {
            val r = (palette.accent shr 16) and 0xFF
            val g = (palette.accent shr 8) and 0xFF
            val b = palette.accent and 0xFF
            assertTrue(r > g + 60 && r > b + 60)
        }
        // Primary text contrasts with panel: dark theme light text, light theme dark text.
        assertTrue(((SizTheme.DARK.textPrimary shr 16) and 0xFF) > 200)
        assertTrue(((SizTheme.LIGHT.textPrimary shr 16) and 0xFF) < 60)
        assertTrue(((SizTheme.LIGHT.panel shr 16) and 0xFF) > 200)
    }

    @Test fun springOvershootsAndSettles() {
        assertEquals(0f, SizTheme.springFraction(0f), 0.001f)
        assertEquals(1f, SizTheme.springFraction(1f), 0.001f)
        val samples = (0..20).map { SizTheme.springFraction(it / 20f) }
        assertTrue("spring should overshoot past 1", samples.max() > 1.01f)
        assertTrue("spring should rise quickly", SizTheme.springFraction(0.35f) > 0.8f)
    }

    @Test fun designTokensFollowMobileRules() {
        assertEquals(48, SizTheme.MIN_TOUCH_TARGET_DP)
        assertTrue(SizTheme.MIN_BODY_TEXT_SP >= 14f)
        assertTrue(SizTheme.MIN_CAPTION_TEXT_SP >= 12f)
        for (space in listOf(SizTheme.SPACE_S_DP, SizTheme.SPACE_M_DP, SizTheme.SPACE_L_DP, SizTheme.SPACE_XL_DP)) {
            assertEquals(0, space % 8)
        }
    }
}
