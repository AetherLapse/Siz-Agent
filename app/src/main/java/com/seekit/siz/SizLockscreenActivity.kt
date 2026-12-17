package com.seekit.siz

import android.media.session.MediaController
import android.media.session.MediaSession
import androidx.lifecycle.MutableLiveData
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView

/**
 * Shows the Siz pill and its answer on top of the lockscreen.
 *
 * An overlay window cannot draw over the keyguard on modern Android, so the result was that a command spoken from
 * the lockscreen ran silently: the action happened, nothing was visible. This is a transparent activity with
 * showWhenLocked, which is the sanctioned way to appear there. It mirrors the overlay's pill shape and material
 * rather than re-implementing the whole overlay.
 */
class SizLockscreenActivity : AppCompatActivity() {

    private val dismiss = Handler(Looper.getMainLooper())
    private val hide = Runnable { finishAndRemoveTask() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.setDimAmount(0f)

        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { "SIZ" }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(16), dp(16), dp(28))
        }
        root.setOnClickListener { finishAndRemoveTask() }

        val glass = LiquidGlassView(this).apply {
            cornerRadius = dp(28).toFloat()
            material = GlassMaterial.REGULAR
            glassTint = 0x3DFFFFFF
            refractionHeight = dp(18).toFloat()
            bevelWidth = dp(24).toFloat()
            dispersionStrength = 0.07f
            enableSensorHighlight = true
            enableAdaptiveTint = true
            enableDynamicBackground = true
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(16))
            setBackgroundColor(0x66101116.toInt())
        }
        column.addView(TextView(this).apply {
            this.text = label
            setTextColor(Color.parseColor("#8B84FF"))
            textSize = 10f
            letterSpacing = .12f
            setTypeface(typeface, Typeface.BOLD)
        })
        @Suppress("DEPRECATION")
        val token = intent.getParcelableExtra<MediaSession.Token>(EXTRA_TOKEN)
        if (token != null) {
            column.addView(NowPlayingCard(this, MediaController(this, token), text))
        } else if (text.isBlank()) {
            val suggestions = LinearLayout(this)
            column.addView(suggestions)
            prompt.observe(this) { request ->
                suggestions.removeAllViews()
                if (request != null) suggestions.addView(SuggestionChips(this, request.choices, request.submit))
            }
        } else {
            column.addView(TextView(this).apply {
                this.text = text
                setTextColor(Color.parseColor("#F3F0FF"))
                textSize = 15f
                setLineSpacing(dp(3).toFloat(), 1f)
                setPadding(0, dp(6), 0, 0)
            })
        }
        glass.addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(glass, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)

        dismiss.postDelayed(hide, if (text.isBlank()) 8_000L else 14_000L)
    }

    override fun onDestroy() {
        dismiss.removeCallbacks(hide)
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    internal data class Prompt(val choices: List<String>, val submit: (String) -> Unit)

    companion object {
        internal val prompt = MutableLiveData<Prompt?>()
        const val EXTRA_TOKEN = "siz.media.token"
        const val EXTRA_TEXT = "siz.text"
        const val EXTRA_LABEL = "siz.label"
    }
}
