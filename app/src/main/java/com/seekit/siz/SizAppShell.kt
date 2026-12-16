package com.seekit.siz

import android.app.WallpaperManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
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
    val root = FrameLayout(context)
    private var refreshWallpaperBlur: (() -> Unit)? = null
    private val backdrop = wallpaperBackdrop()
    private val scrim = View(context).apply { setBackgroundColor(0xB30A0A0F.toInt()) }
    private val page = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val body = FrameLayout(context)
    private val navGlass = GlassSurface(context)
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
    private val defaultPlayerSubtitle = TextView(context).apply {
        textSize = 13f
        setTextColor(0xFFB9B6C4.toInt())
    }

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
        settings.addView(section("GLASS"))
        settings.addView(glassSwitch(
            "SDF refraction",
            "Lens warp along the rim of in-app glass.",
            GlassPrefs.sdfEnabled(context),
        ) { enabled ->
            GlassPrefs.setSdfEnabled(context, enabled)
            if (enabled) navGlass.setRefractionScale() else navGlass.setRefractionScale(0f)
        }, gap())
        settings.addView(glassSwitch(
            "Live blur behind",
            "Softens the wallpaper behind the in-app glass.",
            GlassPrefs.liveBlurEnabled(context),
            supported = refreshWallpaperBlur != null,
        ) { enabled ->
            GlassPrefs.setLiveBlurEnabled(context, enabled)
            refreshWallpaperBlur?.invoke()
        }, gap())
        settings.addView(section("MUSIC"))
        settings.addView(defaultPlayerRow(), gap().apply { height = px(76) })
        settings.addView(section("API KEYS"))
        move(binding.jevApiKeyInput.parent as View, settings)
        move(binding.youtubeApiKeyInput.parent as View, settings)
        move(binding.apiKeyInput.parent as View, settings)

        buildCommands(pages[0].getChildAt(0) as LinearLayout)
        // Icons only, no labels: four tabs at 350dp have ~72dp each, and text never fit without shrinking to
        // a size that looked wrong. The selected tab gets the white BeamButton-style pill behind its icon.
        navGlass.apply {
            setCornerRadius(px(32).toFloat())
            setTint(0x1FFFFFFF)
            setBlurSigma(px(14).toFloat())
            setRefractionHeight(px(18).toFloat())
            if (!GlassPrefs.sdfEnabled(context)) setRefractionScale(0f)
            setBackdropProvider { captureBackdrop(rootView) }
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

    private fun wallpaperBackdrop() = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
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

    private fun defaultPlayerRow() = LiquidGlassView(context).apply {
        cornerRadius = px(20).toFloat()
        glassTint = 0x2AFFFFFF
        enableDynamicBackground = true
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
    ) = GlassPanelLayout(context).apply {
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
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            tooltipText = description
        })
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
        if (index == SETTINGS) {
            defaultPlayerSubtitle.text = MusicPrefs.defaultPlayer(context)?.label ?: MusicPrefs.ASK_EVERY_TIME
        }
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
