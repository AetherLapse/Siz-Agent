package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SimSelectorTest {

    @Test fun stripsPrependedSimClause() {
        assertEquals("mom" to 0, SimSelector.split("mom via sim 1"))
        assertEquals("mom" to 1, SimSelector.split("mom on sim 2"))
        assertEquals("Mom" to 1, SimSelector.split("Mom using the second sim"))
    }

    @Test fun stripsBareSimSuffix() {
        assertEquals("dad" to 0, SimSelector.split("dad sim 1"))
        assertEquals("dad" to 1, SimSelector.split("dad SIM2"))
    }

    @Test fun leavesOrdinaryNamesAlone() {
        assertEquals("mom" to null, SimSelector.split("mom"))
        assertEquals("sim card shop" to null, SimSelector.split("sim card shop"))
        assertEquals("Mom Simpson" to null, SimSelector.split("Mom Simpson"))
    }

    @Test fun ignoresOutOfRangeSlots() {
        assertEquals("mom" to null, SimSelector.split("mom via sim 9"))
    }
}
