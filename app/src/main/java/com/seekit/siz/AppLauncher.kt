package com.seekit.siz

import android.content.Context
import android.content.Intent
import java.util.Locale

class AppLauncher(private val context: Context) {
    private data class InstalledApp(val label: String, val packageName: String)
    private val systemAliases = mapOf(
        "camera" to "com.android.camera",
        "settings" to "com.android.settings"
    )
    @Volatile private var installedCache: List<InstalledApp>? = null
    @Volatile private var cacheTime = 0L

    private fun installedApps(): List<InstalledApp> {
        val now = android.os.SystemClock.elapsedRealtime()
        installedCache?.takeIf { now - cacheTime < 30 * 60_000L }?.let { return it }
        val pm = context.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { InstalledApp(it.loadLabel(pm).toString().lowercase(Locale.getDefault()), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
            .also { installedCache = it; cacheTime = now }
    }

    fun launchFromTranscript(transcript: String): String? {
        val normalized = transcript.lowercase(Locale.getDefault())
        val requested = Regex("(?:open|launch|start)\\s+([a-z0-9 ._-]+)").find(normalized)
            ?.groupValues?.getOrNull(1)?.trim() ?: return null
        launchRegistered(AppIntentRegistry.find(requested))?.let { return it }
        val packageName = systemAliases.entries.firstOrNull { requested.startsWith(it.key) }?.value
            ?: installedApps().firstOrNull { requested.startsWith(it.label) || it.label.startsWith(requested) }?.packageName
        return packageName?.let { launchPackage(it) }
    }

    fun launchMentionedApp(transcript: String): String? {
        val normalized = transcript.lowercase(Locale.getDefault())
        launchRegistered(AppIntentRegistry.findMentioned(normalized))?.let { return it }
        val packageName = systemAliases.entries.firstOrNull { normalized.contains(it.key) }?.value
            ?: installedApps().firstOrNull { normalized.contains(it.label) }?.packageName
        return packageName?.let { launchPackage(it) }
    }

    private fun launchRegistered(profile: AppIntentProfile?): String? {
        profile ?: return null
        profile.packageNames.forEach { packageName ->
            launchPackage(packageName)?.let { return it }
        }
        return null
    }

    private fun launchPackage(packageName: String): String? {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return null
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return packageName
    }
}
