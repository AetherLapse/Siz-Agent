package com.seekit.siz

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import androidx.appcompat.widget.AppCompatButton
import kotlin.math.min

class BeamButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.buttonStyle,
) : AppCompatButton(context, attrs, defStyleAttr) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = Color.rgb(255, 255, 255)
    }
    private val beamGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(5.5f)
        strokeCap = Paint.Cap.ROUND
        alpha = 72
    }
    private val beam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.2f)
        strokeCap = Paint.Cap.ROUND
    }
    private val visibleBounds = Rect()
    private val beamMatrix = Matrix()
    private var beamGradient: LinearGradient? = null
    private var beamGradientSize = 0L
    var animateBeam = true
        set(value) {
            field = value
            invalidate()
        }

    init {
        background = null
        backgroundTintList = null
        supportBackgroundTintList = null
        stateListAnimator = null
        isAllCaps = false
        setTextColor(Color.rgb(17, 17, 21))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        letterSpacing = .01f
        gravity = Gravity.CENTER
        includeFontPadding = false
        minHeight = 0
        minWidth = 0
        setWillNotDraw(false)
    }

    override fun onDraw(canvas: Canvas) {
        val inset = dp(1.5f)
        val radius = min(dp(18f), (height - inset * 2f) / 2f)
        fill.color = when {
            !isEnabled -> Color.rgb(202, 202, 209)
            isPressed -> Color.rgb(234, 234, 240)
            else -> Color.rgb(250, 250, 252)
        }
        canvas.drawRoundRect(inset, inset, width - inset, height - inset, radius, radius, fill)
        canvas.drawRoundRect(inset, inset, width - inset, height - inset, radius, radius, border)

        val left = radius + dp(5f)
        val right = width - radius - dp(5f)
        val y = height - inset - dp(.8f)
        val animated = animateBeam && ValueAnimator.areAnimatorsEnabled()
        val phase = if (animated) {
            (SystemClock.uptimeMillis() % BEAM_CYCLE_MS).toFloat() / BEAM_CYCLE_MS.toFloat()
        } else {
            .5f
        }
        val center = left + (right - left) * phase
        val spread = width * .22f
        // One gradient per width, slid by matrix: allocating a gradient +
        // colour array on every 50ms frame was pure GC churn.
        val gradient = beamGradient?.takeIf { beamGradientSize == (width.toLong() shl 32 or height.toLong()) } ?: LinearGradient(
            -spread, y, spread, y, BEAM_COLORS, null, Shader.TileMode.CLAMP,
        ).also { beamGradient = it; beamGradientSize = width.toLong() shl 32 or height.toLong() }
        beamMatrix.setTranslate(center, 0f)
        gradient.setLocalMatrix(beamMatrix)
        beamGlow.shader = gradient
        beam.shader = gradient
        canvas.drawLine(left, y, right, y, beamGlow)
        canvas.drawLine(left, y, right, y, beam)
        super.onDraw(canvas)
        if (
            animated && isShown &&
            windowVisibility == View.VISIBLE && getGlobalVisibleRect(visibleBounds)
        ) {
            postInvalidateDelayed(50L)
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density

    companion object {
        private const val BEAM_CYCLE_MS = 4_600L
        private val BEAM_COLORS = intArrayOf(
            Color.TRANSPARENT,
            Color.rgb(72, 222, 202),
            Color.WHITE,
            Color.rgb(215, 87, 190),
            Color.TRANSPARENT,
        )
    }
}
