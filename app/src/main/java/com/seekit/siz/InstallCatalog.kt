package com.seekit.siz

import java.util.Locale

/**
 * Exact Play Store targets for well-known apps, so "install slides" opens the
 * real Google Slides listing (com.google.android.apps.docs.editors.slides)
 * instead of a search page where a sponsored lookalike ("slice") sits first.
 * Unknown names still fall back to Play search, with a sponsored-result
 * warning. Publisher is shown before Install so the user can verify it.
 */
internal object InstallCatalog {

    data class Target(val displayName: String, val packageName: String, val publisher: String)

    private val targets: Map<String, Target> = listOf(
        Target("Google Slides", "com.google.android.apps.docs.editors.slides", "Google LLC"),
        Target("Google Docs", "com.google.android.apps.docs.editors.docs", "Google LLC"),
        Target("Google Sheets", "com.google.android.apps.docs.editors.sheets", "Google LLC"),
        Target("Google Meet", "com.google.android.apps.tachyon", "Google LLC"),
        Target("Google Drive", "com.google.android.apps.docs", "Google LLC"),
        Target("Google Photos", "com.google.android.apps.photos", "Google LLC"),
        Target("Google Keep", "com.google.android.keep", "Google LLC"),
        Target("Google Calendar", "com.google.android.calendar", "Google LLC"),
        Target("Gmail", "com.google.android.gm", "Google LLC"),
        Target("Google Maps", "com.google.android.apps.maps", "Google LLC"),
        Target("YouTube", "com.google.android.youtube", "Google LLC"),
        Target("Telegram", "org.telegram.messenger", "Telegram FZ-LLC"),
        Target("WhatsApp", "com.whatsapp", "WhatsApp LLC"),
        Target("Instagram", "com.instagram.android", "Instagram"),
        Target("Spotify", "com.spotify.music", "Spotify AB"),
        Target("Discord", "com.discord", "Discord Inc."),
        Target("Zoom", "us.zoom.videomeetings", "Zoom Video Communications, Inc."),
        Target("Notion", "notion.id", "Notion Labs, Inc."),
        Target("Netflix", "com.netflix.mediaclient", "Netflix, Inc."),
        Target("LinkedIn", "com.linkedin.android", "LinkedIn Corporation"),
        Target("Reddit", "com.reddit.frontpage", "reddit Inc."),
        Target("Snapchat", "com.snapchat.android", "Snap Inc"),
        Target("X", "com.twitter.android", "X Corp."),
        Target("Facebook", "com.facebook.katana", "Meta Platforms, Inc."),
        Target("Messenger", "com.facebook.orca", "Meta Platforms, Inc."),
        Target("Chrome", "com.android.chrome", "Google LLC"),
        Target("Paytm", "net.one97.paytm", "Paytm"),
        Target("PhonePe", "com.phonepe.app", "PhonePe"),
        Target("Google Pay", "com.google.android.apps.nbu.paisa.user", "Google LLC"),
        Target("Uber", "com.ubercab", "Uber Technologies, Inc."),
        Target("Zomato", "com.application.zomato", "Zomato"),
        Target("Swiggy", "in.swiggy.android", "Swiggy"),
        Target("Amazon", "in.amazon.mShop.android.shopping", "Amazon Mobile LLC"),
        Target("Flipkart", "com.flipkart.android", "Flipkart"),
    ).flatMap { target ->
        // "slides", "google slides" and "slides app" all resolve to the same listing.
        val full = normalize(target.displayName)
        val short = full.removePrefix("google ")
        listOf(full to target, short to target)
    }.toMap()

    private fun normalize(name: String): String = name.lowercase(Locale.ROOT)
        .trim().removeSuffix(" app").trim().replace(Regex("""\s+"""), " ")

    fun find(name: String): Target? = targets[normalize(name)]

    /** Detail line shown on the result card; always names the publisher to verify. */
    fun detail(target: Target): String =
        "Exact listing: ${target.displayName} by ${target.publisher}. " +
            "Check the publisher matches before you tap Install."

    const val SEARCH_DETAIL: String =
        "Search results can put sponsored lookalikes first. " +
            "Check the app name and publisher carefully before you tap Install."
}
