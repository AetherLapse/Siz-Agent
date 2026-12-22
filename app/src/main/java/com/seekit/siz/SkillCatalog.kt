package com.seekit.siz

import java.util.Locale

data class SizSkill(
    val id: String,
    val category: String,
    val title: String,
    val example: String,
    val requirement: String,
)

/** Recipes, not 100 background agents. Entries allocate once; shortlist is capped at eight. */
object SkillCatalog {
    val all: List<SizSkill> by lazy {
        buildList {
            AppIntentRegistry.profiles.forEach { app ->
                add(SizSkill("open.${app.id}", "Apps", "Open ${app.displayName}", "Open ${app.displayName}", "Installed app"))
                add(SizSkill("search.${app.id}", "App search", "Search ${app.displayName}", "Search ${app.displayName} for recipes",
                    if (app.searchUriTemplate != null) "Direct route; app/version dependent"
                    else "Planner + screen controls; provider dependent; may be unavailable"))
                add(SizSkill("info.${app.id}", "App permissions", "${app.displayName} app info", "Show app info for ${app.displayName}",
                    "Installed app; changes remain in Android Settings"))
            }
            fun recipe(id: String, group: String, title: String, example: String, requirement: String) {
                add(SizSkill(id, group, title, example, requirement))
            }
            recipe("apps.install", "Apps", "Install an app", "Install Telegram", "Review and confirm in Google Play")
            recipe("screen.ocr", "Screen", "Read screen text locally", "Read my screen", "Android 11+, screen controls and confirmation")
            recipe("media.youtube", "Media", "Play a YouTube video", "Play paneer tikka recipe on YouTube for me", "YouTube key + app; playback must be verified")
            recipe("media.spotify", "Media", "Play on Spotify", "Play Raabta on Spotify", "Spotify + screen controls; account restrictions may apply")
            recipe("media.ytmusic", "Media", "Play on YouTube Music", "Play Perfect on YouTube Music", "YouTube Music; provider dependent")
            listOf("pause music", "resume music", "next song", "previous song", "stop music").forEachIndexed { i, command ->
                recipe("media.control.$i", "Media", command.replaceFirstChar { it.uppercase() }, command, "Active media session")
            }
            listOf("volume up", "volume down", "mute audio", "unmute audio").forEachIndexed { i, command ->
                recipe("volume.$i", "Device", command.replaceFirstChar { it.uppercase() }, command, "Media stream")
            }
            recipe("device.battery", "Device", "Battery status", "Check battery", "Local; no network")
            recipe("device.brightness", "Device", "Set brightness", "Set brightness to 40 percent", "Modify system settings + confirmation")
            recipe("device.rotation", "Device", "Auto-rotation", "Rotation off", "Modify system settings + confirmation")
            recipe("device.torch", "Device", "Flashlight", "Turn on flashlight", "Camera permission + confirmation")
            recipe("call.contact", "Communication", "Call a contact", "Call Mom", "Exact contact + contacts/call access + confirmation; Android selects SIM")
            recipe("call.number", "Communication", "Call a number", "Call +1 202 555 0123", "Call access + confirmation")
            recipe("notification.summary", "Communication", "Summarize notifications", "Summarize my notifications", "Notification access + unlocked phone + per-request cloud consent")
            recipe("notification.reply", "Communication", "Reply from a notification", "Reply to Mom saying I'll be home soon", "Exact notification title + app reply support + confirmation")
            recipe("email.compose", "Communication", "Open email composer", "Email hello@example.com about Meeting", "Email app; user reviews and sends")
            recipe("sms.compose", "Communication", "Compose an SMS", "Text +1 202 555 0123 saying Hello", "SMS app; user reviews and sends")
            recipe("whatsapp.compose", "Communication", "Compose WhatsApp", "WhatsApp +1 202 555 0123 saying Hello", "WhatsApp; user reviews and sends")
            recipe("time.alarm", "Time", "Set an alarm", "Set alarm for 7:30 am", "Clock app; confirmation behavior depends on app")
            recipe("time.timer", "Time", "Start a timer", "Set timer for 10 minutes", "Clock app")
            recipe("calendar.create", "Time", "Prepare a calendar event", "Add Team lunch to my calendar", "Calendar composer; user saves")
            recipe("maps.navigate", "Travel", "Navigation", "Navigate to the airport", "Map app; verify destination")
            recipe("screen.summary", "Screen", "Summarize visible text", "Summarize this page", "Screen controls + per-request cloud consent; no image understanding")
            recipe("screen.translate", "Screen", "Translate visible text", "Translate this page into Hindi", "Screen controls + per-request cloud consent")
            recipe("screen.screenshot", "Screen", "Take a screenshot", "Take a screenshot", "Screen controls; Android restrictions apply")
            recipe("screen.lock", "Screen", "Lock the screen", "Lock screen", "Screen controls")
            recipe("screen.vision", "Screen", "Describe the visible screen", "What's on this screen", "Android 11+ screen controls + explicit DeepSeek image upload consent")
            recipe("info.question", "Information", "Ask a question", "Why is the sky blue?", "Answer model; not a live web search")
            recipe("web.search", "Information", "Search the web", "Search the web for Android news", "Browser search; no claim of in-app live web synthesis")
            recipe("text.share", "Communication", "Share text", "Share text Hello from Siz", "Android chooser; user selects recipient")
        }
    }

    private val whitespace = Regex("""\s+""")
    private val wordPattern = Regex("[a-z0-9]+")
    // Skill text is constant: precompute search text + token sets once
    // instead of regex-scanning ~146 skills on every planner turn.
    private val searchText: List<String> by lazy {
        all.map { "${it.category} ${it.title} ${it.example}" }
    }
    private val skillWords: List<Set<String>> by lazy {
        all.map { skill ->
            wordPattern.findAll("${skill.title} ${skill.example}".lowercase(Locale.ROOT))
                .map { it.value }.toSet()
        }
    }

    fun search(query: String): List<SizSkill> {
        val words = query.trim().split(whitespace)
        return all.filterIndexed { index, _ ->
            words.all { searchText[index].contains(it, ignoreCase = true) }
        }
    }

    fun shortlist(goal: String, limit: Int = 8): List<SizSkill> {
        val tokens = wordPattern.findAll(goal.lowercase(Locale.ROOT))
            .map { it.value }.filter { it.length > 2 }.toSet()
        return all.mapIndexed { index, skill ->
            skill to tokens.count(skillWords[index]::contains)
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit.coerceIn(0, 8)).map { it.first }
    }

    fun contextFor(goal: String) = shortlist(goal).joinToString("\n") {
        "${it.id}: ${it.example} [${it.requirement}]"
    }
}
