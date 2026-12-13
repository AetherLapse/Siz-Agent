package com.seekit.siz

import android.content.Context
import android.os.Build
import android.view.WindowManager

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

    fun liveBlurSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return runCatching {
            context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
        }.getOrDefault(false)
    }

    fun shouldApplyLiveBlur(prefEnabled: Boolean, apiLevel: Int, crossWindowBlurEnabled: Boolean): Boolean =
        prefEnabled && apiLevel >= 31 && crossWindowBlurEnabled
}
