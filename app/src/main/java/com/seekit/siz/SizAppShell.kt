package com.seekit.siz

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.widget.doAfterTextChanged
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import com.seekit.siz.databinding.ActivityMainBinding

class SizAppShell(
    private val context: AppCompatActivity,
    private val binding: ActivityMainBinding,
    savedState: Bundle?,
    private val wakeChanged: () -> Unit,
) {
    private val density = context.resources.displayMetrics.density
    private val palette = SizTheme.palette(context)
    private fun px(value: Int) = (value * density).toInt()
    val root = FrameLayout(context)
    val contentArea = FrameLayout(context)
    private val backdrop = DotBackdrop(context)
    private val tabs = arrayOf("Commands", "Chat", "Settings")
    private val tabIcons = Array(tabs.size) { ImageView(context) }
    private val tabFrames = Array(tabs.size) { FrameLayout(context) }
    private val dock = LinearLayout(context).apply { setPadding(px(6), px(6), px(6), px(6)) }
    private val indicator = View(context).apply {
        background = GradientDrawable().apply {
            setColor(palette.ghost)
            cornerRadius = px(25).toFloat()
        }
    }
    private val dockContent = FrameLayout(context).apply {
        addView(indicator, FrameLayout.LayoutParams(px(78), px(50), Gravity.CENTER_VERTICAL))
        addView(dock)
    }
    private val navGlass = AppGlass(context, dockContent, 32, isDock = true)
    private var selectedTab = 0
    private val chatBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = chat.showList()
    }
    private val chat: ChatPage = ChatPage(context, savedState) { threadOpen ->
        chatBack.isEnabled = selectedTab == CHAT && threadOpen
    }
    private val settingsPage = scrollPage()
    private val settings = settingsPage.getChildAt(0) as LinearLayout
    private val pages = arrayOf(scrollPage(), chat, settingsPage)
    private val defaultPlayerSubtitle = caption("")
    private val prefs = context.getSharedPreferences("siz", 0)
    private val steps = mutableListOf<LinearLayout>()
    private enum class Branch(val label: String, val description: String) {
        APP("App Settings", "Glass, appearance and overlay pill"),
        SIZ("Siz Settings", "Activation, permissions, music and diagnostics"),
        API("API/LLM Settings", "Models, endpoints and API keys"),
        CHAT("Chat Settings", "Messages, drafts and history"),
        CREDITS("Credits", "About Siz and open source tools"),
    }
    private val menu = column()
    private val assistantExtras = column()
    private val sections = Branch.entries.associateWith { column() }
    private var branch = Branch.entries.find { it.name == savedState?.getString("settingsBranch") }
    private val settingsBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = openBranch(null)
    }
    private val up = backCircle(context, "Back to Settings") { openBranch(null) }
    private val optional = column()
    private val essentials = column()
    private val stepTitle = section("")
    private val heading = title("Settings")
    private val next = BeamButton(context)
    private val skip = section("SET UP LATER")
    private val setupBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = showSetup(step - 1)
    }
    private var step = -1

    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun title(value: String) = TextView(context).apply {
        text = value
        textSize = 24f
        setTextColor(palette.textPrimary)
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, px(6), 0, px(14))
    }
    private fun caption(value: String) = TextView(context).apply {
        text = value
        textSize = 14f
        setTextColor(palette.textSecondary)
    }

    private fun LinearLayout.card(vararg items: View) {
        val content = column().apply { setPadding(px(16), px(14), px(16), px(14)) }
        items.forEachIndexed { index, item ->
            (item.parent as? ViewGroup)?.removeView(item)
            content.addView(item, gap().apply {
                bottomMargin = 0
                if (index > 0) topMargin = px(10)
                if (item is BeamButton) item.minHeight = px(48)
            })
        }
        addView(AppGlass(context, content), gap())
    }

    fun addPermissionControl(label: String, explanation: String, essential: Boolean = false, onClick: () -> Unit): PermissionSwitch {
        val button = PermissionSwitch(context).apply { text = label; setOnClickListener { onClick() } }
        (if (essential) essentials else optional).card(button, caption(explanation))
        return button
    }

    init {
        root.addView(backdrop)
        root.addView(contentArea)
        pages.forEach { contentArea.addView(it) }
        settings.addView(stepTitle)
        settings.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(up, LinearLayout.LayoutParams(px(48), px(48)).apply { marginEnd = px(14) })
            heading.setPadding(0, 0, 0, 0)
            addView(heading, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            minimumHeight = px(52)
        }, gap())
        settings.addView(menu)
        sections.values.forEach { settings.addView(it) }
        val assistant = sections.getValue(Branch.SIZ)
        fun group(name: String) = column().also {
            it.addView(section(name))
            steps.add(it)
            assistant.addView(it)
        }
        group("VOICE & OVERLAY").apply {
            addView(essentials)
            card(binding.overlayButton, caption("Show the listener and answers over other apps."))
        }
        group("ACTIVATION").apply {
            card(binding.activationDescription, binding.wakeWordButton, binding.systemAssistantButton)
            wakeSettings()
            card(binding.batteryButton, caption("Unrestricted battery use can help hands-free listening stay active."))
        }
        group("OPTIONAL FEATURES").apply {
            card(binding.accessibilityButton, caption("Accessibility lets Siz read screen labels, tap controls, type and navigate for you."))
            addView(optional)
        }
        group("ASSISTANT").apply {
            val orb = binding.heroOrb
            (orb.parent as ViewGroup).removeView(orb)
            addView(orb, LinearLayout.LayoutParams(px(92), px(92)).apply { gravity = Gravity.CENTER })
            binding.statusText.background = null
            card(binding.statusText, binding.startButton, binding.stopButton)
        }
        settings.addView(next, gap().apply { height = px(52) })
        next.setOnClickListener { showSetup(step + 1) }
        settings.addView(skip, gap().apply { height = px(56) })
        skip.gravity = Gravity.CENTER
        skip.setOnClickListener { showSetup(-1) }
        assistant.removeView(steps.last())
        assistant.addView(steps.last(), 0)
        assistant.addView(assistantExtras)
        buildSettings(assistantExtras)

        buildCommands(pages[0].getChildAt(0) as LinearLayout)
        val icons = intArrayOf(R.drawable.ic_tab_commands, R.drawable.ic_tab_chat, R.drawable.ic_tab_settings)
        tabs.forEachIndexed { index, label ->
            val frame = tabFrames[index]
            frame.tooltipText = label
            frame.isFocusable = true
            tabIcons[index].setImageResource(icons[index])
            frame.addView(tabIcons[index], FrameLayout.LayoutParams(px(25), px(25), Gravity.CENTER))
            frame.setOnClickListener { select(index) }
            dock.addView(frame, LinearLayout.LayoutParams(0, px(50), 1f))
        }
        contentArea.addView(navGlass, FrameLayout.LayoutParams(px(246), px(62), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = px(12)
        })
        context.onBackPressedDispatcher.addCallback(context, chatBack)
        context.onBackPressedDispatcher.addCallback(context, settingsBack)
        context.onBackPressedDispatcher.addCallback(context, setupBack)
        dock.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> moveIndicator(false) }
        context.lifecycle.addObserver(chat)
        if (!prefs.getBoolean("setupComplete", false)) showSetup(savedState?.getInt("setupStep") ?: 0)
        else {
            displaySettings()
            select(savedState?.getInt("selectedTab")?.takeIf { it in pages.indices } ?: 0)
        }
    }

    private fun field(label: String, value: String) = android.widget.EditText(context).apply {
        contentDescription = label
        hint = label
        setText(value)
        setSingleLine()
        setTextColor(palette.textPrimary)
        setHintTextColor(palette.textSecondary)
        textSize = 16f
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        background = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.bg_input)
        setPadding(px(16), px(12), px(16), px(12))
    }

    private fun LinearLayout.wakeSettings() {
        val phrase = field("Wake phrase", prefs.getString(WakePhrase.KEY, WakePhrase.DEFAULT).orEmpty())
        val status = caption("Use one to three English words. Try a distinctive phrase like “Hey Nova”.")
        val save = BeamButton(context).apply {
            text = "Save wake phrase"
            setOnClickListener {
                val name = runCatching { WakePhrase.normalize(phrase.text.toString()) }.getOrElse {
                    phrase.error = it.message
                    return@setOnClickListener
                }
                prefs.edit().putString(WakePhrase.KEY, name).apply()
                phrase.setText(name)
                status.text = "Hands-free wake phrase saved · $name"
                wakeChanged()
            }
        }
        card(caption("Wake phrase"), phrase, status, save)
    }

    private fun LinearLayout.modelSettings() {
        val address = field("Local server URL", prefs.getString("localUrl", "http://127.0.0.1:11434").orEmpty())
        val model = field("Model name", prefs.getString("localModel", "").orEmpty())
        val status = caption("")
        val cloud = BeamButton(context).apply { text = "Switch to cloud" }
        fun refresh() {
            val local = prefs.getBoolean("localMode", false)
            status.text = if (local) "Active · ${prefs.getString("localModel", "")} on ${prefs.getString("localUrl", "")}" else "Cloud profile active"
            cloud.visibility = if (local) View.VISIBLE else View.GONE
        }
        cloud.setOnClickListener {
            prefs.edit().putBoolean("localMode", false).apply()
            refresh()
        }
        val save = BeamButton(context).apply {
            text = "Use local model"
            setOnClickListener {
                val url = runCatching { ModelEndpoint.localUrl(address.text.toString()) }.getOrElse {
                    address.error = "Enter localhost or a private IP, optionally followed by /v1."
                    return@setOnClickListener
                }
                val name = model.text.toString().trim()
                if (name.isBlank()) {
                    model.error = "Enter the model loaded on your server."
                    return@setOnClickListener
                }
                prefs.edit().putString("localUrl", url).putString("localModel", name).putBoolean("localMode", true).apply()
                refresh()
            }
        }
        refresh()
        addView(section("LOCAL MODEL"))
        card(status, caption("Use an OpenAI-compatible server such as Ollama or llama.cpp. Enter the phone’s loopback or a private LAN IP and port."),
            address, model, caption("Your server receives prompts and planner screen text. HTTP is unencrypted. Use a trusted network. Automatic web search is off in local mode."), save, cloud)
        addView(section("CLOUD SERVICES"))
    }

    private fun buildSettings(assistant: LinearLayout) {
        Branch.entries.forEach { item ->
            val labels = column().apply {
                addView(caption(item.label).apply {
                    setTextColor(palette.textPrimary)
                    textSize = 17f
                    setTypeface(typeface, Typeface.BOLD)
                })
                addView(caption(item.description).apply { setPadding(0, px(4), 0, 0) })
            }
            val row = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(18), px(16), px(18), px(16))
                addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_back_circle_arrow)
                    rotation = 180f
                })
            }
            menu.addView(AppGlass(context, row).apply {
                isFocusable = true
                setOnClickListener { openBranch(item) }
            }, gap())
        }
        menu.addView(caption("Designed / Developed by Vinayak Raj").apply {
            gravity = Gravity.CENTER
            setPadding(0, px(14), 0, px(12))
        })
        sections.getValue(Branch.APP).card(
            choicePreference("Theme", "System, Light or Dark red/black/white glass. Applies to the app now and the overlay next time it appears.",
                SizTheme.labels, { SizTheme.mode(context) }) {
                prefs.edit().putInt(SizTheme.PREF, it).apply()
                context.recreate()
            },
            preference("Glass UI", "Use translucent panels and refracted edges.",
                GlassPrefs.enabled(context)) {
                GlassPrefs.setEnabled(context, it)
                updateGlass(root)
            },
            choicePreference("Glass intensity", "How strong the glass panels look.",
                SizSettings.glassIntensityLabels, { GlassPrefs.intensity(context) }) {
                GlassPrefs.setIntensity(context, it)
                updateGlass(root)
            },
            choicePreference("Overlay pill size", "Width of the floating listener pill. Applies next time it appears.",
                SizSettings.overlayPillSizeLabels,
                { SizSettings.overlayPillSizeIndex(prefs.getInt(SizSettings.OVERLAY_PILL_SIZE, SizSettings.DEFAULT_OVERLAY_PILL_SIZE)) }) {
                prefs.edit().putInt(SizSettings.OVERLAY_PILL_SIZE, it).apply()
            },
        )
        assistant.addView(section("ANSWERS & LISTENING"))
        assistant.card(
            preference("Speak answers", "Read spoken answers aloud when Siz replies by voice.",
                prefs.getBoolean(SizSettings.SPEAK_ANSWERS, false)) {
                prefs.edit().putBoolean(SizSettings.SPEAK_ANSWERS, it).apply()
            },
            preference("Persistent memory", "Keep facts you explicitly ask Siz to remember across sessions. Say “remember that…”, “what do you remember” or “forget…”.",
                prefs.getBoolean(SizSettings.PERSISTENT_MEMORY, true)) {
                prefs.edit().putBoolean(SizSettings.PERSISTENT_MEMORY, it).apply()
            },
            voicePreference(),
            choicePreference("Voice speed", "How fast Siz speaks answers aloud.",
                SizSettings.ttsRateLabels,
                { SizSettings.ttsRateIndex(prefs.getInt(SizSettings.TTS_RATE, SizSettings.DEFAULT_TTS_RATE)) }) {
                prefs.edit().putInt(SizSettings.TTS_RATE, it).apply()
            },
            choicePreference("Voice pitch", "How high or low Siz's speaking voice is.",
                SizSettings.ttsPitchLabels,
                { SizSettings.ttsPitchIndex(prefs.getInt(SizSettings.TTS_PITCH, SizSettings.DEFAULT_TTS_PITCH)) }) {
                prefs.edit().putInt(SizSettings.TTS_PITCH, it).apply()
            },
            actionPreference("Clear memories", "Delete every fact Siz was asked to remember.", danger = true) {
                PersistentMemoryStore(context).clear()
                android.widget.Toast.makeText(context, "Memories cleared", android.widget.Toast.LENGTH_SHORT).show()
            },
            preference("Suggestion chips", "Show suggested commands when Siz starts listening.",
                prefs.getBoolean(SizSettings.SHOW_SUGGESTIONS, true)) {
                prefs.edit().putBoolean(SizSettings.SHOW_SUGGESTIONS, it).apply()
            },
            preference("Haptics on wake", "Vibrate briefly when Siz starts listening.",
                prefs.getBoolean(SizSettings.HAPTICS_ON_WAKE, false)) {
                prefs.edit().putBoolean(SizSettings.HAPTICS_ON_WAKE, it).apply()
            },
            choicePreference("Planner max turns", "How many planning steps Siz may take before stopping a task.",
                SizSettings.plannerTurnChoices.map { "$it turns" },
                { SizSettings.plannerTurnsIndex(prefs.getInt(SizSettings.PLANNER_MAX_TURNS, SizSettings.DEFAULT_PLANNER_TURNS)) }) {
                prefs.edit().putInt(SizSettings.PLANNER_MAX_TURNS, SizSettings.plannerTurnChoices[it]).apply()
            },
        )
        // Manual weather-city fallback for users who skip the location permission.
        val weatherCity = field("Weather city", prefs.getString(WeatherPrefs.CITY_KEY, "").orEmpty())
        val weatherStatus = caption("Used for \u201cweather today\u201d when coarse location is off or unavailable.")
        val saveWeatherCity = BeamButton(context).apply {
            text = "Save weather city"
            setOnClickListener {
                val city = weatherCity.text.toString().trim()
                prefs.edit().putString(WeatherPrefs.CITY_KEY, city).apply()
                weatherStatus.text = if (city.isBlank()) "Weather city cleared."
                    else "Weather will use $city when location is unavailable."
            }
        }
        sections.getValue(Branch.APP).card(caption("Weather city"), weatherCity, weatherStatus, saveWeatherCity)
        assistant.addView(section("MUSIC"))
        assistant.addView(AppGlass(context, defaultPlayerRow()), gap().apply { height = px(76) })
        assistant.addView(section("DIAGNOSTICS"))
        assistant.card(caption("Includes your last command, planner actions and visible labels. Review before sharing."),
            binding.diagnosticsButton)
        val api = sections.getValue(Branch.API)
        api.modelSettings()
        val feedback = caption("").apply {
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        api.addView(feedback)
        binding.statusText.doAfterTextChanged {
            if (branch == Branch.API && selectedTab == SETTINGS) {
                feedback.text = it?.toString()
                feedback.visibility = View.VISIBLE
                android.widget.Toast.makeText(context, feedback.text, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        listOf(binding.apiKeyInput, binding.youtubeApiKeyInput).forEach {
            val form = it.parent as ViewGroup
            (form.parent as ViewGroup).removeView(form)
            api.addView(AppGlass(context, form), gap())
        }
        fun chatPreference(title: String, explanation: String, key: String, default: Boolean) =
            preference(title, explanation, prefs.getBoolean(key, default)) {
                prefs.edit().putBoolean(key, it).apply()
                chat.reloadAppearance()
                chat.applyChatSettings()
            }
        sections.getValue(Branch.CHAT).apply {
            card(
                chatPreference("Show timestamps", "Show the time below each message.", SizSettings.CHAT_TIMES, true),
                chatPreference("Larger text", "Increase the text size in conversations.", SizSettings.CHAT_LARGE, false),
                chatPreference("Enter to send", "Off lets Enter add a new line instead.", SizSettings.CHAT_ENTER_TO_SEND, true),
                chatPreference("Keep drafts", "Remember unsent text in each chat.", SizSettings.CHAT_KEEP_DRAFT, true),
                chatPreference("Auto-scroll", "Jump to the newest message as replies arrive.", SizSettings.CHAT_AUTO_SCROLL, true),
                chatPreference("Show command actions", "Show voice command outcomes inside chats.", SizSettings.CHAT_SHOW_ACTIONS, true),
                chatPreference("Resume last chat", "Open your most recent conversation when Siz starts.", SizSettings.CHAT_RESUME_LAST, false),
                chatPreference("Speak replies", "Read chat replies aloud.", SizSettings.CHAT_SPEAK_REPLIES, false),
            )
            card(
                actionPreference("Export chats", "Share all conversations as plain text.") { exportChats() },
                actionPreference("Clear chat history", "Delete every conversation. This cannot be undone.", danger = true) {
                    AlertDialog.Builder(context)
                        .setTitle("Clear chat history?")
                        .setMessage("Every conversation will be deleted. This cannot be undone.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Clear") { _, _ ->
                            chat.clearHistory()
                            android.widget.Toast.makeText(context, "Chat history cleared", android.widget.Toast.LENGTH_SHORT).show()
                        }
                        .show()
                },
            )
        }
        sections.getValue(Branch.CREDITS).apply {
            card(title("Siz"), caption("Designed / Developed by Vinayak Raj"), binding.versionLabel, caption("MIT License"))
            card(caption("Thinking Orbs · Jakub Antalik"), caption("Liquid Glass · QWEA0"), caption("Keyword spotting · sherpa-onnx"))
        }
    }

    private fun openBranch(item: Branch?) {
        context.currentFocus?.clearFocus()
        androidx.core.view.WindowCompat.getInsetsController(context.window, root)
            .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        branch = item
        displaySettings()
        settingsPage.scrollTo(0, 0)
        settings.enterPage(if (item == null) -1 else 1)
    }

    fun setKeyboardVisible(visible: Boolean) {
        navGlass.visibility = if (visible || step >= 0) View.GONE else View.VISIBLE
        chat.setPadding(chat.paddingLeft, chat.paddingTop, chat.paddingRight, px(if (visible) 4 else 88))
    }

    private fun updateGlass(view: View) {
        if (view is AppGlass) view.updateEffects()
        if (view is ViewGroup) repeat(view.childCount) { updateGlass(view.getChildAt(it)) }
    }

    private fun showSetup(index: Int) {
        if (index !in steps.indices) {
            prefs.edit().putBoolean("setupComplete", true).apply()
            step = -1
            displaySettings()
            select(0)
        } else {
            step = index
            select(SETTINGS)
            displaySettings()
            heading.text = listOf("Welcome to Siz", "How should Siz wake?", "Choose what Siz can do", "Try Siz")[step]
            stepTitle.text = "SETUP   ${step + 1} / ${steps.size}"
            next.text = if (step == steps.lastIndex) "Finish setup" else "Continue"
        }
        settingsPage.scrollTo(0, 0)
    }

    private fun displaySettings() {
        val setup = step >= 0
        setupBack.isEnabled = setup
        assistantExtras.visibility = if (setup) View.GONE else View.VISIBLE
        heading.text = branch?.label ?: "Settings"
        up.visibility = if (!setup && branch != null) View.VISIBLE else View.GONE
        menu.visibility = if (!setup && branch == null) View.VISIBLE else View.GONE
        settingsBack.isEnabled = !setup && selectedTab == SETTINGS && branch != null
        sections.forEach { (key, page) ->
            page.visibility = if (key == (if (setup) Branch.SIZ else branch)) View.VISIBLE else View.GONE
        }
        listOf(next, stepTitle, skip).forEach { it.visibility = if (setup) View.VISIBLE else View.GONE }
        if (step == steps.lastIndex) skip.visibility = View.GONE
        navGlass.visibility = if (setup) View.GONE else View.VISIBLE
        steps.forEachIndexed { i, view -> view.visibility = if (!setup || i == step) View.VISIBLE else View.GONE }
    }

    private fun gap(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = px(13) }

    private fun scrollPage(): ScrollView = ScrollView(context).apply {
        isFillViewport = true
        clipToPadding = false
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(12), px(20), px(100))
        })
    }

    private fun section(name: String) = TextView(context).apply {
        text = name
        setTextColor(palette.textPrimary)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = 13f
        letterSpacing = .12f
        setPadding(px(4), px(14), 0, px(12))
    }

    private fun defaultPlayerRow() = FrameLayout(context).apply {
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(16), 0, px(16), 0)
            addView(TextView(context).apply {
                text = "Default player"
                setTextColor(palette.textPrimary)
                textSize = 16f
            })
            addView(defaultPlayerSubtitle)
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        isFocusable = true
        setOnClickListener {
            val installed = MusicPrefs.installedPlayers(context)
            val current = MusicPrefs.defaultPlayer(context, installed)
            val choices = listOf(null) + installed
            AlertDialog.Builder(context)
                .setTitle("Default player")
                .setSingleChoiceItems(
                    choices.map { it?.label ?: MusicPrefs.ASK_EVERY_TIME }.toTypedArray(),
                    choices.indexOf(current),
                ) { dialog, index ->
                    val selected = choices[index]
                    MusicPrefs.setDefaultPlayer(context, selected)
                    defaultPlayerSubtitle.text = selected?.label ?: MusicPrefs.ASK_EVERY_TIME
                    dialog.dismiss()
                }
                .show()
        }
    }

    private fun preference(
        title: String,
        explanation: String,
        checked: Boolean,
        onToggle: (Boolean) -> Unit,
    ) = column().apply {
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = title
                setTextColor(palette.textPrimary)
                textSize = 16f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(SizSwitch(context).apply {
                contentDescription = title
                isChecked = checked
                setOnCheckedChangeListener { _, enabled -> onToggle(enabled) }
            })
        })
        addView(TextView(context).apply {
            text = explanation
            textSize = 13f
            setTextColor(palette.textSecondary)
        })
    }

    private fun choicePreference(
        title: String,
        explanation: String,
        choices: List<String>,
        selected: () -> Int,
        onSelect: (Int) -> Unit,
    ) = column().apply {
        val value = caption(choices[selected().coerceIn(choices.indices)]).apply {
            setTextColor(palette.textPrimary)
            setTypeface(typeface, Typeface.BOLD)
        }
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(48)
            addView(TextView(context).apply {
                text = title
                setTextColor(palette.textPrimary)
                textSize = 16f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(value)
        })
        addView(TextView(context).apply {
            text = explanation
            textSize = 13f
            setTextColor(palette.textSecondary)
        })
        isFocusable = true
        contentDescription = title
        setOnClickListener {
            AlertDialog.Builder(context)
                .setTitle(title)
                .setSingleChoiceItems(choices.toTypedArray(), selected()) { dialog, index ->
                    onSelect(index)
                    value.text = choices[index]
                    dialog.dismiss()
                }
                .show()
        }
    }

    /** Voice picker backed by the phone's TTS engine; selecting previews the voice. */
    private fun voicePreference() = column().apply {
        val value = caption(prefs.getString(SizSettings.TTS_VOICE, "").orEmpty()
            .ifBlank { "System default" }).apply {
            setTextColor(palette.textPrimary)
            setTypeface(typeface, Typeface.BOLD)
        }
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(48)
            addView(TextView(context).apply {
                text = "Speaking voice"
                setTextColor(palette.textPrimary)
                textSize = 16f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(value)
        })
        addView(TextView(context).apply {
            text = "Pick any voice your phone's speech engine offers. Tap one to hear it."
            textSize = 13f
            setTextColor(palette.textSecondary)
        })
        isFocusable = true
        contentDescription = "Speaking voice"
        setOnClickListener {
            var engine: android.speech.tts.TextToSpeech? = null
            engine = android.speech.tts.TextToSpeech(context) { status ->
                val tts = engine ?: return@TextToSpeech
                if (status != android.speech.tts.TextToSpeech.SUCCESS) {
                    android.widget.Toast.makeText(context, "Speech engine unavailable", android.widget.Toast.LENGTH_SHORT).show()
                    return@TextToSpeech
                }
                val voices = VoiceOutput.availableVoices(tts)
                if (voices.isEmpty()) {
                    android.widget.Toast.makeText(context, "No voices offered by this speech engine", android.widget.Toast.LENGTH_SHORT).show()
                    return@TextToSpeech
                }
                val labels = listOf("System default") + voices.map { VoiceOutput.label(it) }
                val current = prefs.getString(SizSettings.TTS_VOICE, "").orEmpty()
                val selected = (voices.indexOfFirst { it.name == current } + 1).coerceAtLeast(0)
                AlertDialog.Builder(context)
                    .setTitle("Speaking voice")
                    .setSingleChoiceItems(labels.toTypedArray(), selected) { dialog, index ->
                        val name = if (index == 0) "" else voices[index - 1].name
                        prefs.edit().putString(SizSettings.TTS_VOICE, name).apply()
                        value.text = name.ifBlank { "System default" }
                        VoiceOutput.speak(tts, prefs, "Hi, I'm Siz. This is my voice.", "voice-preview")
                        dialog.dismiss()
                    }
                    .setNegativeButton("Close", null)
                    .show()
            }
        }
    }

    private fun actionPreference(
        title: String,
        explanation: String,
        danger: Boolean = false,
        onClick: () -> Unit,
    ) = column().apply {
        addView(TextView(context).apply {
            text = title
            setTextColor(if (danger) palette.danger else palette.textPrimary)
            textSize = 16f
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(48)
        })
        addView(TextView(context).apply {
            text = explanation
            textSize = 13f
            setTextColor(palette.textSecondary)
        })
        isFocusable = true
        contentDescription = title
        setOnClickListener { onClick() }
    }

    private fun exportChats() {
        val text = chat.exportText()
        if (text == null) {
            android.widget.Toast.makeText(context, "No conversations to export yet", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, "Siz chats")
            putExtra(android.content.Intent.EXTRA_TEXT, text)
        }
        context.startActivity(android.content.Intent.createChooser(send, "Export chats"))
    }

    private fun buildCommands(list: LinearLayout) {
        list.addView(title("Commands"))
        val search = field("Search commands or apps", "").apply {
            background = null
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { view, action, _ ->
                if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) false
                else {
                    androidx.core.view.WindowCompat.getInsetsController(this@SizAppShell.context.window, view)
                        .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
                    view.clearFocus()
                    true
                }
            }
        }
        val clear = caption("×").apply {
            gravity = Gravity.CENTER
            textSize = 24f
            contentDescription = "Clear search"
            visibility = View.GONE
            setOnClickListener { search.text.clear() }
        }
        list.addView(AppGlass(context, LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(search, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(clear, px(48), px(48))
        }, 26), gap())

        val browse = column()
        val results = column()
        list.addView(browse)
        list.addView(results)
        browse.addView(section("TRY SAYING"))
        browse.addRecipes(SkillCatalog.all.filter { it.id in setOf("screen.ocr", "time.timer", "apps.install") })
        browse.addView(section("ALL CATEGORIES"))
        SkillCatalog.all.groupBy { it.category }.forEach { (group, skills) ->
            val arrow = ImageView(context).apply {
                setImageResource(R.drawable.ic_back_circle_arrow)
                rotation = 180f
            }
            val header = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(18), px(12), px(16), px(12))
                minimumHeight = px(60)
                addView(caption(group).apply {
                    setTextColor(palette.textPrimary)
                    textSize = 17f
                    typeface = Typeface.DEFAULT_BOLD
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(caption(skills.size.toString()).apply { setPadding(0, 0, px(12), 0) })
                addView(arrow, px(20), px(20))
            }
            val details = column().apply { visibility = View.GONE }
            browse.addView(AppGlass(context, header).apply {
                isFocusable = true
                setOnClickListener {
                    val expand = details.visibility == View.GONE
                    if (expand && details.childCount == 0) details.addRecipes(skills)
                    details.visibility = if (expand) View.VISIBLE else View.GONE
                    arrow.animate().rotation(if (expand) 270f else 180f).setDuration(180).start()
                    if (expand) details.enterPage(1)
                }
            }, gap())
            browse.addView(details)
        }
        search.doAfterTextChanged {
            val query = it.toString().trim()
            val searching = query.isNotEmpty()
            clear.visibility = if (searching) View.VISIBLE else View.GONE
            browse.visibility = if (searching) View.GONE else View.VISIBLE
            results.removeAllViews()
            if (searching) {
                val matches = SkillCatalog.search(query)
                results.addView(section(if (matches.size == 1) "1 RESULT" else "${matches.size} RESULTS"))
                if (matches.isEmpty()) results.addView(caption("Try an app name, “timer” or “screen”."))
                else results.addRecipes(matches)
            }
        }
    }

    private fun LinearLayout.addRecipes(skills: List<SizSkill>) {
        val batches = skills.chunked(4).iterator()
        val more = caption("Show more").apply {
            gravity = Gravity.CENTER
            minimumHeight = px(48)
            isFocusable = true
        }
        fun loadPage() {
            removeView(more)
            repeat(2) {
                if (!batches.hasNext()) return
                val recipes = column()
                batches.next().forEachIndexed { index, skill ->
                    if (index > 0) recipes.addView(View(context).apply { setBackgroundColor(palette.divider) },
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                            marginStart = px(16)
                            marginEnd = px(16)
                        })
                    val labels = column().apply {
                        addView(caption(skill.example).apply {
                            setTextColor(palette.textPrimary)
                            textSize = 16f
                        })
                        addView(caption(skill.requirement).apply {
                            textSize = 13f
                            setPadding(0, px(4), 0, 0)
                        })
                    }
                    recipes.addView(LinearLayout(context).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(px(16), px(14), px(16), px(14))
                        addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                        addView(ImageView(context).apply {
                            setImageResource(R.drawable.ic_siz_copy)
                            alpha = .75f
                        }, LinearLayout.LayoutParams(px(20), px(20)).apply { marginStart = px(12) })
                        isFocusable = true
                        contentDescription = "Copy “${skill.example}”. ${skill.requirement}"
                        setOnClickListener {
                            context.getSystemService(android.content.ClipboardManager::class.java)
                                .setPrimaryClip(android.content.ClipData.newPlainText("Siz command", skill.example))
                            if (android.os.Build.VERSION.SDK_INT < 33) {
                                android.widget.Toast.makeText(context, "Command copied", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    })
                }
                addView(AppGlass(context, recipes), gap())
            }
            if (batches.hasNext()) addView(more, gap())
        }
        more.setOnClickListener { loadPage() }
        loadPage()
    }

    private fun moveIndicator(animated: Boolean) {
        val tab = tabFrames[selectedTab]
        if (tab.width == 0) return
        indicator.animate().cancel()
        val target = tab.left.toFloat() - indicator.left
        if (animated && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            indicator.animate().translationX(target).setDuration(260)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        } else indicator.translationX = target
    }

    private fun select(index: Int) {
        if (selectedTab == CHAT && index != CHAT) chat.hideKeyboard()
        val direction = index.compareTo(selectedTab)
        selectedTab = index
        settingsBack.isEnabled = step < 0 && index == SETTINGS && branch != null
        moveIndicator(direction != 0)
        pages.forEachIndexed { i, view -> view.visibility = if (i == index) View.VISIBLE else View.GONE }
        if (direction != 0) pages[index].enterPage(direction)
        if (index == CHAT) chat.refresh()
        if (index == SETTINGS) {
            defaultPlayerSubtitle.text = MusicPrefs.defaultPlayer(context)?.label ?: MusicPrefs.ASK_EVERY_TIME
        }
        chatBack.isEnabled = index == CHAT && chat.hasOpenThread
        tabFrames.forEachIndexed { i, frame ->
            val active = i == index
            frame.isSelected = active
            tabIcons[i].imageTintList = ColorStateList.valueOf(if (active) TAB_ICON_ACTIVE else TAB_ICON_IDLE)
            frame.contentDescription = tabs[i] + " tab"
        }
    }

    fun saveState(outState: Bundle) {
        outState.putString("settingsBranch", branch?.name)
        outState.putInt("setupStep", step)
        outState.putInt("selectedTab", selectedTab)
        chat.saveState(outState)
    }

    private companion object {
        const val TAB_ICON_IDLE = 0xCCDCDDEB.toInt()
        const val TAB_ICON_ACTIVE = Color.WHITE
        const val CHAT = 1
        const val SETTINGS = 2
    }
}
