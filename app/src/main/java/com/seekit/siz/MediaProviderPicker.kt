package com.seekit.siz

/**
 * Chooses which installed app a bare "play <song>" goes to.
 *
 * Without a choice Android shows the "Open with" chooser, because Spotify, YouTube Music and any local player all
 * claim `MEDIA_PLAY_FROM_SEARCH`. The chooser then hides the provider, so Siz's provider-screen check fails and it
 * reports a failure while the song is one tap away — the exact bug reported on a real phone.
 *
 * Policy is pure so the preference order is unit-tested; [DirectActions] supplies what is actually installed.
 */
object MediaProviderPicker {

    /**
     * Apps that answer a bare "play <song>" by playing the match straight away, instead of opening their own
     * search screen and leaving the user to tap a result. Checked by app label and package name, before the
     * generic provider order.
     */
    val instantPlayHints = listOf("bitchord")

    /** True when this handler is one of the instant-play apps. */
    fun isInstantPlay(packageName: String, label: String): Boolean {
        val pkg = packageName.lowercase()
        val name = label.lowercase()
        return instantPlayHints.any { hint -> pkg.contains(hint) || name.contains(hint) }
    }

    /** Preference order for a bare play command. Practical defaults, not permissions. */
    val preference = listOf("youtube music", "spotify", "youtube")

    /**
     * @param installed ids from [AppIntentRegistry] that are installed on this phone
     * @return the id to target, or null when nothing known is installed
     */
    fun pick(installed: List<String>): String? {
        if (installed.isEmpty()) return null
        preference.forEach { preferred -> if (preferred in installed) return preferred }
        return installed.first()
    }
}
