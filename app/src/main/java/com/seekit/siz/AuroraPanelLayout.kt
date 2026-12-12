package com.seekit.siz

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.widget.LinearLayout

class AuroraPanelLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val shape = Path()
    private val radius = dp(30f)

    init {
        setWillNotDraw(false)
        background = null
    }

    override fun onDraw(canvas: Canvas) {
        shape.reset()
        shape.addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(shape)
        fill.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(Color.rgb(19, 19, 22), Color.rgb(13, 13, 16)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        drawGlow(canvas, width * .18f, height * 1.06f, width * .62f, Color.argb(92, 70, 220, 157))
        drawGlow(canvas, width * .52f, height * 1.05f, width * .58f, Color.argb(95, 56, 213, 230))
        drawGlow(canvas, width * .86f, height * 1.04f, width * .60f, Color.argb(88, 224, 82, 190))
        canvas.restore()

        stroke.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(Color.argb(38, 255, 255, 255), Color.argb(90, 92, 232, 211), Color.argb(72, 225, 101, 196)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(.5f, .5f, width - .5f, height - .5f, radius, radius, stroke)
        super.onDraw(canvas)
    }

    private fun drawGlow(canvas: Canvas, x: Float, y: Float, r: Float, color: Int) {
        glow.shader = RadialGradient(x, y, r, color, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, r, glow)
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density
}
