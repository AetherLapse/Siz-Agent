package com.seekit.siz

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.animation.DecelerateInterpolator
import androidx.appcompat.widget.SwitchCompat
import kotlin.math.roundToInt

/**
 * Pure colour maths for [SizSwitch], kept free of android.* so unit tests cover it.
 * Colours are packed ARGB ints, matching the red/black/white identity: a translucent
 * white glass track when off, red when on, and a white thumb in both states.
 */
internal object SizSwitchStyle {
    const val TRACK_OFF = 0x33FFFFFF
    const val TRACK_ON = 0xE6FF3B30.toInt()
    const val TRACK_STROKE_OFF = 0x59FFFFFF
    const val TRACK_STROKE_ON = 0xFFFF6B61.toInt()
    const val THUMB = 0xFFFFFFFF.toInt()
    const val THUMB_STROKE_OFF = 0x66FFFFFF
    const val THUMB_STROKE_ON = 0xFFFF3B30.toInt()

    fun blend(from: Int, to: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val a = (from ushr shift) and 0xFF
            val b = (to ushr shift) and 0xFF
            return (a + (b - a) * f).roundToInt().coerceIn(0, 255)
        }
        return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    fun trackColor(fraction: Float): Int = blend(TRACK_OFF, TRACK_ON, fraction)
    fun trackStrokeColor(fraction: Float): Int = blend(TRACK_STROKE_OFF, TRACK_STROKE_ON, fraction)
    fun thumbStrokeColor(fraction: Float): Int = blend(THUMB_STROKE_OFF, THUMB_STROKE_ON, fraction)
}

/**
 * The one switch used everywhere in Siz: glass track, red on-state, white thumb.
 * SwitchCompat animates the thumb travel; this class animates the track/thumb colours
 * alongside it and guarantees a 48dp touch target even when the visual track is 32dp.
 */
open class SizSwitch @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    SwitchCompat(context, attrs) {

    private val density = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()

    private lateinit var track: GradientDrawable
    private lateinit var thumb: GradientDrawable
    private var fraction = 0f
    private var animator: ValueAnimator? = null

    init {
        track = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setSize(dp(52), dp(32))
        }
        thumb = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(SizSwitchStyle.THUMB)
            setSize(dp(24), dp(24))
        }
        trackDrawable = track
        thumbDrawable = thumb
        showText = false
        switchMinWidth = dp(52)
        switchPadding = dp(8)
        minimumHeight = dp(48)
        minimumWidth = dp(56)
        setTextColor(Color.WHITE)
        textSize = 16f
        fraction = if (isChecked) 1f else 0f
        applyStyle()
    }

    override fun setChecked(checked: Boolean) {
        val changed = isChecked != checked
        super.setChecked(checked)
        // The superclass constructor can call this before our fields exist.
        if (!changed || !::track.isInitialized) return
        animateTo(if (checked) 1f else 0f)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animator?.isRunning != true) {
            fraction = if (isChecked) 1f else 0f
            applyStyle()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        fraction = if (isChecked) 1f else 0f
        if (::track.isInitialized) applyStyle()
        super.onDetachedFromWindow()
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (!::track.isInitialized) return
        val alpha = if (isEnabled) 255 else 102
        track.alpha = alpha
        thumb.alpha = alpha
    }

    private fun animateTo(target: Float) {
        animator?.cancel()
        if (!isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) {
            fraction = target
            applyStyle()
            return
        }
        animator = ValueAnimator.ofFloat(fraction, target).apply {
            duration = 200
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                fraction = it.animatedValue as Float
                applyStyle()
            }
            start()
        }
    }

    private fun applyStyle() {
        track.setColor(SizSwitchStyle.trackColor(fraction))
        track.setStroke(dp(1), SizSwitchStyle.trackStrokeColor(fraction))
        thumb.setColor(SizSwitchStyle.THUMB)
        thumb.setStroke(dp(1), SizSwitchStyle.thumbStrokeColor(fraction))
    }
}
