package com.seekit.siz

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import java.util.Locale

enum class MediaControl { PLAY, PAUSE, PLAY_PAUSE, NEXT, PREVIOUS, STOP }
enum class VolumeControl { UP, DOWN, MUTE, UNMUTE }

sealed interface DirectAction {
    data class PlayMedia(val query: String, val app: String? = null) : DirectAction
    data class Search(val query: String, val app: String? = null) : DirectAction
    data class Navigate(val destination: String) : DirectAction
    data class Dial(val number: String) : DirectAction
    data class Sms(val number: String, val message: String) : DirectAction
    data class WhatsApp(val number: String, val message: String) : DirectAction
    data class Telegram(val username: String, val message: String = "") : DirectAction
    data class InstagramProfile(val username: String) : DirectAction
    data class Email(val address: String, val subject: String = "", val body: String = "") : DirectAction
    data class SetAlarm(val hour: Int, val minute: Int, val label: String = "") : DirectAction
    data class SetTimer(val seconds: Int, val label: String = "") : DirectAction
    data class OpenUrl(val url: String) : DirectAction
    data class Camera(val video: Boolean = false) : DirectAction
    data class OpenSettings(val panel: String = "settings") : DirectAction
    data class ControlMedia(val control: MediaControl) : DirectAction
    data class AdjustVolume(val control: VolumeControl) : DirectAction
    data class Audio(val command: AudioCommand) : DirectAction
    data class CalendarEvent(val title: String) : DirectAction
    data class ShareText(val text: String) : DirectAction
    data class PlayStoreSearch(val query: String) : DirectAction
}

data class AppIntentProfile(
    val id: String,
    val displayName: String,
    val packageNames: List<String>,
    val webHost: String? = null,
    val searchUriTemplate: String? = null,
    val aliases: List<String> = emptyList(),
)

object AppIntentRegistry {
    val profiles = listOf(
        AppIntentProfile("bitchord", "BitChord", listOf("com.music.bitchord"), aliases = listOf("bit chord")),
        AppIntentProfile("spotify", "Spotify", listOf("com.spotify.music"), "open.spotify.com", "spotify:search:{query}"),
        AppIntentProfile("youtube", "YouTube", listOf("com.google.android.youtube"), "www.youtube.com", "https://www.youtube.com/results?search_query={query}"),
        AppIntentProfile("youtube music", "YouTube Music", listOf("com.google.android.apps.youtube.music"), "music.youtube.com", "https://music.youtube.com/search?q={query}", aliases = listOf("yt music")),
        AppIntentProfile("maps", "Google Maps", listOf("com.google.android.apps.maps"), "www.google.com", "geo:0,0?q={query}"),
        AppIntentProfile("whatsapp", "WhatsApp", listOf("com.whatsapp", "com.whatsapp.w4b"), "wa.me"),
        AppIntentProfile("telegram", "Telegram", listOf("org.telegram.messenger", "org.thunderdog.challegram"), "t.me"),
        AppIntentProfile("instagram", "Instagram", listOf("com.instagram.android"), "www.instagram.com"),
        AppIntentProfile("gmail", "Gmail", listOf("com.google.android.gm"), "mail.google.com"),
        AppIntentProfile("chrome", "Chrome", listOf("com.android.chrome"), null),
        AppIntentProfile("netflix", "Netflix", listOf("com.netflix.mediaclient"), "www.netflix.com"),
        AppIntentProfile("prime video", "Prime Video", listOf("com.amazon.avod.thirdpartyclient"), "www.primevideo.com"),
        AppIntentProfile("amazon", "Amazon", listOf("in.amazon.mShop.android.shopping", "com.amazon.mShop.android.shopping"), "www.amazon.in", "https://www.amazon.in/s?k={query}"),
        AppIntentProfile("flipkart", "Flipkart", listOf("com.flipkart.android"), "www.flipkart.com", "https://www.flipkart.com/search?q={query}"),
        AppIntentProfile("zomato", "Zomato", listOf("com.application.zomato"), "www.zomato.com"),
        AppIntentProfile("swiggy", "Swiggy", listOf("in.swiggy.android"), "www.swiggy.com"),
        AppIntentProfile("x", "X", listOf("com.twitter.android"), "x.com", "https://x.com/search?q={query}", listOf("twitter")),
        AppIntentProfile("facebook", "Facebook", listOf("com.facebook.katana"), "www.facebook.com"),
        AppIntentProfile("messenger", "Messenger", listOf("com.facebook.orca"), "www.messenger.com"),
        AppIntentProfile("snapchat", "Snapchat", listOf("com.snapchat.android"), "www.snapchat.com"),
        AppIntentProfile("paytm", "Paytm", listOf("net.one97.paytm"), "paytm.com"),
        AppIntentProfile("phonepe", "PhonePe", listOf("com.phonepe.app"), "www.phonepe.com"),
        AppIntentProfile("gpay", "Google Pay", listOf("com.google.android.apps.nbu.paisa.user"), "pay.google.com"),
        AppIntentProfile("play store", "Google Play", listOf("com.android.vending"), "play.google.com", "market://search?q={query}", listOf("google play store")),
        AppIntentProfile("linkedin", "LinkedIn", listOf("com.linkedin.android"), "www.linkedin.com", "https://www.linkedin.com/search/results/all/?keywords={query}"),
        AppIntentProfile("reddit", "Reddit", listOf("com.reddit.frontpage"), "www.reddit.com", "https://www.reddit.com/search/?q={query}"),
        AppIntentProfile("discord", "Discord", listOf("com.discord"), "discord.com"),
        AppIntentProfile("drive", "Google Drive", listOf("com.google.android.apps.docs"), "drive.google.com"),
        AppIntentProfile("photos", "Google Photos", listOf("com.google.android.apps.photos"), "photos.google.com"),
        AppIntentProfile("keep", "Google Keep", listOf("com.google.android.keep"), "keep.google.com"),
        AppIntentProfile("calendar", "Google Calendar", listOf("com.google.android.calendar"), "calendar.google.com"),
        AppIntentProfile("slides", "Google Slides", listOf("com.google.android.apps.docs.editors.slides"), aliases = listOf("google slides")),
        AppIntentProfile("docs", "Google Docs", listOf("com.google.android.apps.docs.editors.docs"), aliases = listOf("google docs")),
        AppIntentProfile("sheets", "Google Sheets", listOf("com.google.android.apps.docs.editors.sheets"), aliases = listOf("google sheets")),
        AppIntentProfile("uber", "Uber", listOf("com.ubercab"), "www.uber.com"),
        AppIntentProfile("ola", "Ola", listOf("com.olacabs.customer"), "www.olacabs.com"),
        AppIntentProfile("rapido", "Rapido", listOf("com.rapido.passenger"), "www.rapido.bike"),
    )

    fun find(name: String?): AppIntentProfile? {
        val normalized = normalize(name)
        return profiles.firstOrNull {
            normalized == it.id || normalized == it.displayName.lowercase(Locale.getDefault()) ||
                it.aliases.any { alias -> normalized == alias.lowercase(Locale.getDefault()) }
        }
    }

    // Longest names first so "youtube music" beats "youtube"; sorted once.
    private val byLongestName = profiles.sortedByDescending {
        maxOf(it.id.length, it.displayName.length)
    }

    fun findMentioned(text: String): AppIntentProfile? {
        val normalized = normalize(text)
        return byLongestName.firstOrNull {
            containsPhrase(normalized, it.id) ||
                containsPhrase(normalized, it.displayName.lowercase(Locale.getDefault())) ||
                it.aliases.any { alias -> containsPhrase(normalized, alias.lowercase(Locale.getDefault())) }
        }
    }

    private fun normalize(value: String?): String = value
        ?.lowercase(Locale.getDefault())
        ?.trim()
        ?.removeSuffix(" app")
        ?.trim()
        .orEmpty()

    // Word-boundary phrase check without compiling a Regex per profile.
    private fun containsPhrase(text: String, phrase: String): Boolean {
        if (phrase.isEmpty()) return false
        var from = 0
        while (true) {
            val at = text.indexOf(phrase, from)
            if (at < 0) return false
            val beforeOk = at == 0 || (text[at - 1] !in 'a'..'z' && text[at - 1] !in '0'..'9')
            val end = at + phrase.length
            val afterOk = end == text.length || (text[end] !in 'a'..'z' && text[end] !in '0'..'9')
            if (beforeOk && afterOk) return true
            from = at + 1
        }
    }

    fun searchUri(profile: AppIntentProfile, query: String): Uri? = profile.searchUriTemplate
        ?.replace("{query}", Uri.encode(query))
        ?.let(Uri::parse)
}

object DirectCommandParser {
    private val SEARCH_STARTS = arrayOf("search", "find", "google", "look up", "youtube", "play")
    private val volumeUpPatterns = listOf(
        Regex("""^(?:turn|raise|increase|bump|put)\s+(?:up\s+)?(?:the\s+)?(?:media\s+|music\s+)?volume(?:\s+up)?$"""),
        Regex("""^(?:turn|put|bring|bump)\s+up\s+(?:the\s+)?(?:media\s+|music\s+)?volume$"""),
        Regex("""^make\s+(?:it|the\s+music|the\s+sound)\s+louder$"""),
    )
    private val volumeDownPatterns = listOf(
        Regex("""^(?:turn|lower|decrease|reduce|put)\s+(?:down\s+)?(?:the\s+)?(?:media\s+|music\s+)?volume(?:\s+down)?$"""),
        Regex("""^(?:turn|put|bring)\s+down\s+(?:the\s+)?(?:media\s+|music\s+)?volume$"""),
        Regex("""^make\s+(?:it|the\s+music|the\s+sound)\s+quieter$"""),
    )
    // Compiled once: parse() runs per utterance; Regex(String) recompiles.
    private val playPattern = Regex("""^(?:play|listen to)\s+(.+?)(?:\s+(?:on|in)\s+(youtube music|yt music|youtube|spotify|bit ?chord))?$""", RegexOption.IGNORE_CASE)
    private val youtubePattern = Regex("""^(?:youtube|search youtube for|find on youtube)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val playStoreForPattern = Regex("""^(?:search|find)\s+(?:the\s+)?(?:google\s+)?play store\s+for\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val findOnPlayStorePattern = Regex("""^find\s+(.+)\s+on\s+(?:the\s+)?(?:google\s+)?play store$""", RegexOption.IGNORE_CASE)
    private val webSearchPattern = Regex("""^(?:search|look up)\s+(?:the\s+)?web\s+(?:for\s+)?(.+)$""", RegexOption.IGNORE_CASE)
    private val googlePattern = Regex("""^google\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val searchForPattern = Regex("""^(?:search|find)\s+(.+?)\s+for\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val openAndPlayPattern = Regex("^(?:open|launch)\\s+(.+?)\\s+and\\s+(?:play|listen to)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val openAndSearchPattern = Regex("^(?:open|launch)\\s+(.+?)\\s+and\\s+(?:search(?: for)?|find)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val searchPattern = Regex("^(?:search(?: for)?|find)\\s+(.+?)(?:\\s+(?:on|in)\\s+([a-z0-9 ]+))?$", RegexOption.IGNORE_CASE)
    private val navigatePattern = Regex("^(?:navigate|directions|take me|drive|go)\\s+to\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val dialPattern = Regex("^(?:call|dial)\\s+([+0-9][0-9 ()-]{5,})$", RegexOption.IGNORE_CASE)
    private val smsPattern = Regex("^(?:text|sms)\\s+([+0-9][0-9 ()-]{5,})\\s+(?:saying|that|message)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val whatsAppPattern = Regex("^(?:whatsapp|message on whatsapp)\\s+([+0-9][0-9 ()-]{5,})\\s+(?:saying|that|message)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val telegramPattern = Regex("^(?:open|message)\\s+(?:telegram\\s+)?@?([a-z0-9_]{5,})\\s*(?:saying\\s+(.+))?$", RegexOption.IGNORE_CASE)
    private val instagramPattern = Regex("^(?:open|show)\\s+(?:instagram\\s+)?@([a-z0-9._]+)$", RegexOption.IGNORE_CASE)
    private val emailPattern = Regex("^(?:email|mail)\\s+([a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,})(?:\\s+(?:about|subject)\\s+(.+))?$", RegexOption.IGNORE_CASE)
    private val meridiemPattern = Regex("""([ap])\.m$""", RegexOption.IGNORE_CASE)
    private val calendarPattern = Regex("""^(?:add|create|schedule)\s+(.+?)\s+(?:to|in|on)\s+(?:my\s+)?calendar$""", RegexOption.IGNORE_CASE)
    private val sharePattern = Regex("""^share(?:\s+(?:the\s+)?text)?\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val urlPattern = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val timerPattern = Regex("^(?:set|start)\\s+(?:a\\s+)?timer\\s+(?:for\\s+)?(\\d+)\\s*(seconds?|minutes?|hours?)(?:\\s+(?:called|named)\\s+(.+))?$", RegexOption.IGNORE_CASE)
    private val alarmPattern = Regex("^set\\s+(?:an\\s+)?alarm\\s+(?:for\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?(?:\\s+(?:called|named)\\s+(.+))?$", RegexOption.IGNORE_CASE)
    private val nonNumberPattern = Regex("[^+0-9]")

    fun parse(raw: String): DirectAction? {
        val text = CommandText.normalize(raw)
        val lower = text.lowercase(Locale.getDefault())
        // Routing guard: search/play with additional context (copy link,
        // send, share, then...) is a chain for the planner/direct-action
        // registry. Plain search stays a quick direct action below.
        val searchLike = SEARCH_STARTS.any { lower.startsWith(it) }
        if (searchLike && ChainRouting.hasAdditionalContext(lower)) return null

        when (lower) {
            "play music", "resume music", "resume playback" -> return DirectAction.ControlMedia(MediaControl.PLAY)
            "pause", "pause music", "pause playback" -> return DirectAction.ControlMedia(MediaControl.PAUSE)
            "play pause", "toggle playback" -> return DirectAction.ControlMedia(MediaControl.PLAY_PAUSE)
            "next", "next song", "next track", "skip song", "skip track" -> return DirectAction.ControlMedia(MediaControl.NEXT)
            "previous", "previous song", "previous track", "go back a song" -> return DirectAction.ControlMedia(MediaControl.PREVIOUS)
            "stop music", "stop playback" -> return DirectAction.ControlMedia(MediaControl.STOP)
            "volume up", "increase volume", "turn volume up" -> return DirectAction.AdjustVolume(VolumeControl.UP)
            "volume down", "decrease volume", "turn volume down" -> return DirectAction.AdjustVolume(VolumeControl.DOWN)
            "mute", "mute volume", "mute audio" -> return DirectAction.AdjustVolume(VolumeControl.MUTE)
            "unmute", "unmute volume", "unmute audio" -> return DirectAction.AdjustVolume(VolumeControl.UNMUTE)
        }
        playPattern
            .matchEntire(text)?.let { match ->
                return DirectAction.PlayMedia(match.groupValues[1].trim(), match.groupValues[2].ifBlank { null })
            }
        if (lower == "open battery saver") return DirectAction.OpenSettings("battery")
        youtubePattern
            .matchEntire(text)?.let { return DirectAction.Search(it.groupValues[1], "youtube") }
        AudioCommandParser.parse(text)?.let { return DirectAction.Audio(it) }
        // Route natural audio commands locally before the Jev classifier can
        // mistake them for a request to open Android Quick Settings.
        val volumeUtterance = lower.trimEnd('.', '!', '?').removeSuffix(" please").trim()
        if (volumeUpPatterns.any { it.matches(volumeUtterance) }) return DirectAction.AdjustVolume(VolumeControl.UP)
        if (volumeDownPatterns.any { it.matches(volumeUtterance) }) return DirectAction.AdjustVolume(VolumeControl.DOWN)
        playStoreForPattern
            .find(text)?.groupValues?.get(1)?.trim()?.let { return DirectAction.PlayStoreSearch(it) }
        findOnPlayStorePattern
            .find(text)?.groupValues?.get(1)?.trim()?.let { return DirectAction.PlayStoreSearch(it) }
        webSearchPattern
            .find(text)?.groupValues?.get(1)?.trim()?.let { return DirectAction.Search(it) }
        googlePattern
            .find(text)?.groupValues?.get(1)?.trim()?.let { return DirectAction.Search(it) }
        searchForPattern
            .find(text)?.let { match ->
                val provider = match.groupValues[1].trim()
                if (AppIntentRegistry.find(provider) != null) {
                    return DirectAction.Search(match.groupValues[2].trim(), provider)
                }
            }

        openAndPlayPattern
            .find(text)?.let { match ->
                return DirectAction.PlayMedia(match.groupValues[2].trim(), match.groupValues[1].trim())
            }
        openAndSearchPattern
            .find(text)?.let { match ->
                return DirectAction.Search(match.groupValues[2].trim(), match.groupValues[1].trim())
            }
        searchPattern
            .find(text)?.let { match ->
                return DirectAction.Search(match.groupValues[1].trim(), match.groupValues[2].trim().takeIf { it.isNotBlank() })
            }
        navigatePattern
            .find(text)?.groupValues?.get(1)?.trim()?.let { return DirectAction.Navigate(it) }
        dialPattern
            .find(text)?.groupValues?.get(1)?.let { return DirectAction.Dial(cleanNumber(it)) }
        smsPattern
            .find(text)?.let { return DirectAction.Sms(cleanNumber(it.groupValues[1]), it.groupValues[2].trim()) }
        whatsAppPattern
            .find(text)?.let { return DirectAction.WhatsApp(cleanNumber(it.groupValues[1]), it.groupValues[2].trim()) }
        telegramPattern
            .find(text)?.takeIf { lower.contains("telegram") }?.let {
                return DirectAction.Telegram(it.groupValues[1], it.groupValues.getOrElse(2) { "" }.trim())
            }
        instagramPattern
            .find(text)?.let { return DirectAction.InstagramProfile(it.groupValues[1]) }
        emailPattern
            .find(text)?.let { return DirectAction.Email(it.groupValues[1], it.groupValues.getOrElse(2) { "" }.trim()) }
        val clockText = text.trimEnd('.', '!', '?').replace(meridiemPattern, "$1m")
        parseTimer(clockText)?.let { return it }
        parseAlarm(clockText)?.let { return it }
        calendarPattern
            .find(text)?.groupValues?.get(1)?.trim()?.let { return DirectAction.CalendarEvent(it) }
        sharePattern
            .find(text)?.groupValues?.get(1)?.trim()?.let { return DirectAction.ShareText(it) }
        if (lower in setOf("open camera", "take a photo", "take photo")) return DirectAction.Camera(false)
        if (lower in setOf("record a video", "open video camera")) return DirectAction.Camera(true)
        if (lower.startsWith("open settings")) return DirectAction.OpenSettings(lower.removePrefix("open settings").trim())
        urlPattern.find(text)?.value?.let { return DirectAction.OpenUrl(it) }
        return null
    }

    private fun parseTimer(text: String): DirectAction.SetTimer? {
        val match = timerPattern
            .find(text) ?: return null
        val amount = match.groupValues[1].toLongOrNull() ?: return null
        if (amount !in 1..Int.MAX_VALUE.toLong()) return null
        val seconds = when {
            match.groupValues[2].startsWith("hour", true) -> amount * 3_600
            match.groupValues[2].startsWith("minute", true) -> amount * 60
            else -> amount
        }
        if (seconds !in 1..Int.MAX_VALUE.toLong()) return null
        return DirectAction.SetTimer(seconds.toInt(), match.groupValues.getOrElse(3) { "" }.trim())
    }

    private fun parseAlarm(text: String): DirectAction.SetAlarm? {
        val match = alarmPattern
            .find(text) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        if (match.groupValues[3].isNotBlank() && hour !in 1..12) return null
        when (match.groupValues[3].lowercase()) {
            "pm" -> if (hour < 12) hour += 12
            "am" -> if (hour == 12) hour = 0
        }
        if (hour !in 0..23 || minute !in 0..59) return null
        return DirectAction.SetAlarm(hour, minute, match.groupValues.getOrElse(4) { "" }.trim())
    }

    private fun cleanNumber(value: String): String = value.replace(nonNumberPattern, "")
}

sealed interface DirectActionResult {
    data class Launched(
        val description: String,
        val verifyWithAgent: Boolean,
        val expectedPackage: String? = null,
    ) : DirectActionResult
    /**
     * @param mayShowResults the launch was a search/results hand-off, so if no
     *   audio starts, tapping the first safe matching result is appropriate.
     *   False for exact-video/control launches where a tap could hit a
     *   related item instead.
     */
    data class MediaLaunch(
        val query: String,
        val launched: Boolean,
        val player: String?,
        val mayShowResults: Boolean = false,
    ) : DirectActionResult
    data class Unsupported(val reason: String) : DirectActionResult
}

class IntentActionRouter(private val context: Context) {
    /** Last audio attempt, kept so a silent refusal is visible instead of looking like success. */
    var audioTrace: String = ""
        private set

    internal fun playYouTubeVideo(video: YouTubeVideo): DirectActionResult {
        if (!YouTubeSearch.videoId.matches(video.videoId)) {
            return DirectActionResult.Unsupported("YouTube returned an invalid video ID")
        }
        val watchUrl = Uri.parse("https://www.youtube.com/watch?v=${Uri.encode(video.videoId)}")
        return firstLaunch(
            "Opening ${video.title} in YouTube",
            true,
            "com.google.android.youtube",
            Intent(Intent.ACTION_VIEW, watchUrl).setPackage("com.google.android.youtube"),
        )
    }

    fun execute(action: DirectAction): DirectActionResult = when (action) {
        is DirectAction.PlayMedia -> playMedia(action)
        is DirectAction.Search -> search(action)
        is DirectAction.Navigate -> firstLaunch(
            "Starting navigation to ${action.destination}", false, "com.google.android.apps.maps",
            Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${Uri.encode(action.destination)}")).setPackage("com.google.android.apps.maps"),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${Uri.encode(action.destination)}")),
        )
        is DirectAction.Dial -> firstLaunch(
            "Opening the dialler", false, null,
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(action.number)}")),
        )
        is DirectAction.Sms -> firstLaunch(
            "Preparing your message", false, null,
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(action.number)}")).putExtra("sms_body", action.message),
        )
        is DirectAction.WhatsApp -> {
            val digits = action.number.removePrefix("+")
            firstLaunch(
                "Opening WhatsApp message", false, "com.whatsapp",
                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits?text=${Uri.encode(action.message)}")).setPackage("com.whatsapp"),
                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits?text=${Uri.encode(action.message)}")),
            )
        }
        is DirectAction.Telegram -> firstLaunch(
            "Opening Telegram", action.message.isNotBlank(), "org.telegram.messenger",
            Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=${Uri.encode(action.username)}")).setPackage("org.telegram.messenger"),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/${Uri.encode(action.username)}")),
        )
        is DirectAction.InstagramProfile -> firstLaunch(
            "Opening @${action.username}", false, "com.instagram.android",
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/${Uri.encode(action.username)}/")).setPackage("com.instagram.android"),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/${Uri.encode(action.username)}/")),
        )
        is DirectAction.Email -> firstLaunch(
            "Preparing your email", false, "com.google.android.gm",
            Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(action.address)}")).apply {
                putExtra(Intent.EXTRA_SUBJECT, action.subject)
                putExtra(Intent.EXTRA_TEXT, action.body)
            },
        )
        is DirectAction.SetAlarm -> firstLaunch(
            "Setting alarm for ${"%02d:%02d".format(action.hour, action.minute)}", false, null,
            Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, action.hour)
                putExtra(AlarmClock.EXTRA_MINUTES, action.minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, action.label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            },
        )
        is DirectAction.SetTimer -> firstLaunch(
            "Starting the timer", false, null,
            Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, action.seconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, action.label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            },
        )
        is DirectAction.OpenUrl -> firstLaunch("Opening the link", false, null, Intent(Intent.ACTION_VIEW, Uri.parse(action.url)))
        is DirectAction.Camera -> firstLaunch(
            if (action.video) "Opening video camera" else "Opening camera", false, null,
            Intent(if (action.video) MediaStore.ACTION_VIDEO_CAPTURE else MediaStore.ACTION_IMAGE_CAPTURE),
        )
        is DirectAction.OpenSettings -> firstLaunch(
            "Opening settings", false, "com.android.settings",
            *settingsActions(action.panel).map { Intent(it) }.toTypedArray(),
        )
        is DirectAction.ControlMedia -> controlMedia(action.control)
        is DirectAction.AdjustVolume -> adjustVolume(action.control)
        is DirectAction.Audio -> audio(action.command)
        is DirectAction.CalendarEvent -> firstLaunch(
            "Opening a calendar event for review", false, null,
            Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI).apply {
                putExtra(CalendarContract.Events.TITLE, action.title)
            },
        )
        is DirectAction.ShareText -> {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, action.text)
            }
            firstLaunch(
                "Opening the share sheet", false, null,
                Intent.createChooser(sendIntent, "Share with"),
            )
        }
        is DirectAction.PlayStoreSearch -> playStoreSearch(action.query)
    }

    internal fun playMedia(action: DirectAction.PlayMedia, namedPackage: String? = null): DirectActionResult.MediaLaunch {
        val defaultPlayer = if (action.app == null && namedPackage == null) MusicPrefs.defaultPlayer(context) else null
        val profile = AppIntentRegistry.find(action.app) ?: defaultPlayer?.let { player ->
            AppIntentRegistry.profiles.firstOrNull { player.packageName in it.packageNames }
        }
        val baseIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(SearchManager.QUERY, action.query)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio")
        }
        val targetPackage = namedPackage ?: defaultPlayer?.packageName ?: profile?.packageNames?.firstOrNull()
            ?: resolveMediaHandler(baseIntent)
            ?: return DirectActionResult.MediaLaunch(action.query, false, action.app)
        baseIntent.setPackage(targetPackage)

        val candidates = mutableListOf(baseIntent)
        if (profile != null) {
            AppIntentRegistry.searchUri(profile, action.query)?.let { searchUri ->
                candidates += Intent(Intent.ACTION_VIEW, searchUri).apply {
                    profile.packageNames.firstOrNull()?.let { pkg -> setPackage(pkg) }
                }
            }
            profile.packageNames.forEach { providerPackage ->
                context.packageManager.getLaunchIntentForPackage(providerPackage)?.let(candidates::add)
            }
        } else if (defaultPlayer != null || namedPackage != null) {
            context.packageManager.getLaunchIntentForPackage(targetPackage)?.let(candidates::add)
        }
        val player = profile?.displayName ?: MusicPrefs.playerLabel(context, targetPackage)
        val launched = firstLaunch("Opening $player", false, targetPackage, *candidates.toTypedArray())
        val didLaunch = launched is DirectActionResult.Launched
        return DirectActionResult.MediaLaunch(action.query, didLaunch, player, mayShowResults = didLaunch)
    }

    /**
     * The package that should receive a provider-less play command: a known provider when one is installed,
     * otherwise whatever the system offers, so an unrecognised player still gets the intent instead of a chooser.
     */
    private fun resolveMediaHandler(intent: Intent): String? {
        val handlers = runCatching {
            context.packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.distinct()
        }.getOrDefault(emptyList())
        if (handlers.isEmpty()) return null
        // BitChord (and any app like it) plays the match directly; Spotify and YouTube Music open a search
        // screen and wait for a tap, which is the whole slow path the user complained about.
        handlers.firstOrNull { packageName ->
            runCatching {
                val info = context.packageManager.getApplicationInfo(packageName, 0)
                val label = context.packageManager.getApplicationLabel(info).toString()
                MediaProviderPicker.isInstantPlay(packageName, label)
            }.getOrDefault(false)
        }?.let { return it }
        val known = AppIntentRegistry.profiles.filter { profile ->
            profile.packageNames.any { it in handlers } && profile.id in MediaProviderPicker.preference
        }
        val chosenId = MediaProviderPicker.pick(known.map { it.id })
        val chosen = known.firstOrNull { it.id == chosenId }
        return chosen?.packageNames?.firstOrNull { it in handlers }
            ?: context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.takeIf { it in handlers }
    }

    private fun search(action: DirectAction.Search): DirectActionResult {
        val profile = AppIntentRegistry.find(action.app)
        if (profile == null) return firstLaunch(
            "Searching for ${action.query}", false, null,
            Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, action.query),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(action.query)}")),
        )
        val uri = AppIntentRegistry.searchUri(profile, action.query)
            ?: return DirectActionResult.Unsupported("No verified search intent for ${profile.displayName}")
        return firstLaunch(
            "Searching ${profile.displayName} for ${action.query}", true, profile.packageNames.firstOrNull(),
            Intent(Intent.ACTION_VIEW, uri).apply { profile.packageNames.firstOrNull()?.let { setPackage(it) } },
            Intent(Intent.ACTION_VIEW, uri),
        )
    }

    private fun controlMedia(control: MediaControl): DirectActionResult {
        val keyCode = when (control) {
            MediaControl.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            MediaControl.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaControl.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaControl.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaControl.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            MediaControl.STOP -> KeyEvent.KEYCODE_MEDIA_STOP
        }
        val label = control.name.lowercase(Locale.getDefault()).replace('_', ' ')
        return runCatching<DirectActionResult> {
            val audio = context.getSystemService(AudioManager::class.java)
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            DirectActionResult.Launched("Sent $label to the active player", false)
        }.getOrElse { DirectActionResult.Unsupported("Android rejected the $label media command") }
    }

    private fun adjustVolume(control: VolumeControl): DirectActionResult {
        val direction = when (control) {
            VolumeControl.UP -> AudioManager.ADJUST_RAISE
            VolumeControl.DOWN -> AudioManager.ADJUST_LOWER
            VolumeControl.MUTE -> AudioManager.ADJUST_MUTE
            VolumeControl.UNMUTE -> AudioManager.ADJUST_UNMUTE
        }
        val label = control.name.lowercase(Locale.getDefault())
        return runCatching<DirectActionResult> {
            context.getSystemService(AudioManager::class.java)
                .adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            DirectActionResult.Launched("Music volume: $label", false)
        }.getOrElse { DirectActionResult.Unsupported("Android rejected the $label volume command") }
    }

    /**
     * Applies an audio command by number. Percentages are converted against the stream's own maximum, so 10%
     * means 10% of the phone's real range at whatever step resolution the device uses.
     */
    /**
     * Applies an audio command by number, then reads the stream back.
     *
     * `setStreamVolume` can return without effect — Do Not Disturb, a work profile owning audio, or a device that
     * only honours the system volume path — and the old code reported success anyway, which is exactly what the
     * user saw: the card said 75% and the slider did not move. Every branch now verifies and falls back to
     * stepped `adjustStreamVolume`, which is the route the hardware keys use.
     */
    private fun audio(command: AudioCommand): DirectActionResult {
        val audioManager = context.getSystemService(AudioManager::class.java)
            ?: return DirectActionResult.Unsupported("No audio service on this device")
        return runCatching<DirectActionResult> {
            val stream = AudioManager.STREAM_MUSIC
            val max = audioManager.getStreamMaxVolume(stream)
            when (command) {
                is AudioCommand.SetPercent -> {
                    val index = Math.round(command.percent / 100f * max).coerceIn(0, max)
                    val actual = applyIndex(audioManager, stream, index)
                    reportAudio(audioManager, stream, index, actual)
                    if (actual == index) DirectActionResult.Launched("Media volume set to ${percentOf(actual, max)}%", false)
                    else DirectActionResult.Unsupported("Volume would not move past ${percentOf(actual, max)}% — check Do Not Disturb")
                }
                is AudioCommand.StepPercent -> {
                    val current = audioManager.getStreamVolume(stream)
                    val delta = Math.round(Math.abs(command.delta) / 100f * max)
                    val target = (if (command.delta >= 0) current + delta else current - delta).coerceIn(0, max)
                    val actual = applyIndex(audioManager, stream, target)
                    reportAudio(audioManager, stream, target, actual)
                    if (actual == target) {
                        DirectActionResult.Launched("Media volume ${if (command.delta >= 0) "raised" else "lowered"} to ${percentOf(actual, max)}%", false)
                    } else {
                        DirectActionResult.Unsupported("Volume would not move past ${percentOf(actual, max)}% — check Do Not Disturb")
                    }
                }
                is AudioCommand.Mute -> {
                    audioManager.adjustStreamVolume(
                        stream,
                        if (command.muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
                        AudioManager.FLAG_SHOW_UI,
                    )
                    val muted = audioManager.isStreamMute(stream)
                    DirectActionResult.Launched(if (muted) "Media muted" else "Media unmuted", false)
                }
                is AudioCommand.Ringer -> {
                    val mode = when (command.mode) {
                        AudioCommand.RingerMode.NORMAL -> AudioManager.RINGER_MODE_NORMAL
                        AudioCommand.RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
                        AudioCommand.RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
                    }
                    runCatching { audioManager.ringerMode = mode }
                    val applied = audioManager.ringerMode
                    if (applied == mode) DirectActionResult.Launched("Ringer set to ${command.mode.name.lowercase()}", false)
                    else DirectActionResult.Unsupported("Android kept the ringer at ${ringerName(applied)} — Do Not Disturb may be on")
                }
            }
        }.getOrElse { DirectActionResult.Unsupported("Android rejected that audio change") }
    }

    /** Sets the index, verifies it, and falls back to stepped adjustments the way the volume keys do. */
    private fun applyIndex(audioManager: AudioManager, stream: Int, target: Int): Int {
        runCatching { audioManager.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI) }
        var current = audioManager.getStreamVolume(stream)
        var guard = 0
        while (current != target && guard < 40) {
            val direction = if (current < target) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            runCatching { audioManager.adjustStreamVolume(stream, direction, AudioManager.FLAG_SHOW_UI) }
            val next = audioManager.getStreamVolume(stream)
            if (next == current) break // device refuses to move any further
            current = next
            guard++
        }
        return current
    }

    private fun reportAudio(audioManager: AudioManager, stream: Int, requested: Int, actual: Int) {
        // Surfaced in the chat transcript so a silent refusal is visible instead of looking like a success.
        audioTrace = "requested=$requested actual=$actual max=${audioManager.getStreamMaxVolume(stream)}"
    }

    private fun percentOf(index: Int, max: Int): Int = if (max <= 0) 0 else Math.round(index * 100f / max)

    private fun ringerName(mode: Int): String = when (mode) {
        AudioManager.RINGER_MODE_NORMAL -> "normal"
        AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
        AudioManager.RINGER_MODE_SILENT -> "silent"
        else -> "unknown"
    }

    internal fun openInstallPage(name: String, pkg: String?): DirectActionResult {
        if (pkg == null) return playStoreSearch(name)
        return firstLaunch(
            "Review $name in Google Play", false, "com.android.vending",
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).setPackage("com.android.vending"),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")),
        )
    }

    private fun playStoreSearch(query: String): DirectActionResult = firstLaunch(
        "Searching Google Play for $query", false, "com.android.vending",
        Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${Uri.encode(query)}")).setPackage("com.android.vending"),
        Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=${Uri.encode(query)}&c=apps")),
    )

    private fun firstLaunch(
        description: String,
        verifyWithAgent: Boolean,
        expectedPackage: String?,
        vararg candidates: Intent,
    ): DirectActionResult {
        candidates.forEach { intent ->
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return DirectActionResult.Launched(description, verifyWithAgent, expectedPackage)
            } catch (_: ActivityNotFoundException) {
                // Try the next verified route.
            } catch (_: SecurityException) {
                // Protected or no longer exported; use the next route.
            }
        }
        return DirectActionResult.Unsupported("No installed app accepted the direct intent")
    }

    private fun settingsActions(panel: String): List<String> = when {
        panel.contains("wifi", true) -> listOf(Settings.ACTION_WIFI_SETTINGS)
        panel.contains("bluetooth", true) -> listOf(Settings.ACTION_BLUETOOTH_SETTINGS)
        panel.contains("display", true) -> listOf(Settings.ACTION_DISPLAY_SETTINGS)
        panel.contains("sound", true) -> listOf(Settings.ACTION_SOUND_SETTINGS)
        panel.contains("notification", true) -> listOf(
            Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS,
            Settings.ACTION_SETTINGS,
        )
        panel.contains("battery", true) -> listOf(Settings.ACTION_BATTERY_SAVER_SETTINGS)
        else -> listOf(Settings.ACTION_SETTINGS)
    }
}
