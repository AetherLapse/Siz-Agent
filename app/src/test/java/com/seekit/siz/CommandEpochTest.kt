package com.seekit.siz

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandEpochTest {
    @Test fun staleNetworkResultCannotResumeCancelledOrNewCommand() {
        val epoch = CommandEpoch()
        val first = epoch.advance()
        assertTrue(epoch.accepts(first))
        epoch.advance() // pause or command completion
        assertFalse(epoch.accepts(first))
        val replacement = epoch.advance()
        assertTrue(epoch.accepts(replacement))
        assertFalse(epoch.accepts(first))
    }
}
