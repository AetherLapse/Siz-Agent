package com.seekit.siz

import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/** Owns subscriptions only while the answer sheet is showing this card. */
internal class NowPlayingCard(
    context: Context,
    initial: MediaController?,
    private val fallback: String,
    private val onTrack: (String, String?) -> Unit = { _, _ -> },
) : LinearLayout(context) {
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private val main = Handler(Looper.getMainLooper())
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private var controller: MediaController? = initial
    private var state: PlaybackState? = null
    private var duration = 0L
    private val cover = ImageView(context).apply {
        background = GradientDrawable().apply {
            setColor(0x33FFFFFF)
            cornerRadius = dp(16).toFloat()
        }
        clipToOutline = true
    }
    private fun line(size: Float) = TextView(context).apply {
        textSize = size
        setTextColor(if (size >= 16f) Color.WHITE else 0xFFCECED8.toInt())
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val title = line(17f).apply { setTypeface(typeface, Typeface.BOLD) }
    private val artist = line(14f)
    private val time = line(12f)
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 1000
    }
    private val controls = LinearLayout(context)
    private val toggle: ImageButton
    private val ticker = object : Runnable {
        override fun run() {
            val snapshot = state
            val playing = snapshot?.state == PlaybackState.STATE_PLAYING
            if (duration <= 0) return
            val elapsed = MediaDisplay.elapsed(snapshot?.position ?: 0L, snapshot?.lastPositionUpdateTime ?: 0L,
                SystemClock.elapsedRealtime(), snapshot?.playbackSpeed ?: 1f, playing, duration)
            time.text = "${MediaDisplay.time(elapsed)} / ${MediaDisplay.time(duration)}"
            progress.progress = (elapsed.toDouble() / duration * progress.max).toInt()
            if (playing && isAttachedToWindow) main.postDelayed(this, 1000)
        }
    }

    init {
        setPadding(0, dp(8), 0, 0)
        addView(cover, LayoutParams(dp(64), dp(64)))
        val info = LinearLayout(context).apply { orientation = VERTICAL }
        addView(info, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(14) })
        info.addView(title)
        info.addView(artist)
        info.addView(time)
        info.addView(progress, LayoutParams(LayoutParams.MATCH_PARENT, dp(8)))
        info.addView(controls)
        button(android.R.drawable.ic_media_previous, "Previous track") { skipToPrevious() }
        toggle = button(android.R.drawable.ic_media_play, "Play") {
            if (state?.state == PlaybackState.STATE_PLAYING) pause() else play()
        }
        button(android.R.drawable.ic_media_next, "Next track") { skipToNext() }
    }

    private fun button(icon: Int, label: String, action: MediaController.TransportControls.() -> Unit) =
        ImageButton(context).apply {
            setImageResource(icon)
            setColorFilter(Color.WHITE)
            contentDescription = label
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { runCatching { controller?.transportControls?.action() } }
            controls.addView(this, LayoutParams(dp(48), dp(48)))
        }

    private fun metadata(data: MediaMetadata?) {
        val description = data?.description
        title.text = data?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: description?.title ?: fallback
        val provider = controller?.let { MusicPrefs.playerLabel(context, it.packageName) }
        onTrack(title.text.toString(), provider)
        artist.text = data?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: data?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: description?.subtitle
            ?: provider ?: "No accessible media session"
        val image = description?.iconBitmap
        if (image != null && !image.isRecycled) {
            cover.scaleType = ImageView.ScaleType.CENTER_CROP
            cover.setImageBitmap(image)
        } else {
            cover.scaleType = ImageView.ScaleType.CENTER_INSIDE
            cover.setImageResource(android.R.drawable.ic_media_play)
        }
        duration = data?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
        time.visibility = if (duration > 0) VISIBLE else GONE
        progress.visibility = time.visibility
        refresh()
    }

    private fun refresh() {
        val playing = state?.state == PlaybackState.STATE_PLAYING
        toggle.setImageResource(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
        toggle.contentDescription = if (playing) "Pause" else "Play"
        controls.visibility = if (controller == null) GONE else VISIBLE
        main.removeCallbacks(ticker)
        ticker.run()
    }

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(value: PlaybackState?) {
            state = value
            refresh()
        }
        override fun onMetadataChanged(value: MediaMetadata?) = metadata(value)
        override fun onSessionDestroyed() = bind(null)
    }

    private fun bind(next: MediaController?) {
        runCatching { controller?.unregisterCallback(callback) }
        controller = next
        runCatching { next?.registerCallback(callback, main) }
        state = runCatching { next?.playbackState }.getOrNull()
        metadata(runCatching { next?.metadata }.getOrNull())
    }

    private val changes = MediaSessionManager.OnActiveSessionsChangedListener { sessions ->
        val active = sessions?.firstOrNull {
            runCatching { it.playbackState?.state == PlaybackState.STATE_PLAYING }.getOrDefault(false)
        }
        if (isAttachedToWindow && active != null && active.sessionToken != controller?.sessionToken) bind(active)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        bind(controller)
        runCatching {
            val listener = ComponentName(context, NotificationAccessService::class.java)
            manager.addOnActiveSessionsChangedListener(changes, listener, main)
            changes.onActiveSessionsChanged(manager.getActiveSessions(listener))
        }
    }

    override fun onDetachedFromWindow() {
        main.removeCallbacks(ticker)
        runCatching { controller?.unregisterCallback(callback) }
        runCatching { manager.removeOnActiveSessionsChangedListener(changes) }
        super.onDetachedFromWindow()
    }
}
