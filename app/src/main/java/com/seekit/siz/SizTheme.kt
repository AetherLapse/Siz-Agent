package com.seekit.siz

import android.content.Context
import android.content.res.Configuration
import kotlin.math.exp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One red/black/white glass palette for the whole product: overlay, settings
 * and chat all read colours from here, in a light and a dark variant.
 * Pure resolution logic (mode + system night -> palette, spring curve) has
 * no android.* dependency beyond Context/Configuration reads, so unit tests
 * cover it.
 */
internal object SizTheme {
    const val PREF = "themeMode"
    val labels = listOf("System", "Light", "Dark")
    const val DEFAULT_MODE = 0

    // Mobile design tokens (8-point grid, Material/WCAG touch + type rules).
    const val SPACE_XS_DP = 4
    const val SPACE_S_DP = 8
    const val SPACE_M_DP = 16
    const val SPACE_L_DP = 24
    const val SPACE_XL_DP = 32
    const val MIN_TOUCH_TARGET_DP = 48
    const val MIN_BODY_TEXT_SP = 14f
    const val MIN_CAPTION_TEXT_SP = 12f

    fun modeIndex(stored: Int): Int = stored.coerceIn(labels.indices)

    /** mode: 0 system, 1 light, 2 dark. */
    fun resolveDark(mode: Int, systemNight: Boolean): Boolean = when (modeIndex(mode)) {
        1 -> false
        2 -> true
        else -> systemNight
    }

    fun mode(context: Context): Int = modeIndex(
        context.getSharedPreferences("siz", Context.MODE_PRIVATE).getInt(PREF, DEFAULT_MODE)
    )

    fun isDark(context: Context): Boolean {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return resolveDark(mode(context), night == Configuration.UI_MODE_NIGHT_YES)
    }

    fun palette(context: Context): Palette = if (isDark(context)) DARK else LIGHT

    data class Palette(
        val dark: Boolean,
        val background: Int,
        val panel: Int,
        val panelSolid: Int,
        val input: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val accent: Int,
        val accentDeep: Int,
        val onAccent: Int,
        val bubble: Int,
        val bubbleStroke: Int,
        val ghost: Int,
        val rimTop: Int,
        val rimBottom: Int,
        val highlight: Int,
        val lip: Int,
        val divider: Int,
        val danger: Int,
    )

    val DARK = Palette(
        dark = true,
        background = 0xFF000000.toInt(),
        panel = 0xF21B1B1F.toInt(),
        panelSolid = 0xFF202024.toInt(),
        input = 0xFF26262B.toInt(),
        textPrimary = 0xFFF5F3F0.toInt(),
        textSecondary = 0xFFB8B4AE.toInt(),
        accent = 0xFFFF5147.toInt(),
        accentDeep = 0xFFD92318.toInt(),
        onAccent = 0xFFFFFFFF.toInt(),
        bubble = 0xFF3A1E22.toInt(),
        bubbleStroke = 0xFF8A2B33.toInt(),
        ghost = 0x14FFFFFF,
        rimTop = 0x47FFFFFF,
        rimBottom = 0x00FFFFFF,
        highlight = 0x20FFFFFF,
        lip = 0x38000000,
        divider = 0x22FFFFFF,
        danger = 0xFFFF8A80.toInt(),
    )

    val LIGHT = Palette(
        dark = false,
        background = 0xFFF6F4F1.toInt(),
        panel = 0xF2FFFFFF.toInt(),
        panelSolid = 0xFFFFFFFF.toInt(),
        input = 0xFFEFEBE7.toInt(),
        textPrimary = 0xFF171417.toInt(),
        textSecondary = 0xFF5C565E.toInt(),
        accent = 0xFFD92318.toInt(),
        accentDeep = 0xFFB71C12.toInt(),
        onAccent = 0xFFFFFFFF.toInt(),
        bubble = 0xFFFBE9E7.toInt(),
        bubbleStroke = 0xFFF0B8B2.toInt(),
        ghost = 0x0F000000,
        rimTop = 0x2E000000,
        rimBottom = 0x00000000,
        highlight = 0x66FFFFFF,
        lip = 0x14000000,
        divider = 0x1A000000,
        danger = 0xFFB71C12.toInt(),
    )

    /**
     * Damped-spring easing: overshoots slightly then settles, like a physical
     * spring. [t] is 0..1 progress; result starts at 0 and ends at 1.
     * Stiffness/damping tuned for a ~320ms UI spring with one soft overshoot.
     */
    fun springFraction(t: Float): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val zeta = 0.72
        val omega = 11.0
        val wd = omega * sqrt(1 - zeta * zeta)
        val x = t.toDouble()
        val value = 1 - exp(-zeta * omega * x) * (cos(wd * x) + (zeta * omega / wd) * sin(wd * x))
        return value.toFloat()
    }
}
