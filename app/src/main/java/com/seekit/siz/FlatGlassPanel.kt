package com.seekit.siz

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout

internal class FlatGlassPanel(
    context: Context,
    private val content: ViewGroup,
    radiusDp: Float,
    maxHeightDp: Float = Float.POSITIVE_INFINITY,
    private val maxScreenFraction: Float = 1f,
) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val radius = radiusDp * density
    private val maxHeight = (maxHeightDp * density).toInt()
    private val bounds = RectF()
    private val rimBounds = RectF()
    private val innerBounds = RectF()
    private val palette = SizTheme.palette(context)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.panel }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val highlight = Paint(rim)
    private val lip = Paint(rim)

    init {
        setWillNotDraw(false)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        clipToOutline = true
        content.clipChildren = true
        content.clipToPadding = true
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        content.measure(widthMeasureSpec, heightMeasureSpec)
        val ceiling = minOf(maxHeight, (resources.displayMetrics.heightPixels * maxScreenFraction).toInt())
        if (content.measuredHeight > ceiling) {
            content.measure(
                MeasureSpec.makeMeasureSpec(content.measuredWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(ceiling, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(content.measuredWidthAndState, content.measuredHeightAndState)
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        if (width == 0 || height == 0) return
        bounds.set(0f, 0f, width.toFloat(), height.toFloat())
        rimBounds.set(bounds)
        rimBounds.inset(density / 2f, density / 2f)
        innerBounds.set(bounds)
        innerBounds.inset(density * 1.5f, density * 1.5f)

        rim.shader = LinearGradient(
            0f, 0f, bounds.right, bounds.bottom, palette.rimTop, palette.rimBottom, Shader.TileMode.CLAMP,
        )
        highlight.shader = LinearGradient(
            0f, innerBounds.top, 0f, innerBounds.top + density * 8f,
            palette.highlight, 0x00FFFFFF, Shader.TileMode.CLAMP,
        )
        lip.shader = LinearGradient(
            0f, innerBounds.bottom - density * 6f, 0f, innerBounds.bottom,
            0x00000000, palette.lip, Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRoundRect(bounds, radius, radius, fill)
        val rimRadius = radius - density / 2f
        canvas.drawRoundRect(rimBounds, rimRadius, rimRadius, rim)
        val innerRadius = radius - density * 1.5f
        canvas.drawRoundRect(innerBounds, innerRadius, innerRadius, highlight)
        canvas.drawRoundRect(innerBounds, innerRadius, innerRadius, lip)
    }
}
