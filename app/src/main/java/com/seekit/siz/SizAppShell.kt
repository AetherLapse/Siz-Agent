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
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView
import com.seekit.siz.databinding.ActivityMainBinding

/** Reuse existing bound controls; home is the initial tab. */
class SizAppShell(
    private val context: AppCompatActivity,
    private val binding: ActivityMainBinding,
    savedState: Bundle?,
) {
    private val density = context.resources.displayMetrics.density
    private fun px(value: Int) = (value * density).toInt()
    // The page sits on the phone's own wallpaper, blurred, instead of a flat black fill. That is what gives the
    // glass surfaces something to sit on - over #09090B they had nothing to refract and read as grey slabs.
    val root = FrameLayout(context)
    private val backdrop = android.widget.ImageView(context).apply {
        scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        runCatching {
            setImageDrawable(android.app.WallpaperManager.getInstance(context).drawable)
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            setRenderEffect(
                android.graphics.RenderEffect.createBlurEffect(
                    42f * context.resources.displayMetrics.density,
                    42f * context.resources.displayMetrics.density,
                    android.graphics.Shader.TileMode.CLAMP,
                ),
            )
        }
    }
    private val scrim = View(context).apply { setBackgroundColor(0xB30A0A0F.toInt()) }
    private val page = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val body = FrameLayout(context)
    // Real liquid glass for the bar, with almost no tint: the old GlassPanelLayout painted an opaque dark
    // surface (#F02B2D33 -> #F0121318), which is the "black background" that made it read as a slab.
    private val navGlass = LiquidGlassView(context)
    private val navRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(8), px(8), px(8), px(8))
    }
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
    private val tabIcons = Array(tabs.size) { ImageView(context) }
    private val tabFrames = Array(tabs.size) { FrameLayout(context) }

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
        // The logo / wordmark / version pill row is gone: it pushed every page down and told the user nothing
        // they did not already know. The pages start at the top edge now.
        runCatching { original.removeViewAt(0) }
        root.addView(backdrop, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(scrim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(page, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        page.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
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
        // Icons only, no labels: four tabs at 350dp have ~72dp each, and text never fit without shrinking to
        // a size that looked wrong. The selected tab gets the white BeamButton-style pill behind its icon.
        navGlass.apply {
            cornerRadius = px(32).toFloat()
            material = GlassMaterial.REGULAR
            glassTint = 0x1FFFFFFF
            refractionHeight = px(18).toFloat()
            bevelWidth = px(24).toFloat()
            dispersionStrength = 0.07f
            enableSensorHighlight = true
            enableAdaptiveTint = true
            enableDynamicBackground = true
            clipChildren = false
        }
        navGlass.addView(navRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(62), Gravity.CENTER))
        tabs.forEachIndexed { index, label ->
            val frame = tabFrames[index]
            frame.contentDescription = "$label tab"
            val icon = tabIcons[index].apply {
                setImageResource(
                    when (index) {
                        0 -> R.drawable.ic_tab_commands
                        CHAT -> R.drawable.ic_tab_chat
                        HOME -> R.drawable.ic_tab_home
                        else -> R.drawable.ic_tab_settings
                    },
                )
                imageTintList = ColorStateList.valueOf(TAB_ICON_IDLE)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            frame.addView(icon, FrameLayout.LayoutParams(px(29), px(29), Gravity.CENTER))
            frame.setOnClickListener { select(index) }
            navRow.addView(frame, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        page.addView(
            navGlass,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(62 + 16)).apply {
                setMargins(px(16), px(4), px(16), px(10))
            },
        )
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
        tabFrames.forEachIndexed { i, frame ->
            val active = i == index
            frame.background = if (active) {
                GradientDrawable().apply {
                    setColor(0xFFFAFAFC.toInt())
                    cornerRadius = px(26).toFloat()
                }
            } else null
            tabIcons[i].imageTintList = ColorStateList.valueOf(if (active) TAB_ICON_ACTIVE else TAB_ICON_IDLE)
            frame.setPadding(if (active) px(6) else 0, px(6), if (active) px(6) else 0, px(6))
            frame.contentDescription = tabs[i] + " tab" + if (active) ", selected" else ""
        }
    }

    fun saveState(outState: Bundle) {
        outState.putInt("selectedTab", selectedTab)
        chat.saveState(outState)
    }

    private companion object {
        const val TAB_ICON_IDLE = 0xFFEDEAF7.toInt()
        const val TAB_ICON_ACTIVE = 0xFF111115.toInt()
        const val CHAT = 1
        const val HOME = 2
        const val SETTINGS = 3
    }
}
