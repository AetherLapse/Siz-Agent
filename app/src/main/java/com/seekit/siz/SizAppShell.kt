package com.seekit.siz

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.seekit.siz.databinding.ActivityMainBinding

/** Reuse existing bound controls; home is the initial tab. */
class SizAppShell(
    private val context: AppCompatActivity,
    private val binding: ActivityMainBinding,
    savedState: Bundle?,
) {
    private val density = context.resources.displayMetrics.density
    private fun px(value: Int) = (value * density).toInt()
    val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Color.rgb(9, 9, 11))
    }
    private val body = FrameLayout(context)
    private val nav = GlassPanelLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    private var selectedTab = HOME
    private val chatBack: OnBackPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            chat.showList()
        }
    }
    private val chat: ChatPage = ChatPage(context, savedState) { threadOpen ->
        chatBack.isEnabled = selectedTab == CHAT && threadOpen
    }
    private val pages = arrayOf(scrollPage(), chat, scrollPage(), scrollPage())
    private val tabs = arrayOf("Commands", "Chat", "Home", "Settings")
    private val tabButtons = Array(tabs.size) { BeamButton(context) }

    fun addPermissionControl(label: String, explanation: String, onClick: () -> Unit) {
        val settings = pages[SETTINGS].getChildAt(0) as LinearLayout
        val card = GlassPanelLayout(context)
        card.addView(TextView(context).apply {
            text = explanation
            setTextColor(0xFFE0DEE7.toInt())
            textSize = 14f
            setPadding(px(12), px(12), px(12), px(10))
        })
        card.addView(BeamButton(context).apply { text = label; setOnClickListener { onClick() } })
        settings.addView(card, minOf(3, settings.childCount), gap())
    }

    init {
        val original = binding.root.getChildAt(0) as LinearLayout
        val header = original.getChildAt(0)
        move(header, root)
        header.setPadding(px(20), px(8), px(20), px(4))
        root.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        pages.forEach { body.addView(it) }

        val home = pages[HOME].getChildAt(0) as LinearLayout
        move(binding.heroOrb.parent as View, home)
        val controls = GlassPanelLayout(context)
        move(binding.startButton, controls)
        move(binding.stopButton, controls)
        home.addView(controls, gap())
        move(binding.statusText, home)

        val settings = pages[SETTINGS].getChildAt(0) as LinearLayout
        settings.addView(section("PERMISSIONS"))
        move(binding.overlayButton.parent as View, settings)
        move(binding.batteryButton.parent as View, settings)
        settings.addView(section("API KEYS"))
        move(binding.jevApiKeyInput.parent as View, settings)
        move(binding.youtubeApiKeyInput.parent as View, settings)
        move(binding.apiKeyInput.parent as View, settings)

        buildCommands(pages[0].getChildAt(0) as LinearLayout)
        // Share extra space after reserving room for the longer labels at 350dp.
        tabs.forEachIndexed { index, label ->
            val button = tabButtons[index]
            // Back to the compact bar: icon inline with the label on one 52dp row, glyphs for Commands and
            // Settings, the brand mark for Home, a bubble for Chat.
            button.setTextColor(0xFFEDEAF7.toInt())
            button.isAllCaps = false
            button.textSize = 12f
            button.gravity = Gravity.CENTER
            button.isSingleLine = true
            button.setPadding(0, 0, 0, 0)
            button.text = when (index) {
                0 -> "⌘ $label"
                SETTINGS -> "⚙ $label"
                else -> label
            }
            val icon = when (index) {
                CHAT -> R.drawable.ic_tab_chat
                HOME -> R.drawable.siz_brand_logo
                else -> null
            }
            if (icon != null) {
                val drawable = ContextCompat.getDrawable(context, icon)?.mutate()
                drawable?.setBounds(0, 0, px(22), px(22))
                button.setCompoundDrawablesRelative(drawable, null, null, null)
                button.compoundDrawablePadding = px(4)
            }
            button.contentDescription = "$label tab"
            button.setOnClickListener { select(index) }
            nav.addView(button, LinearLayout.LayoutParams(0, px(52), 1f).apply {
                if (index > 0) marginStart = px(5)
            })
        }
        root.addView(nav, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(px(16), px(5), px(16), px(8)) })
        context.onBackPressedDispatcher.addCallback(context, chatBack)
        context.lifecycle.addObserver(chat)
        select(savedState?.getInt("selectedTab", HOME) ?: HOME)
    }

    private fun move(view: View, into: LinearLayout) {
        (view.parent as? ViewGroup)?.removeView(view)
        into.addView(view, gap())
    }

    private fun gap(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = px(13) }

    private fun scrollPage(): ScrollView = ScrollView(context).apply {
        isFillViewport = true
        clipToPadding = false
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(12), px(20), px(28))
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

    private fun buildCommands(list: LinearLayout) {
        list.addView(section("${SkillCatalog.all.size} COMMAND RECIPES · AVAILABILITY VARIES"))
        SkillCatalog.all.groupBy { it.category }.forEach { (group, skills) ->
            val card = GlassPanelLayout(context)
            val label = section("${group.uppercase()} · ${skills.size}")
            val details = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
            var loaded = false
            label.setOnClickListener {
                if (!loaded) {
                    skills.forEach { skill ->
                        details.addView(TextView(context).apply {
                            text = "${skill.title}\n“${skill.example}”\n${skill.requirement}"
                            setTextColor(Color.WHITE)
                            textSize = 14f
                            setPadding(px(12), px(8), px(12), px(10))
                        })
                    }
                    loaded = true
                }
                details.visibility = if (details.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
            card.addView(label); card.addView(details); list.addView(card, gap())
        }

    }

    private fun select(index: Int) {
        if (selectedTab == CHAT && index != CHAT) chat.hideKeyboard()
        selectedTab = index
        pages.forEachIndexed { i, view -> view.visibility = if (i == index) View.VISIBLE else View.GONE }
        if (index == CHAT) chat.refresh()
        chatBack.isEnabled = index == CHAT && chat.hasOpenThread
        tabButtons.forEachIndexed { i, button ->
            button.alpha = if (i == index) 1f else .76f
            button.contentDescription = tabs[i] + " tab" + if (i == index) ", selected" else ""
        }
    }

    fun saveState(outState: Bundle) {
        outState.putInt("selectedTab", selectedTab)
        chat.saveState(outState)
    }

    private companion object {
        const val CHAT = 1
        const val HOME = 2
        const val SETTINGS = 3
    }
}
