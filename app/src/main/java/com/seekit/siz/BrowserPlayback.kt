package com.seekit.siz

import android.content.ComponentName
import android.content.Context
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.media.MediaBrowserService

/**
 * Plays a song inside a music app without opening its UI.
 *
 * BitChord (com.music.bitchord) exposes a MediaBrowserService, so it can be driven through the standard media
 * session API: connect, take the session token, call `playFromSearch`. The app stays in the background and starts
 * the match itself — no search screen, no planner taps, no chooser.
 *
 * Everything here is best effort. If the app has no browser service, refuses the connection, or its session does
 * not accept `playFromSearch`, the caller falls back to the intent path.
 */
class BrowserPlayback(private val context: Context) {

    private val main = Handler(Looper.getMainLooper())

    /**
     * Attempts background playback. [preferredPackage] wins when the user named an app ("on Spotify");
     * otherwise the instant-play app (BitChord) goes first, then Spotify and YouTube Music.
     * [onResult] is always called exactly once, on the main thread.
     */
    fun play(
        query: String,
        preferredPackage: String?,
        requirePreferred: Boolean,
        onResult: (MediaController?) -> Unit,
    ) {
        val services = browserServices()
        val preferred = services.firstOrNull { it.packageName == preferredPackage }
        val component = if (requirePreferred) preferred else preferred
            ?: services.firstOrNull { MediaProviderPicker.isInstantPlay(it.packageName, appLabel(it.packageName)) }
            ?: services.firstOrNull { it.packageName in KNOWN_PROVIDERS }
        if (component == null) {
            onResult(null)
            return
        }

        var finished = false
        var browser: MediaBrowser? = null
        val done: (MediaController?) -> Unit = { controller ->
            if (!finished) {
                finished = true
                runCatching { browser?.disconnect() }
                onResult(controller)
            }
        }

        main.postDelayed({ done(null) }, TIMEOUT_MS)

        val client = MediaBrowser(
            context,
            component,
            object : MediaBrowser.ConnectionCallback() {
                override fun onConnected() {
                    val active = browser ?: return done(null)
                    // A token only exists once something is subscribed; the root id is the documented way in.
                    runCatching {
                        active.subscribe(
                            active.root,
                            object : MediaBrowser.SubscriptionCallback() {
                                override fun onChildrenLoaded(parentId: String, children: MutableList<MediaBrowser.MediaItem>) {
                                    if (finished) return
                                    val controller = runCatching { MediaController(context, active.sessionToken) }.getOrNull()
                                        ?: return done(null)
                                    runCatching {
                                        controller.transportControls.playFromSearch(query, null)
                                    }.onFailure { return done(null) }
                                    done(controller)
                                }

                                override fun onError(parentId: String) = done(null)
                            },
                        )
                    }.onFailure { done(null) }
                }

                override fun onConnectionFailed() = done(null)
                override fun onConnectionSuspended() = done(null)
            },
            null,
        )
        browser = client
        runCatching { client.connect() }.onFailure { done(null) }
    }

    /** Reuse the controller from playFromSearch, with active sessions available through notification access. */
    fun playingPackage(controller: MediaController?): String? {
        if (controller != null && isPlaying(controller)) return controller.packageName
        val sessions = runCatching {
            val listener = ComponentName(context, NotificationAccessService::class.java)
            context.getSystemService(MediaSessionManager::class.java)?.getActiveSessions(listener).orEmpty()
        }.getOrDefault(emptyList())
        return sessions.firstOrNull(::isPlaying)?.packageName
    }

    private fun isPlaying(controller: MediaController): Boolean = runCatching {
        controller.playbackState?.state == PlaybackState.STATE_PLAYING
    }.getOrDefault(false)

    private fun browserServices(): List<ComponentName> = runCatching {
        context.packageManager
            .queryIntentServices(android.content.Intent(MediaBrowserService.SERVICE_INTERFACE), 0)
            .mapNotNull { info -> info.serviceInfo?.let { ComponentName(it.packageName, it.name) } }
            .distinct()
    }.getOrDefault(emptyList())

    private fun appLabel(packageName: String): String = runCatching {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        context.packageManager.getApplicationLabel(info).toString()
    }.getOrDefault("")

    private companion object {
        const val TIMEOUT_MS = 5_000L
        /** Providers whose sessions speak playFromSearch. Order matters when no app was named. */
        val KNOWN_PROVIDERS = listOf("com.spotify.music", "com.google.android.apps.youtube.music")
    }
}
