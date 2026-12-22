package com.seekit.siz

import android.content.Context
import android.os.Build

object GlassPrefs {
    private const val ENABLED = "glass_enabled"
    private fun preferences(context: Context) = context.getSharedPreferences("siz_glass", Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = preferences(context).getBoolean(ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean(ENABLED, enabled).apply()
    }

    fun supportsWallpaperBlur(wallpaperAvailable: Boolean): Boolean =
        shouldApplyLiveBlur(true, Build.VERSION.SDK_INT, wallpaperAvailable)

    fun shouldApplyLiveBlur(prefEnabled: Boolean, apiLevel: Int, backdropAvailable: Boolean): Boolean =
        prefEnabled && apiLevel >= 31 && backdropAvailable
}
