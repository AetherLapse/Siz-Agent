package com.seekit.siz

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import androidx.appcompat.widget.SwitchCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import kotlin.math.roundToInt

/**
 * Pure colour maths for [SizSwitch], kept free of android.* so unit tests cover it.
 * Red/black/white glass identity: a dark charcoal glass track when off (not a washed
 * translucent white, which disappeared into the glass cards), Siz red when on, and a
 * white thumb in both states. Top/bottom pairs give the track a lit-glass gradient.
 */
internal object SizSwitchStyle {
    const val TRACK_OFF = 0xFF232329.toInt()
    const val TRACK_OFF_TOP = 0xFF3A3A42.toInt()
    const val TRACK_ON = 0xFFD92318.toInt()
    const val TRACK_ON_TOP = 0xFFFF5147.toInt()
    const val TRACK_STROKE_OFF = 0x38FFFFFF
    const val TRACK_STROKE_ON = 0x59FFFFFF
    const val THUMB = 0xFFFFFFFF.toInt()
    const val THUMB_BOTTOM = 0xFFE9E9EE.toInt()
    const val THUMB_STROKE_OFF = 0x1A000000
    const val THUMB_STROKE_ON = 0x40D92318
    const val GLYPH_OFF = 0xFF8E8E93.toInt()
    const val GLYPH_ON = 0xFFD92318.toInt()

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
    fun trackTopColor(fraction: Float): Int = blend(TRACK_OFF_TOP, TRACK_ON_TOP, fraction)
    fun trackStrokeColor(fraction: Float): Int = blend(TRACK_STROKE_OFF, TRACK_STROKE_ON, fraction)
    fun thumbStrokeColor(fraction: Float): Int = blend(THUMB_STROKE_OFF, THUMB_STROKE_ON, fraction)

    /** Thumb glyph crossfade: grey minus when off, red check when on. */
    fun glyphOffAlpha(fraction: Float): Int = ((1f - fraction.coerceIn(0f, 1f)) * 255).roundToInt()
    fun glyphOnAlpha(fraction: Float): Int = (fraction.coerceIn(0f, 1f) * 255).roundToInt()
}

/**
 * The one switch used everywhere in Siz — App/Siz/Chat settings preferences and the
 * permission rows all route through here (via [PermissionSwitch]).
 *
 * Geometry (frame-checked): 52x32dp track, radius 16dp; the thumb drawable is 32dp
 * wide with a 26dp circle drawn 3dp inside it, so the thumb keeps a 3dp inset on
 * every side at both ends of its 20dp travel. The previous flat GradientDrawables
 * sat flush against the track edge with no shadow, highlight or glyph, which is
 * what made the toggles look unfinished against the glass cards.
 * Touch target stays 48dp tall even though the visual track is 32dp.
 */
open class SizSwitch @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    SwitchCompat(context, attrs) {

    private val density = resources.displayMetrics.density
    private fun dp(value: Float) = value * density

    private val track = TrackDrawable(density)
    private val thumb = ThumbDrawable(density)
    private var fraction = 0f
    private var animator: ValueAnimator? = null
    // Guards overrides the superclass constructor may call before init runs.
    private var ready = false

    init {
        trackDrawable = track
        thumbDrawable = thumb
        showText = false
        switchMinWidth = dp(52f).roundToInt()
        switchPadding = dp(16f).roundToInt()
        minimumHeight = dp(48f).roundToInt()
        minimumWidth = dp(52f).roundToInt()
        setPadding(0, 0, 0, 0)
        setTextColor(Color.WHITE)
        textSize = 16f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        fraction = if (isChecked) 1f else 0f
        applyStyle()
        ready = true
    }

    override fun setChecked(checked: Boolean) {
        val changed = isChecked != checked
        super.setChecked(checked)
        // The superclass constructor can call this before our fields exist.
        if (!changed || !ready) return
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
        if (ready) applyStyle()
        super.onDetachedFromWindow()
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (!ready) return
        val alpha = if (isEnabled) 255 else 102
        track.alpha = alpha
        thumb.alpha = alpha
        val pressed = android.R.attr.state_pressed in drawableState
        val focused = android.R.attr.state_focused in drawableState
        track.pressed = pressed
        track.focused = focused
        thumb.pressed = pressed
    }

    private fun animateTo(target: Float) {
        animator?.cancel()
        if (!isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) {
            fraction = target
            applyStyle()
            return
        }
        animator = ValueAnimator.ofFloat(fraction, target).apply {
            duration = 220
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener {
                fraction = it.animatedValue as Float
                applyStyle()
            }
            start()
        }
    }

    private fun applyStyle() {
        track.fraction = fraction
        thumb.fraction = fraction
        track.invalidateSelf()
        thumb.invalidateSelf()
    }
}

/** Dark-glass / red-gradient pill with a hairline rim and a top edge highlight. */
private class TrackDrawable(private val density: Float) : Drawable() {
    var fraction = 0f
    var pressed = false
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    var focused = false
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    private var alpha = 255
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun getIntrinsicWidth() = (52 * density).roundToInt()
    override fun getIntrinsicHeight() = (32 * density).roundToInt()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val radius = b.height() / 2f
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())

        paint.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            SizSwitchStyle.trackTopColor(fraction), SizSwitchStyle.trackColor(fraction),
            Shader.TileMode.CLAMP,
        )
        paint.style = Paint.Style.FILL
        paint.alpha = alpha
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null

        // Lit top edge, the glass cue the flat track was missing.
        val inset = density
        rect.inset(inset, inset)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = Color.WHITE
        paint.alpha = ((if (pressed) 0x4D else 0x2E) * alpha / 255)
        canvas.drawArc(rect, 180f, 180f, false, paint)

        // Hairline rim; brighter on focus so keyboard/D-pad users can see it.
        rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        rect.inset(density / 2, density / 2)
        val rim = if (focused) 0xB3FFFFFF.toInt() else SizSwitchStyle.trackStrokeColor(fraction)
        paint.color = rim
        paint.alpha = ((rim ushr 24) * alpha / 255)
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.alpha = 255
    }

    override fun setAlpha(alpha: Int) { this.alpha = alpha; invalidateSelf() }
    override fun getAlpha() = alpha
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        pressed = android.R.attr.state_pressed in state
        focused = android.R.attr.state_focused in state
        return true
    }
}

/** White thumb with soft shadow, hairline stroke and a minus/check glyph. */
private class ThumbDrawable(private val density: Float) : Drawable() {
    var fraction = 0f
    var pressed = false
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    private var alpha = 255
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val check = Path()

    // 32dp bounds, 26dp circle: the 3dp margin is the track inset at both ends.
    override fun getIntrinsicWidth() = (32 * density).roundToInt()
    override fun getIntrinsicHeight() = (32 * density).roundToInt()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val radius = (13f + if (pressed) 0.75f else 0f) * density

        paint.shader = LinearGradient(
            0f, cy - radius, 0f, cy + radius,
            SizSwitchStyle.THUMB, SizSwitchStyle.THUMB_BOTTOM, Shader.TileMode.CLAMP,
        )
        paint.style = Paint.Style.FILL
        paint.alpha = alpha
        paint.setShadowLayer(3f * density, 0f, 1.5f * density, 0x59000000)
        canvas.drawCircle(cx, cy, radius, paint)
        paint.clearShadowLayer()
        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        val stroke = SizSwitchStyle.thumbStrokeColor(fraction)
        paint.color = stroke
        paint.alpha = ((stroke ushr 24) * alpha / 255)
        canvas.drawCircle(cx, cy, radius - density / 2, paint)
        paint.alpha = 255

        glyph.strokeWidth = 2f * density
        val offAlpha = SizSwitchStyle.glyphOffAlpha(fraction)
        if (offAlpha > 0) {
            glyph.color = SizSwitchStyle.GLYPH_OFF
            glyph.alpha = offAlpha * alpha / 255
            canvas.drawLine(cx - 4f * density, cy, cx + 4f * density, cy, glyph)
        }
        val onAlpha = SizSwitchStyle.glyphOnAlpha(fraction)
        if (onAlpha > 0) {
            glyph.color = SizSwitchStyle.GLYPH_ON
            glyph.alpha = onAlpha * alpha / 255
            check.reset()
            check.moveTo(cx - 4.5f * density, cy + 0.25f * density)
            check.lineTo(cx - 1.5f * density, cy + 3.25f * density)
            check.lineTo(cx + 4.5f * density, cy - 3.5f * density)
            canvas.drawPath(check, glyph)
        }
        glyph.alpha = 255
    }

    override fun setAlpha(alpha: Int) { this.alpha = alpha; invalidateSelf() }
    override fun getAlpha() = alpha
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        pressed = android.R.attr.state_pressed in state
        return true
    }
}
