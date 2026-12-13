package com.seekit.siz

import android.content.ComponentName
import android.content.Context
import android.media.browse.MediaBrowser
import android.media.session.MediaController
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
 * not implement `playFromSearch`, [onResult] gets `false` and the caller falls back to the intent path.
 */
class BrowserPlayback(private val context: Context) {

    private val main = Handler(Looper.getMainLooper())

    /** True when any installed app exposes a MediaBrowserService at all — cheap pre-check. */
    fun isSupported(): Boolean = browserServices().isNotEmpty()

    /**
     * Attempts background playback. [preferredPackage] wins when the user named an app ("on Spotify");
     * otherwise the instant-play app (BitChord) goes first, then Spotify and YouTube Music.
     * [onResult] is always called exactly once, on the main thread.
     */
    fun play(query: String, preferredPackage: String? = null, onResult: (Boolean) -> Unit) {
        val services = browserServices()
        val component = services.firstOrNull { it.packageName == preferredPackage }
            ?: services.firstOrNull { MediaProviderPicker.isInstantPlay(it.packageName, appLabel(it.packageName)) }
            ?: services.firstOrNull { it.packageName in KNOWN_PROVIDERS }
            ?: run {
                onResult(false)
                return
            }

        var finished = false
        var browser: MediaBrowser? = null
        val done: (Boolean) -> Unit = { ok ->
            if (!finished) {
                finished = true
                runCatching { browser?.disconnect() }
                onResult(ok)
            }
        }

        main.postDelayed({ done(false) }, TIMEOUT_MS)

        val client = MediaBrowser(
            context,
            component,
            object : MediaBrowser.ConnectionCallback() {
                override fun onConnected() {
                    val active = browser ?: return done(false)
                    // A token only exists once something is subscribed; the root id is the documented way in.
                    runCatching {
                        active.subscribe(
                            active.root,
                            object : MediaBrowser.SubscriptionCallback() {
                                override fun onChildrenLoaded(parentId: String, children: MutableList<MediaBrowser.MediaItem>) {
                                    val controller = runCatching { MediaController(context, active.sessionToken) }.getOrNull()
                                        ?: return done(false)
                                    runCatching {
                                        controller.transportControls.playFromSearch(query, null)
                                    }.onFailure { return done(false) }
                                    done(true)
                                }
                            },
                        )
                    }.onFailure { done(false) }
                }

                override fun onConnectionFailed() = done(false)
                override fun onConnectionSuspended() = done(false)
            },
            null,
        )
        browser = client
        runCatching { client.connect() }.onFailure { done(false) }
    }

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
