package com.seekit.siz

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout

/** A static glass-like surface. No background blur or perpetual overlay frame loop. */
class GlassPanelLayout(context: Context) : LinearLayout(context) {
    private val beam = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val density = resources.displayMetrics.density

    init {
        orientation = VERTICAL
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xF02B2D33.toInt(), 0xF0121318.toInt()),
        ).apply {
            cornerRadius = 22 * density
            setStroke(density.toInt().coerceAtLeast(1), 0x55FFFFFF)
        }
        setPadding((14 * density).toInt(), (10 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
        setWillNotDraw(false)
    }

    /** Light overlay chrome; the app's Settings cards keep their darker surface. */
    fun useOverlayGlass() {
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xB8293038.toInt(), 0xB91B1D29.toInt())).apply {
            cornerRadius = 30 * density
            setStroke((density).toInt().coerceAtLeast(1), 0x88FFFFFF.toInt())
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        beam.shader = LinearGradient(0f, 0f, w.toFloat().coerceAtLeast(1f), 0f,
            intArrayOf(Color.TRANSPARENT, 0xFF8DDFD3.toInt(), Color.WHITE, 0xFFE2BBEF.toInt(), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        beam.strokeWidth = 5 * density
        beam.alpha = 35
        canvas.drawLine(26 * density, height - 2 * density, width - 26 * density, height - 2 * density, beam)
        beam.strokeWidth = 1.4f * density
        beam.alpha = 230
        canvas.drawLine(26 * density, height - 2 * density, width - 26 * density, height - 2 * density, beam)
    }
}
