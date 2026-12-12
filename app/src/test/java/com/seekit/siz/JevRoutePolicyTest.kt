package com.seekit.siz

import org.junit.Assert.*
import org.junit.Test

class JevRoutePolicyTest {
    @Test fun mislabeledQuickSettingsCannotOverrideTheUsersGoal() {
        assertFalse(JevRoutePolicy.allows(JevRoute(JevIntent.QUICK_SETTINGS, .99), "turn up volume"))
        assertFalse(JevRoutePolicy.allows(JevRoute(JevIntent.QUICK_SETTINGS, .99), "turn on WiFi"))
        assertTrue(JevRoutePolicy.allows(JevRoute(JevIntent.QUICK_SETTINGS, .91), "show quick settings"))
    }

    @Test fun vagueLowConfidenceAndCompoundRoutesRequirePlanning() {
        assertFalse(JevRoutePolicy.allows(JevRoute(JevIntent.OPEN_APP, .3), "open Spotify"))
        assertFalse(JevRoutePolicy.allows(JevRoute(JevIntent.OPEN_APP, .9), "open Spotify and then play Raabta"))
        assertTrue(JevRoutePolicy.allows(JevRoute(JevIntent.OPEN_APP, .9), "open Spotify"))
        assertFalse(JevRoutePolicy.allows(JevRoute(JevIntent.TAP, .9), "play a video on YouTube"))
    }
}
