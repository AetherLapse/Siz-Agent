package com.seekit.siz

import android.content.Context
import android.os.Build

object GlassPrefs {
    internal const val SDF_ENABLED = "sdf_enabled"
    internal const val LIVE_BLUR_ENABLED = "live_blur_enabled"

    internal fun preferences(context: Context) = context.getSharedPreferences("siz_glass", Context.MODE_PRIVATE)

    fun sdfEnabled(context: Context): Boolean = preferences(context).getBoolean(SDF_ENABLED, true)

    fun setSdfEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(SDF_ENABLED, enabled).apply()
    }

    fun liveBlurEnabled(context: Context): Boolean = preferences(context).getBoolean(LIVE_BLUR_ENABLED, true)

    fun setLiveBlurEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(LIVE_BLUR_ENABLED, enabled).apply()
    }

    fun supportsWallpaperBlur(wallpaperAvailable: Boolean): Boolean =
        shouldApplyLiveBlur(true, Build.VERSION.SDK_INT, wallpaperAvailable)

    fun shouldApplyLiveBlur(prefEnabled: Boolean, apiLevel: Int, backdropAvailable: Boolean): Boolean =
        prefEnabled && apiLevel >= 31 && backdropAvailable
}
