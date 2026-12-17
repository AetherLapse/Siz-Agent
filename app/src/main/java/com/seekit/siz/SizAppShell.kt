package com.seekit.siz

import android.app.WallpaperManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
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
import android.widget.Switch
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import com.seekit.siz.databinding.ActivityMainBinding

class SizAppShell(
    private val context: AppCompatActivity,
    private val binding: ActivityMainBinding,
    savedState: Bundle?,
) {
    private val density = context.resources.displayMetrics.density
    private fun px(value: Int) = (value * density).toInt()
    val root = FrameLayout(context)
    val contentArea = FrameLayout(context)
    private var refreshWallpaperBlur: (() -> Unit)? = null
    private val backdrop = wallpaperBackdrop()
    private val tabs = arrayOf("Commands", "Chat", "Settings")
    private val tabIcons = Array(tabs.size) { ImageView(context) }
    private val tabFrames = Array(tabs.size) { FrameLayout(context) }
    private val dock = LinearLayout(context).apply { setPadding(px(6), px(6), px(6), px(6)) }
    private val navGlass = AppGlass(context, dock, 32)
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
    private val extras = column()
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
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, px(6), 0, px(14))
    }
    private fun caption(value: String) = TextView(context).apply {
        text = value
        textSize = 14f
        setTextColor(0xFFDBD9E9.toInt())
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

    fun addPermissionControl(label: String, explanation: String, essential: Boolean = false, onClick: () -> Unit): BeamButton {
        val button = BeamButton(context).apply { text = label; setOnClickListener { onClick() } }
        (if (essential) essentials else optional).card(caption(explanation), button)
        return button
    }

    init {
        root.addView(backdrop)
        root.addView(View(context).apply { setBackgroundColor(0x750B0A16) })
        root.addView(contentArea)
        pages.forEach { contentArea.addView(it) }
        settings.addView(stepTitle)
        settings.addView(heading)
        fun group(name: String) = column().also {
            it.addView(section(name))
            steps.add(it)
            settings.addView(it)
        }
        group("VOICE & OVERLAY").apply {
            addView(essentials)
            card(caption("Show the listener and answers over other apps."), binding.overlayButton)
        }
        group("ACTIVATION").apply {
            card(binding.activationDescription, binding.wakeWordButton, binding.systemAssistantButton)
            card(caption("Unrestricted battery use can help hands-free listening stay active."), binding.batteryButton)
        }
        group("OPTIONAL FEATURES").apply {
            card(caption("Accessibility lets Siz read screen labels, tap controls, type and navigate for you."), binding.accessibilityButton)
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
        settings.addView(extras)
        extras.addView(section("APPEARANCE"))
        extras.card(glassSwitch("Glass refraction", "Bend the backdrop along glass edges.", GlassPrefs.sdfEnabled(context)) {
            GlassPrefs.setSdfEnabled(context, it)
            updateGlass(root, it)
        }, glassSwitch("Wallpaper blur", "Soften the wallpaper behind Siz.", GlassPrefs.liveBlurEnabled(context),
            supported = refreshWallpaperBlur != null) {
            GlassPrefs.setLiveBlurEnabled(context, it)
            refreshWallpaperBlur?.invoke()
        })
        extras.addView(section("MUSIC"))
        extras.addView(AppGlass(context, defaultPlayerRow()), gap().apply { height = px(76) })
        extras.addView(section("CONNECTED SERVICES"))
        listOf(binding.apiKeyInput, binding.youtubeApiKeyInput, binding.jevApiKeyInput).forEach {
            val form = it.parent as ViewGroup
            (form.parent as ViewGroup).removeView(form)
            extras.addView(AppGlass(context, form), gap())
        }
        extras.addView(section("DIAGNOSTICS"))
        extras.card(caption("Includes your last command, planner actions and visible labels. Review before sharing."),
            binding.diagnosticsButton, binding.versionLabel)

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
        context.onBackPressedDispatcher.addCallback(context, setupBack)
        context.lifecycle.addObserver(chat)
        if (!prefs.getBoolean("setupComplete", false)) showSetup(savedState?.getInt("setupStep") ?: 0)
        else {
            displaySettings()
            select(savedState?.getInt("selectedTab")?.takeIf { it in pages.indices } ?: 0)
        }
    }

    fun setKeyboardVisible(visible: Boolean) {
        navGlass.visibility = if (visible || step >= 0) View.GONE else View.VISIBLE
        chat.setPadding(chat.paddingLeft, chat.paddingTop, chat.paddingRight, px(if (visible) 4 else 88))
    }

    private fun updateGlass(view: View, enabled: Boolean) {
        if (view is AppGlass) view.updateRefraction(enabled)
        if (view is ViewGroup) repeat(view.childCount) { updateGlass(view.getChildAt(it), enabled) }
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
        heading.text = "Settings"
        listOf(next, stepTitle, skip).forEach { it.visibility = if (setup) View.VISIBLE else View.GONE }
        if (step == steps.lastIndex) skip.visibility = View.GONE
        navGlass.visibility = if (setup) View.GONE else View.VISIBLE
        extras.visibility = navGlass.visibility
        steps.forEachIndexed { i, view -> view.visibility = if (!setup || i == step) View.VISIBLE else View.GONE }
        if (!setup) {
            settings.removeView(steps.last())
            settings.addView(steps.last(), 2)
        }
    }

    private fun wallpaperBackdrop() = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF514589.toInt(), 0xFF182242.toInt(), 0xFF257A81.toInt()))
        val wallpaper = runCatching { WallpaperManager.getInstance(context).drawable }.getOrNull()
        setImageDrawable(wallpaper)
        if (GlassPrefs.supportsWallpaperBlur(wallpaper != null)) {
            // Bake the wallpaper blur into the image so drawing it into a glass capture preserves its appearance.
            var revision = 0
            fun updateBlur() {
                val current = ++revision
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageDrawable(wallpaper)
                if (!GlassPrefs.liveBlurEnabled(context) || width <= 0 || height <= 0) return
                val snapshot = Bitmap.createBitmap(
                    GlassMath.reducedSize(width), GlassMath.reducedSize(height), Bitmap.Config.ARGB_8888,
                )
                val canvas = Canvas(snapshot)
                canvas.scale(snapshot.width.toFloat() / width, snapshot.height.toFloat() / height)
                if (runCatching { draw(canvas) }.isFailure) return
                GlassBlur.request(snapshot, width, height, sigma = 42f * density) { blurred ->
                    if (blurred != null && current == revision) {
                        scaleType = ImageView.ScaleType.FIT_XY
                        setImageBitmap(blurred)
                    }
                }
            }
            refreshWallpaperBlur = ::updateBlur
            addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) updateBlur()
            }
        }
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
        setTextColor(Color.WHITE)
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
                setTextColor(Color.WHITE)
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

    private fun glassSwitch(
        title: String,
        explanation: String,
        checked: Boolean,
        supported: Boolean = true,
        onToggle: (Boolean) -> Unit,
    ) = column().apply {
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 16f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Switch(context).apply {
                contentDescription = title
                isEnabled = supported
                isChecked = supported && checked
                setOnCheckedChangeListener { _, enabled -> onToggle(enabled) }
            })
        })
        val description = if (supported) explanation else "Not available on this device - $explanation"
        addView(TextView(context).apply {
            text = description
            textSize = 13f
            setTextColor(0xFFB9B6C4.toInt())
        })
    }

    private fun buildCommands(list: LinearLayout) {
        list.addView(title("Commands"))
        list.addView(caption("${SkillCatalog.all.size} examples. Tap a category to explore."), gap())
        SkillCatalog.all.groupBy { it.category }.forEach { (group, skills) ->
            val card = column().apply { setPadding(px(14), px(4), px(14), px(4)) }
            val label = TextView(context).apply {
                text = group
                textSize = 16f
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
            }
            val count = caption("${skills.size}   ＋")
            val header = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = px(52)
                isFocusable = true
                addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(count)
            }
            val details = column().apply { visibility = View.GONE }
            header.setOnClickListener {
                if (details.childCount == 0) {
                    // Keep each lens small even when an app category has dozens of recipes.
                    skills.chunked(4).forEach { batch ->
                        val recipes = column().apply { setPadding(px(16), px(14), px(16), 0) }
                        batch.forEach { skill ->
                            recipes.addView(caption(skill.title))
                            recipes.addView(TextView(context).apply {
                                text = "“${skill.example}”"
                                setTextColor(Color.WHITE)
                                textSize = 16f
                                setPadding(0, px(3), 0, px(3))
                            })
                            recipes.addView(caption(skill.requirement).apply { textSize = 12f }, gap())
                        }
                        details.addView(AppGlass(context, recipes), gap())
                    }
                }
                val expand = details.visibility != View.VISIBLE
                details.visibility = if (expand) View.VISIBLE else View.GONE
                count.text = if (expand) "${skills.size}   −" else "${skills.size}   ＋"
            }
            card.addView(header)
            list.addView(AppGlass(context, card), gap())
            list.addView(details)
        }
    }

    private fun select(index: Int) {
        if (selectedTab == CHAT && index != CHAT) chat.hideKeyboard()
        selectedTab = index
        pages.forEachIndexed { i, view -> view.visibility = if (i == index) View.VISIBLE else View.GONE }
        if (index == CHAT) chat.refresh()
        if (index == SETTINGS) {
            defaultPlayerSubtitle.text = MusicPrefs.defaultPlayer(context)?.label ?: MusicPrefs.ASK_EVERY_TIME
        }
        chatBack.isEnabled = index == CHAT && chat.hasOpenThread
        tabFrames.forEachIndexed { i, frame ->
            val active = i == index
            frame.isSelected = active
            frame.background = if (active) {
                GradientDrawable().apply {
                    setColor(0x36FFFFFF)
                    cornerRadius = px(26).toFloat()
                }
            } else null
            tabIcons[i].imageTintList = ColorStateList.valueOf(if (active) TAB_ICON_ACTIVE else TAB_ICON_IDLE)
            frame.contentDescription = tabs[i] + " tab"
        }
    }

    fun saveState(outState: Bundle) {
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
