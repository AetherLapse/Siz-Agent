package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaVerificationTest {

    @Test fun playingWinsRegardlessOfLaunchOrTimeout() {
        for (launched in listOf(false, true)) {
            for (timedOut in listOf(false, true)) {
                assertEquals(PlaybackOutcome.PLAYING, MediaVerification.decide(launched, true, timedOut))
            }
        }
    }

    @Test fun silentLaunchIsOpenedEvenAfterTimeout() {
        for (timedOut in listOf(false, true)) {
            assertEquals(PlaybackOutcome.OPENED, MediaVerification.decide(true, false, timedOut))
        }
    }

    @Test fun silenceWithoutALaunchIsFailed() {
        for (timedOut in listOf(false, true)) {
            assertEquals(PlaybackOutcome.FAILED, MediaVerification.decide(false, false, timedOut))
        }
    }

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

    @Test fun silentSearchLaunchTapsFirstResultOnce() {
        // YouTube search intent landed on results with no audio: tap a result.
        assertEquals(true, MediaVerification.shouldTapResult(
            playing = false, triedResultTap = false, mayShowResults = true))
        // Already tapped once: do not tap again, fall back to the opened card.
        assertEquals(false, MediaVerification.shouldTapResult(
            playing = false, triedResultTap = true, mayShowResults = true))
        // Exact-video / media-control launches must not tap a related item.
        assertEquals(false, MediaVerification.shouldTapResult(
            playing = false, triedResultTap = false, mayShowResults = false))
        // Audio already playing: nothing to tap.
        assertEquals(false, MediaVerification.shouldTapResult(
            playing = true, triedResultTap = false, mayShowResults = true))
    }
}
