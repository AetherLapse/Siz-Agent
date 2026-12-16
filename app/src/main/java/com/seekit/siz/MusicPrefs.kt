package com.seekit.siz

import android.content.Context
import android.content.pm.PackageManager

internal object MusicPrefs {
    data class Player(val packageName: String, val label: String)

    const val ASK_EVERY_TIME = "Ask every time"
    private const val DEFAULT_PLAYER = "default_player"
    private val players = listOf(
        Player("com.music.bitchord", "BitChord"),
        Player("com.spotify.music", "Spotify"),
        Player("com.google.android.apps.youtube.music", "YouTube Music"),
        Player("com.google.android.youtube", "YouTube"),
    )

    fun installedPlayers(context: Context): List<Player> = players.filter { player ->
        try {
            context.packageManager.getApplicationInfo(player.packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun defaultPlayer(context: Context, installed: List<Player> = installedPlayers(context)): Player? {
        val packageName = preferences(context).getString(DEFAULT_PLAYER, null)
        return installed.firstOrNull { it.packageName == packageName }
    }

    fun setDefaultPlayer(context: Context, player: Player?) {
        preferences(context).edit().putString(DEFAULT_PLAYER, player?.packageName).apply()
    }

    fun knownPlayer(packageName: String): Player? = players.firstOrNull { it.packageName == packageName }

    fun playerLabel(context: Context, packageName: String): String =
        knownPlayer(packageName)?.label ?: runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)

    private fun preferences(context: Context) = context.getSharedPreferences("siz_music", Context.MODE_PRIVATE)
}
