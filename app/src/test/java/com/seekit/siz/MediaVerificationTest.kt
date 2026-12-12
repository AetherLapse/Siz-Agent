package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaVerificationTest {

    @Test fun audioAloneProvesPlayback() {
        // The reported bug: the song plays but the provider's UI is unrecognised.
        assertEquals(MediaVerification.Verdict.PLAYING,
            MediaVerification.verdict(uiEvidence = false, audioActive = true))
    }

    @Test fun uiEvidenceAloneIsEnough() {
        assertEquals(MediaVerification.Verdict.PLAYING,
            MediaVerification.verdict(uiEvidence = true, audioActive = false))
    }

    @Test fun neitherMeansSilence() {
        assertEquals(MediaVerification.Verdict.NOT_PLAYING,
            MediaVerification.verdict(uiEvidence = false, audioActive = false))
    }

    @Test fun graceWindowIsShortEnoughToFeelInstant() {
        assertEquals(true, MediaVerification.AUDIO_GRACE_MS in 1_000L..4_000L)
        assertEquals(true, MediaVerification.AUDIO_POLL_MS < MediaVerification.AUDIO_GRACE_MS)
    }
}
