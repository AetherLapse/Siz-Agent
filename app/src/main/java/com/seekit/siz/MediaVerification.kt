package com.seekit.siz

internal enum class PlaybackOutcome { PLAYING, OPENED, FAILED }

/**
 * Decides whether playback actually started.
 *
 * Siz used to judge this from the provider's UI alone, so a player whose layout it did not recognise — or any
 * third-party app — ended with "couldn't complete" while the song was already playing. Audio output is the ground
 * truth: if the device is emitting music, the command worked, whatever the screen looks like.
 *
 * The policy below is independent of Android services.
 */
object MediaVerification {

    /** The deadline ends polling. The launch and playback evidence decide the result. */
    @Suppress("UNUSED_PARAMETER")
    internal fun decide(launched: Boolean, playing: Boolean, timedOut: Boolean): PlaybackOutcome = when {
        playing -> PlaybackOutcome.PLAYING
        launched -> PlaybackOutcome.OPENED
        else -> PlaybackOutcome.FAILED
    }

    enum class Verdict { PLAYING, NOT_PLAYING }

    /**
     * @param uiEvidence the provider's own UI shows playback (progress bar, pause button, ...)
     * @param audioActive the device reports an active music stream
     */
    fun verdict(uiEvidence: Boolean, audioActive: Boolean): Verdict =
        if (uiEvidence || audioActive) Verdict.PLAYING else Verdict.NOT_PLAYING

    /**
     * Whether a silent launch should tap the first safe result and re-poll.
     * Only for search/results hand-offs ([mayShowResults]), never for exact
     * video or media-control launches, and only once per command.
     */
    fun shouldTapResult(playing: Boolean, triedResultTap: Boolean, mayShowResults: Boolean): Boolean =
        !playing && !triedResultTap && mayShowResults

    /** How long to listen for audio before giving up on a play command. */
    const val AUDIO_GRACE_MS = 2_500L
    const val AUDIO_POLL_MS = 250L
}
