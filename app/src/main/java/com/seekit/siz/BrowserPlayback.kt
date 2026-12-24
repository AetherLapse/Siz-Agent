package com.seekit.siz

import android.content.ComponentName
import android.content.Context
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Bundle
import android.os.Looper
import android.provider.MediaStore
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
        onResult: (MediaController?) -> Unit,
    ) {
        // An already-connected player may support search even without an exported browser service.
        // Spotify's live session does not always advertise ACTION_PLAY_FROM_SEARCH, so try the
        // command anyway when a session exists; the caller verifies audio and falls back to the
        // foreground intent + result tap if nothing actually starts.
        if (preferredPackage != null) {
            val live = sessions().firstOrNull { it.packageName == preferredPackage }
            if (live != null && runCatching {
                    live.transportControls.playFromSearch(query, searchExtras(query))
                    true
                }.getOrDefault(false)) {
                onResult(live)
                return
            }
        }
        val services = browserServices()
        val preferred = services.firstOrNull { it.packageName == preferredPackage }
        val component = if (preferredPackage != null) {
            preferred
        } else {
            services.firstOrNull { MediaProviderPicker.isInstantPlay(it.packageName, appLabel(it.packageName)) }
                ?: services.firstOrNull { it.packageName in KNOWN_PROVIDERS }
        }
        if (component == null) {
            onResult(null)
            return
        }

        var finished = false
        var browser: MediaBrowser? = null
        val done: (MediaController?) -> Unit = { controller ->
            if (!finished) {
                finished = true
                if (controller == null) {
                    runCatching { browser?.disconnect() }
                } else {
                    // Hold the browser connection open while playback establishes; disconnecting
                    // in the same instant as playFromSearch/playFromMediaId can cancel the start
                    // in Spotify before audio begins.
                    val held = browser
                    main.postDelayed({ runCatching { held?.disconnect() } }, HOLD_MS)
                }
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
                    // Platform android.media.browse.MediaBrowser has no search() /
                    // SearchCallback (those are androidx.media3). The platform route is:
                    // subscribe() to walk the browse tree, then drive the session through
                    // MediaController.transportControls (playFromMediaId / playFromSearch).
                    var settled = false
                    fun controller(): MediaController? =
                        runCatching { MediaController(context, active.sessionToken) }.getOrNull()
                    fun fallbackPlayFromSearch() {
                        if (finished || settled) return
                        settled = true
                        val c = controller() ?: return done(null)
                        runCatching {
                            c.transportControls.playFromSearch(query, searchExtras(query))
                        }.onFailure { return done(null) }
                        done(c)
                    }
                    fun normalize(text: String): String =
                        text.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
                    val queryTokens = normalize(query).split(" ").filter { it.length > 1 }
                    fun titleMatches(item: MediaBrowser.MediaItem): Boolean {
                        val title = normalize(item.description?.title?.toString().orEmpty())
                        if (title.isEmpty() || queryTokens.isEmpty()) return false
                        return queryTokens.all { title.contains(it) }
                    }
                    val visited = mutableSetOf<String>()
                    var pending = 0
                    fun subscribe(parentId: String, depth: Int) {
                        if (finished || settled) return
                        if (!visited.add(parentId) || visited.size > MAX_BROWSE_NODES) return
                        pending++
                        var delivered = false
                        runCatching {
                            active.subscribe(
                                parentId,
                                object : MediaBrowser.SubscriptionCallback() {
                                    override fun onChildrenLoaded(
                                        parentId: String,
                                        children: MutableList<MediaBrowser.MediaItem>,
                                    ) {
                                        // Subscription callbacks can fire again on
                                        // children updates; only the first counts.
                                        if (delivered) return
                                        delivered = true
                                        pending--
                                        if (finished || settled) return
                                        // Only play a browse item whose title actually
                                        // matches the query; never guess a wrong song.
                                        val match = children.firstOrNull { it.isPlayable && titleMatches(it) }
                                        if (match != null) {
                                            val c = controller()
                                            if (c == null) {
                                                fallbackPlayFromSearch()
                                                return
                                            }
                                            settled = true
                                            runCatching {
                                                c.transportControls.playFromMediaId(
                                                    match.mediaId,
                                                    searchExtras(query),
                                                )
                                            }.onSuccess { done(c) }
                                                .onFailure {
                                                    settled = false
                                                    fallbackPlayFromSearch()
                                                }
                                            return
                                        }
                                        if (depth < MAX_BROWSE_DEPTH) {
                                            // Search-labelled nodes first, then the rest.
                                            children.filter { it.isBrowsable }
                                                .sortedByDescending {
                                                    normalize(it.description?.title?.toString().orEmpty())
                                                        .contains("search")
                                                }
                                                .take(MAX_BROWSE_CHILDREN)
                                                .forEach { child ->
                                                    child.mediaId?.let { subscribe(it, depth + 1) }
                                                }
                                        }
                                        if (pending == 0) fallbackPlayFromSearch()
                                    }

                                    override fun onError(parentId: String) {
                                        if (delivered) return
                                        delivered = true
                                        pending--
                                        if (pending == 0) fallbackPlayFromSearch()
                                    }
                                },
                            )
                        }.onFailure {
                            pending--
                            if (pending == 0) fallbackPlayFromSearch()
                        }
                    }
                    // Subscribing the root also makes the session token usable for the
                    // MediaController fallback if no browse item matches.
                    subscribe(active.root, 0)
                    // Don't let a slow browse tree eat the whole timeout: fall back
                    // to playFromSearch while there is still time to verify audio.
                    main.postDelayed({ fallbackPlayFromSearch() }, BROWSE_BUDGET_MS)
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
    fun playingController(controller: MediaController? = null): MediaController? {
        if (controller != null && isPlaying(controller)) return controller
        return sessions().firstOrNull(::isPlaying)
    }

    private fun sessions(): List<MediaController> = runCatching {
        val listener = ComponentName(context, NotificationAccessService::class.java)
        context.getSystemService(MediaSessionManager::class.java)?.getActiveSessions(listener).orEmpty()
    }.getOrDefault(emptyList())

    /** Resolve an exact third-party player name without treating "in the dark" as an app. */
    fun namedPackage(name: String): String? {
        val handlers = runCatching {
            val intent = android.content.Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            context.packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }
        }.getOrDefault(emptyList())
        return (sessions().map { it.packageName } + browserServices().map { it.packageName } + handlers)
            .distinct().firstOrNull { appLabel(it).equals(name, ignoreCase = true) }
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

    private fun searchExtras(query: String): Bundle = Bundle().apply {
        putString(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio")
        putString(MediaStore.EXTRA_MEDIA_TITLE, query)
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val HOLD_MS = 10_000L
        const val MAX_BROWSE_DEPTH = 2
        const val MAX_BROWSE_NODES = 12
        const val MAX_BROWSE_CHILDREN = 6
        const val BROWSE_BUDGET_MS = 2_500L
        /** Providers whose sessions speak playFromSearch. Order matters when no app was named. */
        val KNOWN_PROVIDERS = listOf("com.spotify.music", "com.google.android.apps.youtube.music")
    }
}
