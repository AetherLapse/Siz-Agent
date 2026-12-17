package com.seekit.siz

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView

/** Measure the content first so the lens always gets exact bounds, even after expansion. */
internal class AppGlass(context: Context, content: View, radius: Int = 22) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val lens = LiquidGlassView(context).apply {
        material = GlassMaterial.REGULAR
        cornerRadius = radius * density
        glassTint = 0x22FFFFFF
        enableAdaptiveTint = false
        enableDynamicBackground = true
        enablePressEffect = false
        enableEdgeHighlight = true
        enableSensorHighlight = false
        dispersionStrength = .04f
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        addView(lens, LayoutParams(0, 0))
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        updateRefraction(GlassPrefs.sdfEnabled(context))
    }

    fun updateRefraction(enabled: Boolean) {
        lens.refractionHeight = if (enabled) 14 * density else 0f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val content = getChildAt(1)
        content.measure(widthMeasureSpec, heightMeasureSpec)
        setMeasuredDimension(content.measuredWidth, content.measuredHeight)
        lens.measure(
            MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY),
        )
    }
}
