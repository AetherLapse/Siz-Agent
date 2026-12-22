package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Test

class SizSettingsTest {
    @Test fun plannerTurnsSnapToOfferedChoices() {
        assertEquals(10, SizSettings.plannerTurns(10))
        assertEquals(20, SizSettings.plannerTurns(20))
        assertEquals(30, SizSettings.plannerTurns(30))
        assertEquals(10, SizSettings.plannerTurns(1))
        assertEquals(20, SizSettings.plannerTurns(17))
        assertEquals(30, SizSettings.plannerTurns(99))
        assertEquals(1, SizSettings.plannerTurnsIndex(20))
    }

    @Test fun overlayPillWidthsKeepStandardAsPreviousSize() {
        assertEquals(286, SizSettings.overlayPillWidthDp(0))
        assertEquals(326, SizSettings.overlayPillWidthDp(1))
        assertEquals(366, SizSettings.overlayPillWidthDp(2))
        assertEquals(286, SizSettings.overlayPillWidthDp(-4))
        assertEquals(366, SizSettings.overlayPillWidthDp(9))
    }

    @Test fun glassStandardMatchesPreviousConstants() {
        assertEquals(.54f, SizSettings.glassAlpha(1, isDock = true), 0f)
        assertEquals(.68f, SizSettings.glassAlpha(1, isDock = false), 0f)
        assertEquals(5f, SizSettings.glassBlur(1, isDock = true), 0f)
        assertEquals(3f, SizSettings.glassBlur(1, isDock = false), 0f)
        assertEquals(0x16FFFFFF, SizSettings.glassTint(1, isDock = true))
        assertEquals(0x20FFFFFF, SizSettings.glassTint(1, isDock = false))
    }

    @Test fun glassIntensityIsMonotonicAndClamped() {
        assertEquals(0, SizSettings.glassIntensityIndex(-1))
        assertEquals(2, SizSettings.glassIntensityIndex(7))
        val alphas = (0..2).map { SizSettings.glassAlpha(it, isDock = false) }
        assertEquals(alphas.sorted(), alphas)
        val blurs = (0..2).map { SizSettings.glassBlur(it, isDock = false) }
        assertEquals(blurs.sorted(), blurs)
    }
}
