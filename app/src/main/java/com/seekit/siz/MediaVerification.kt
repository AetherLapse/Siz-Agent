package com.seekit.siz

/**
 * Decides whether playback actually started.
 *
 * Siz used to judge this from the provider's UI alone, so a player whose layout it did not recognise — or any
 * third-party app — ended with "couldn't complete" while the song was already playing. Audio output is the ground
 * truth: if the device is emitting music, the command worked, whatever the screen looks like.
 *
 * The policy below is pure so it is unit-tested; [MediaProbe] holds the Android side.
 */
object MediaVerification {

    enum class Verdict { PLAYING, NOT_PLAYING }

    /**
     * @param uiEvidence the provider's own UI shows playback (progress bar, pause button, ...)
     * @param audioActive the device reports an active music stream
     */
    fun verdict(uiEvidence: Boolean, audioActive: Boolean): Verdict =
        if (uiEvidence || audioActive) Verdict.PLAYING else Verdict.NOT_PLAYING

    /** How long to listen for audio before giving up on a play command. */
    const val AUDIO_GRACE_MS = 2_500L
    const val AUDIO_POLL_MS = 250L
}
