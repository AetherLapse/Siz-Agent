package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionPolicyTest {
    @Test fun repeatedActionReplansBeforeStopping() {
        val guard = PlannerLoopGuard(allowedReplans = 2)
        val screen = "Package: com.google.android.youtube\nVisible labels:\n- Despacito"

        assertEquals(RepeatActionDecision.EXECUTE, guard.evaluate("play_media:despacito:youtube", screen))
        assertEquals(RepeatActionDecision.REPLAN, guard.evaluate("play_media:despacito:youtube", screen))
        assertEquals(RepeatActionDecision.REPLAN, guard.evaluate("play_media:despacito:youtube", screen))
        assertEquals(RepeatActionDecision.STOP, guard.evaluate("play_media:despacito:youtube", screen))
    }

    @Test fun screenChangeMakesTheActionEligibleAgain() {
        val guard = PlannerLoopGuard()
        val signature = "tap:despacito::"

        assertEquals(RepeatActionDecision.EXECUTE, guard.evaluate(signature, "Package: youtube\n- Results"))
        assertEquals(RepeatActionDecision.EXECUTE, guard.evaluate(signature, "Package: youtube\n- Video player"))
    }

    @Test fun screenFingerprintIgnoresLabelOrdering() {
        val first = "Package: app\n- Search\n- Result"
        val reordered = "- Result\nPackage: app\n- Search"
        assertEquals(PlannerLoopGuard.screenFingerprint(first), PlannerLoopGuard.screenFingerprint(reordered))
    }

    @Test fun recognisesPlaybackEvidenceWithoutTreatingPlayAsProof() {
        assertTrue(MediaUiHeuristics.hasPlaybackEvidence("Package: youtube\n- Pause video"))
        assertFalse(MediaUiHeuristics.hasPlaybackEvidence("Package: youtube\n- Video player"))
        assertFalse(MediaUiHeuristics.hasPlaybackEvidence("Package: youtube\n- Now playing"))
        assertTrue(MediaUiHeuristics.hasPlaybackEvidence("Package: spotify\n- [tap] Pause"))
        assertFalse(MediaUiHeuristics.hasPlaybackEvidence("Package: youtube\n- Play Despacito"))
        val youtube = AppIntentRegistry.find("youtube")
        assertTrue(MediaUiHeuristics.hasProviderPlaybackEvidence("Package: com.google.android.youtube\n- [tap] Pause", youtube))
        assertFalse(MediaUiHeuristics.hasProviderPlaybackEvidence("Package: com.spotify.music\n- [tap] Pause", youtube))
    }

    @Test fun recognisesPlannerInternalLoopRefusal() {
        assertTrue(MediaUiHeuristics.isInternalLoopRefusal("I can't do the same action twice"))
        assertTrue(MediaUiHeuristics.isInternalLoopRefusal("I can’t do the same action twice"))
        assertFalse(MediaUiHeuristics.isInternalLoopRefusal("Please choose one of the two videos"))
    }
}
