package com.seekit.siz

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView

/** Measure the content first so the lens always gets exact bounds, even after expansion. */
internal class AppGlass(context: Context, content: View, radius: Int = 22, private val isDock: Boolean = false) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val solid = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = radius * density
        setColor(SizTheme.palette(context).panelSolid)
        setStroke(density.toInt(), SizTheme.palette(context).divider)
    }
    // The library consumes ACTION_DOWN even with press effects disabled. Keep the
    // decorative layer out of dispatch so unhandled taps reach the card itself.
    private val lens = object : LiquidGlassView(context) {
        override fun dispatchTouchEvent(event: android.view.MotionEvent) = false
    }.apply {
        material = GlassMaterial.CLEAR
        cornerRadius = radius * density
        glassTint = if (isDock) 0x16FFFFFF else 0x20FFFFFF
        alpha = if (isDock) .54f else .68f
        enableShadow = false
        blurAmount = if (isDock) 5f else 3f
        enableAdaptiveTint = false
        // LiquidGlass uses its rounded-box SDF shader on Android 13+, displacement maps below it.
        useShaderPipeline = android.os.Build.VERSION.SDK_INT >= 33
        bevelWidth = minOf(radius.toFloat(), 18f) * density
        refractionHeight = 16f * density
        enableBackdropBlur = true
        enablePressEffect = false
        enableEdgeHighlight = true
        enableSensorHighlight = false
        dispersionStrength = .04f
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    init {
        addView(lens, LayoutParams(0, 0))
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        updateEffects()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Sampling the entire window captures text and controls a second time as a blurred halo.
        lens.backdropSource = rootView.findViewWithTag<DotBackdrop>(DotBackdrop.SOURCE)
    }

    fun updateEffects() {
        val enabled = GlassPrefs.enabled(context)
        val intensity = GlassPrefs.intensity(context)
        lens.alpha = SizSettings.glassAlpha(intensity, isDock)
        lens.blurAmount = SizSettings.glassBlur(intensity, isDock)
        lens.glassTint = SizSettings.glassTint(intensity, isDock)
        lens.enableDynamicBackground = enabled
        lens.visibility = if (enabled) VISIBLE else GONE
        background = if (enabled) null else solid
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val content = getChildAt(1)
        content.measure(widthMeasureSpec, heightMeasureSpec)
        setMeasuredDimension(content.measuredWidth, content.measuredHeight)
        if (lens.visibility == GONE) return
        lens.measure(
            MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY),
        )
    }
}
