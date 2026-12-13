package com.seekit.siz

import android.animation.LayoutTransition
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView

/**
 * The floating Siz surface.
 *
 * Two pieces, deliberately different in material:
 *  - the pill with the orb (status, pause, dismiss) keeps its glass and its beam — that part works
 *  - the answer sheet is a flat near-black card with large type, a quiet disclaimer and an icon row, modelled on
 *    the assistant overlays people already use on their phones instead of a 2019 chat bubble
 */
class SizOverlayView(
    context: Context,
    private val onSubmit: (String) -> Unit,
    private val onFocusChanged: (Boolean) -> Unit,
    private val onToggle: () -> Unit,
    private val onDismiss: () -> Unit,
    private val onSpeak: (String) -> Unit = {},
) : LinearLayout(context) {

    private val orb = VoiceOrbView(context)
    private val status = TextView(context)
    private val responseContent = LinearLayout(context)
    private val responseScroll = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(responseContent, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
    private val responsePanel = GlassPanel(context, responseScroll, dp(28f), 0x33000000)
    private val pillGlow = GlowFrame(context)
    private val pillContent = LinearLayout(context)
    private val pillPanel = GlassPanel(context, pillContent, dp(30f), 0x26000000)
    private val contentPadding = dp(PANEL_PADDING_DP).toInt()
    private val toggle = BeamButton(context)
    private val confirmationRow = LinearLayout(context)
    private var confirmation: (() -> Unit)? = null
    internal var onConfirmationCancelled: (() -> Unit)? = null
    private var confirmationDeadline = 0L

    private val answerLabel = TextView(context)
    private val responseBody = TextView(context)
    private val disclaimer = TextView(context)
    private val iconRow = LinearLayout(context)
    private val confirmationLabel = TextView(context)
    private val inputRow = LinearLayout(context)
    private val input = EditText(context)
    private var expanded = false
    private var displayedText = ""
    private var backDispatcher: OnBackInvokedDispatcher? = null
    private var backCallback: OnBackInvokedCallback? = null

    private val ink = Color.rgb(0x1B, 0x1B, 0x1F)
    private val textPrimary = Color.rgb(0xE8, 0xE6, 0xE3)
    private val textSecondary = Color.rgb(0x9A, 0xA0, 0xA6)
    private val mint = Color.rgb(0x8D, 0xDF, 0xD3)
    private val amber = Color.rgb(0xFF, 0xD1, 0x66)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12f).toInt(), dp(7f).toInt(), dp(12f).toInt(), dp(7f).toInt())
        background = null
        elevation = 0f
        clipToPadding = false
        clipChildren = false
        setWillNotDraw(false)
        layoutTransition = LayoutTransition().apply {
            setDuration(240)
            enableTransitionType(LayoutTransition.CHANGING)
        }
        pillContent.apply {
            orientation = VERTICAL
            setPadding(contentPadding, contentPadding, contentPadding, contentPadding)
        }

        buildAnswerSheet()
        // The sheet absorbs any height lost to the window limit, leaving room for the pill.
        addView(responsePanel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 1f).apply {
            bottomMargin = dp(10f).toInt()
        })
        pillGlow.setPadding(0, 0, 0, contentPadding / 2)
        pillGlow.addView(pillPanel, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(pillGlow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(orb, LayoutParams(dp(48f).toInt(), dp(48f).toInt()))
        status.apply {
            text = "Listening"
            setTextColor(Color.WHITE)
            setShadowLayer(dp(4f), 0f, dp(1f), 0xCC000000.toInt())
            textSize = 15f
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPaddingRelative(contentPadding / 2, 0, contentPadding / 2, 0)
        }
        header.addView(status, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        toggle.text = "Pause"
        toggle.textSize = 12f
        toggle.minimumHeight = dp(48f).toInt()
        toggle.contentDescription = "Pause Siz and cancel the current command"
        toggle.setOnClickListener { onToggle() }
        header.addView(toggle, LayoutParams(dp(72f).toInt(), LayoutParams.WRAP_CONTENT))
        header.addView(dismissButton(), LayoutParams(dp(40f).toInt(), LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(4f).toInt()
        })
        pillContent.addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        buildInputRow()
        // Starts hidden: the pill is collapsed until the header is tapped, and a visible text row here made the
        // panel taller than its content in earlier builds.
        inputRow.visibility = View.GONE
        pillContent.addView(inputRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = contentPadding / 2
        })
        input.setOnEditorActionListener { _, _, _ -> submit(); true }
        header.setOnClickListener { setExpanded(!expanded) }
        contentDescription = "Siz voice status. Tap for text mode."
    }

    /**
     * The floating panel: our own GlassSurface, fed by a screenshot of whatever was on screen before the overlay
     * appeared.
     *
     * An overlay window cannot sample the app behind it — that is why the library panels always fell back to a
     * flat tint. The accessibility service takes one screenshot per session, and each panel crops its own region
     * out of it, so the blur, saturation and rim refraction run on real pixels.
     */
    private class GlassPanel(
        context: Context,
        private val content: View,
        private val radius: Float,
        private val tint: Int,
    ) : FrameLayout(context) {

        private val glass = GlassSurface(context)
        private var screenshot: Bitmap? = null
        /** Crop taken while the panel is at its resting geometry; the entrance animation must not move it. */
        private var cachedCrop: Bitmap? = null

        init {
            glass.setCornerRadius(radius)
            glass.setTint(tint)
            glass.setSaturation(2.2f)
            glass.setBrightness(1.35f)
            glass.setSpecularStrength(0.9f)
            glass.setBackdropProvider { cropFor(glass) }
            glass.addView(content, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(glass, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        fun setScreenshot(bitmap: Bitmap?) {
            screenshot = bitmap
            cachedCrop = null
            glass.invalidate()
            invalidate()
        }

        /**
         * Crops now, while the panel sits at its final position. Called before the entrance animation starts,
         * because once translationY and scale are applied `getLocationOnScreen` reports the animated rectangle
         * and the glass would sample the wrong part of the screen.
         */
        fun cacheCropNow() {
            cachedCrop = cropFor(glass)
            glass.invalidate()
        }

        /** Crops the full-screen shot to this panel's current position, then scales to the glass's working size. */
        private fun cropFor(view: View): Bitmap? {
            cachedCrop?.let { return it }
            val shot = screenshot ?: return null
            if (view.width <= 0 || view.height <= 0) return null
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            val x = location[0].coerceIn(0, (shot.width - 1).coerceAtLeast(0))
            val y = location[1].coerceIn(0, (shot.height - 1).coerceAtLeast(0))
            val width = minOf(view.width, shot.width - x)
            val height = minOf(view.height, shot.height - y)
            if (width <= 0 || height <= 0) return null
            return runCatching {
                val cropped = Bitmap.createBitmap(shot, x, y, width, height)
                Bitmap.createScaledBitmap(cropped, GlassMath.reducedSize(width), GlassMath.reducedSize(height), true)
            }.getOrNull()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            // Measure the content first so the backdrop and its foreground share exact bounds.
            content.measure(widthMeasureSpec, heightMeasureSpec)
            setMeasuredDimension(content.measuredWidthAndState, content.measuredHeightAndState)
            glass.measure(
                MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY),
            )
        }
    }

    /**
     * Soft light under the pill.
     *
     * Draws a radial gradient behind its child instead of a flat shadow, so the panel reads as emissive at the
     * bottom edge — the look the flat translucent bar never had. Alpha follows the assistant's state.
     */
    private class GlowFrame(context: Context) : FrameLayout(context) {

        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private var alphaFactor = 1f

        init {
            setWillNotDraw(false)
            clipChildren = false
            clipToPadding = false
        }

        fun setGlowStrength(value: Float) {
            if (alphaFactor == value) return
            alphaFactor = value.coerceIn(0f, 1f)
            invalidate()
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val radius = w * 0.34f
            val centerY = h * 0.88f
            paint.shader = android.graphics.RadialGradient(
                w / 2f, centerY, radius,
                intArrayOf(
                    adjust(0x2EB8FFD9, alphaFactor),
                    adjust(0x14A98BFF, alphaFactor),
                    0x00000000,
                ),
                floatArrayOf(0f, 0.55f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            super.onDraw(canvas)
        }

        private fun adjust(color: Int, factor: Float): Int {
            val a = ((color ushr 24) * factor).toInt().coerceIn(0, 255)
            return (a shl 24) or (color and 0x00FFFFFF)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) onDismiss()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT >= 33) {
            findOnBackInvokedDispatcher()?.let {
                val callback = OnBackInvokedCallback { onDismiss() }
                backDispatcher = it
                backCallback = callback
                it.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            }
        }
    }

    override fun onDetachedFromWindow() {
        if (Build.VERSION.SDK_INT >= 33) backCallback?.let { backDispatcher?.unregisterOnBackInvokedCallback(it) }
        backDispatcher = null
        backCallback = null
        super.onDetachedFromWindow()
    }

    // ---------------------------------------------------------------- answer sheet

    private fun buildAnswerSheet() {
        responsePanel.visibility = View.GONE
        responseContent.apply {
            orientation = VERTICAL
            val padding = contentPadding + contentPadding / 2
            setPadding(padding, padding, padding, padding)
        }

        answerLabel.apply {
            setTextColor(textSecondary)
            textSize = 11f
            letterSpacing = .1f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            setPadding(dp(4f).toInt(), 0, dp(8f).toInt(), 0)
            visibility = View.GONE
        }
        responseContent.addView(answerLabel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        responseBody.apply {
            setTextColor(textPrimary)
            textSize = 16f
            setLineSpacing(dp(3.5f), 1f)
            setPadding(dp(4f).toInt(), dp(8f).toInt(), dp(8f).toInt(), 0)
            setTextIsSelectable(true)
        }
        responseContent.addView(responseBody, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        disclaimer.apply {
            text = "Siz can make mistakes — check anything important."
            setTextColor(textSecondary)
            textSize = 11f
            setLineSpacing(dp(2f), 1f)
            setPadding(dp(4f).toInt(), dp(12f).toInt(), dp(8f).toInt(), 0)
        }
        responseContent.addView(disclaimer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        iconRow.apply {
            orientation = HORIZONTAL
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(0, dp(2f).toInt(), 0, 0)
        }
        iconRow.addView(iconButton(R.drawable.ic_siz_copy, "Copy the answer") { copyAnswer() },
            LayoutParams(dp(44f).toInt(), dp(44f).toInt()))
        iconRow.addView(iconButton(R.drawable.ic_siz_share, "Share the answer") { shareAnswer() },
            LayoutParams(dp(44f).toInt(), dp(44f).toInt()))
        iconRow.addView(iconButton(R.drawable.ic_siz_speaker, "Read the answer aloud") { onSpeak(displayedText) },
            LayoutParams(dp(44f).toInt(), dp(44f).toInt()))
        iconRow.addView(Space(context), LayoutParams(0, 1, 1f))
        iconRow.addView(iconButton(R.drawable.ic_siz_close, "Close the answer") { hideResponse() },
            LayoutParams(dp(44f).toInt(), dp(44f).toInt()))
        responseContent.addView(iconRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        confirmationLabel.apply {
            setTextColor(amber)
            textSize = 13f
            setPadding(dp(4f).toInt(), dp(2f).toInt(), dp(8f).toInt(), 0)
            visibility = View.GONE
        }
        responseContent.addView(confirmationLabel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        confirmationRow.apply {
            orientation = HORIZONTAL
            gravity = Gravity.END
            visibility = View.GONE
            setPadding(0, dp(2f).toInt(), dp(4f).toInt(), dp(4f).toInt())
        }
        confirmationRow.addView(ghostButton("Cancel", textSecondary) {
            cancelConfirmation()
            showResponse("Cancelled. Nothing was sent or changed.")
            onConfirmationCancelled?.invoke()
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10f).toInt() })
        confirmationRow.addView(ghostButton("Confirm", mint) {
            val action = confirmation
            val fresh = android.os.SystemClock.elapsedRealtime() <= confirmationDeadline
            cancelConfirmation()
            if (fresh && action != null) action() else showResponse("Confirmation expired. Ask again.")
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        responseContent.addView(confirmationRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    // ---------------------------------------------------------------- input pill

    private fun buildInputRow() {
        inputRow.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(26f)
                setColor(Color.rgb(0x26, 0x26, 0x2B))
            }
            setPadding(dp(6f).toInt(), dp(3f).toInt(), dp(6f).toInt(), dp(3f).toInt())
        }
        inputRow.addView(iconButton(R.drawable.ic_siz_plus, "Back to voice") { setExpanded(false) },
            LayoutParams(dp(40f).toInt(), dp(48f).toInt()))
        input.apply {
            hint = "Ask Siz"
            setHintTextColor(Color.rgb(0x8C, 0x8F, 0x9A))
            setTextColor(Color.WHITE)
            setSingleLine(true)
            setBackgroundColor(Color.TRANSPARENT)
            textSize = 16f
            minimumHeight = dp(48f).toInt()
            setPadding(dp(6f).toInt(), 0, dp(6f).toInt(), 0)
            contentDescription = "Type a command for Siz"
        }
        inputRow.addView(input, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val mic = ImageButton(context).apply {
            setImageResource(R.drawable.ic_siz_mic)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(textPrimary)
            }
            scaleType = ImageView.ScaleType.CENTER
            setPadding(dp(9f).toInt(), dp(9f).toInt(), dp(9f).toInt(), dp(9f).toInt())
            contentDescription = "Send this command"
            setOnClickListener { submit() }
        }
        inputRow.addView(mic, LayoutParams(dp(40f).toInt(), dp(40f).toInt()).apply {
            marginStart = dp(4f).toInt()
        })
    }

    // ---------------------------------------------------------------- public API

    fun setPaused(paused: Boolean) {
        toggle.text = if (paused) "Resume" else "Pause"
        toggle.contentDescription = if (paused) "Resume Siz" else "Pause Siz and cancel the current command"
    }

    fun cancelConfirmation() {
        confirmation = null
        confirmationRow.visibility = View.GONE
        confirmationLabel.visibility = View.GONE
    }

    fun showConfirmation(message: String, action: () -> Unit) {
        showResponse(message, "")
        confirmation = action
        confirmationDeadline = android.os.SystemClock.elapsedRealtime() + 30_000
        confirmationLabel.text = "Waiting for your confirmation · 30s"
        confirmationLabel.setTextColor(amber)
        confirmationLabel.visibility = View.VISIBLE
        confirmationRow.visibility = View.VISIBLE
    }

    fun update(state: VoiceOrbView.State, label: String) {
        orb.setState(state)
        status.text = label
        // The halo brightens while Siz is working and settles when idle, so the panel looks alive rather than static.
        pillGlow.setGlowStrength(
            when (state) {
                VoiceOrbView.State.LISTENING,
                VoiceOrbView.State.SEARCHING,
                VoiceOrbView.State.WORKING,
                VoiceOrbView.State.CONNECTING,
                VoiceOrbView.State.SOLVING,
                VoiceOrbView.State.COMPOSING,
                -> 1f
                VoiceOrbView.State.BREATHING -> 0.55f
            },
        )
    }


    /**
     * Entrance: the orb rises from the bottom edge and the panel grows out of it.
     *
     * The overlay used to appear fully formed, which read as a glitch on a home screen. Pivot is the orb's
     * centre so the pill looks like it unfolds from the ball rather than scaling around its middle.
     */
    fun playEntrance() {
        post {
            if (width == 0) return@post
            // Freeze the backdrop crops first: after the transform is applied the screen rectangle is wrong.
            (pillPanel as? GlassPanel)?.cacheCropNow()
            (responsePanel as? GlassPanel)?.cacheCropNow()
            pivotX = dp(34f)
            pivotY = height.toFloat() / 2f
            translationY = dp(56f)
            alpha = 0f
            scaleX = .62f
            scaleY = .62f
            animate()
                .translationY(0f)
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(360L)
                .setInterpolator(android.view.animation.OvershootInterpolator(.85f))
                .start()
        }
    }

    /** Exit: collapse back toward the orb and drop away, then hand control to [onEnd]. */
    fun playExit(onEnd: () -> Unit) {
        // Fade only: moving it down pushed the pill past the window edge, where it stayed visible as a ghost
        // until the window was removed.
        animate().cancel()
        translationY = 0f
        scaleX = 1f
        scaleY = 1f
        animate()
            .alpha(0f)
            .setDuration(140L)
            .withEndAction {
                alpha = 1f
                onEnd()
            }
            .start()
    }

    fun setAudioLevel(level: Float) = orb.setAudioLevel(level)

    /** Feeds the pre-overlay screenshot to both panels so the glass refracts the real screen. */
    fun setScreenshot(bitmap: android.graphics.Bitmap?) {
        (responsePanel as? GlassPanel)?.setScreenshot(bitmap)
        (pillPanel as? GlassPanel)?.setScreenshot(bitmap)
        post {
            (responsePanel as? GlassPanel)?.cacheCropNow()
            (pillPanel as? GlassPanel)?.cacheCropNow()
        }
        invalidate()
    }

    fun showProgress(message: String, append: Boolean = false) {
        if (message.isBlank()) return
        cancelConfirmation()
        answerLabel.visibility = View.GONE
        displayedText = AnswerText.plain(
            if (append && displayedText.isNotBlank()) "$displayedText\n· $message" else message
        ).takeLast(4000)
        responseBody.textSize = 14f
        responseBody.setTextColor(Color.rgb(0xD8, 0xD6, 0xD3))
        responseBody.text = styledAnswer(displayedText)
        iconRow.visibility = View.GONE
        disclaimer.visibility = View.VISIBLE
        revealResponse()
    }

    fun showResponse(message: String, title: String = "") {
        if (message.isBlank()) return
        cancelConfirmation()
        displayedText = AnswerText.plain(message)
        responseBody.setShadowLayer(dp(5f), 0f, dp(1f), 0xCC000000.toInt())
        responseBody.textSize = 16f
        responseBody.setTextColor(textPrimary)
        responseBody.text = styledAnswer(message)
        responseScroll.scrollTo(0, 0)
        val clean = title.trim().removePrefix("SIZ ·").replace("·", "").trim()
        if (clean.isNotBlank() && !clean.equals("RESPONSE", true) && !clean.equals("WORKING", true)) {
            answerLabel.text = clean.lowercase().replaceFirstChar { it.uppercase() }
            answerLabel.setTextColor(
                if (clean.contains("COULDN", true) || clean.contains("FAIL", true)) Color.rgb(0xFF, 0x8A, 0x8A)
                else textSecondary
            )
            answerLabel.visibility = View.VISIBLE
        } else answerLabel.visibility = View.GONE
        disclaimer.visibility = View.VISIBLE
        iconRow.visibility = View.VISIBLE
        revealResponse()
    }

    fun hideResponse() {
        cancelConfirmation()
        responsePanel.animate().alpha(0f).translationY(dp(14f)).setDuration(180).withEndAction {
            responsePanel.visibility = View.GONE
            responsePanel.alpha = 1f
            responsePanel.translationY = 0f
            displayedText = ""
        }.start()
    }

    private fun revealResponse() {
        responsePanel.animate().cancel()
        responsePanel.alpha = 1f
        responsePanel.translationY = 0f
        if (responsePanel.visibility == View.VISIBLE) return
        responsePanel.alpha = 0f
        responsePanel.translationY = dp(18f)
        responsePanel.visibility = View.VISIBLE
        responsePanel.animate().alpha(1f).translationY(0f).setDuration(260).start()
    }

    // ---------------------------------------------------------------- helpers

    private fun copyAnswer() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Siz response", displayedText))
    }

    private fun shareAnswer() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, displayedText)
        }
        runCatching {
            context.startActivity(Intent.createChooser(send, "Share Siz answer").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    private fun iconButton(drawable: Int, description: String, click: () -> Unit) = ImageButton(context).apply {
        setImageResource(drawable)
        background = null
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(11f).toInt(), dp(11f).toInt(), dp(11f).toInt(), dp(11f).toInt())
        contentDescription = description
        setOnClickListener { click() }
    }

    private fun dismissButton() = TextView(context).apply {
        text = "✕"
        setTextColor(Color.rgb(0xD8, 0xD6, 0xD3))
        textSize = 17f
        minimumHeight = dp(48f).toInt()
        gravity = Gravity.CENTER
        contentDescription = "Dismiss Siz overlay; wake word stays ready"
        setOnClickListener { onDismiss() }
    }

    private fun ghostButton(label: String, color: Int, click: () -> Unit) = TextView(context).apply {
        text = label
        setTextColor(color)
        textSize = 13f
        minimumHeight = dp(44f).toInt()
        letterSpacing = .06f
        gravity = Gravity.CENTER
        setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        setPadding(dp(16f).toInt(), 0, dp(16f).toInt(), 0)
        isClickable = true
        isFocusable = true
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(22f)
            setColor(0x14FFFFFF)
        }
        setOnClickListener { click() }
    }

    private fun submit() {
        val value = input.text.toString().trim()
        if (value.isNotEmpty()) {
            input.text.clear()
            onSubmit(value)
            setExpanded(false)
        }
    }

    private fun setExpanded(value: Boolean) {
        if (expanded == value) return
        expanded = value
        inputRow.visibility = if (value) View.VISIBLE else View.GONE
        onFocusChanged(value)
        if (value) {
            input.requestFocus()
            post {
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }
        } else {
            input.clearFocus()
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(windowToken, 0)
        }
    }

    /**
     * Renders the planner's Markdown as structured text: bold stays bold, bullets get a hanging indent so long
     * items wrap under the text instead of under the dot, and blank lines become paragraph gaps.
     */
    private fun styledAnswer(raw: String): CharSequence {
        val rows = AnswerText.rows(raw)
        if (rows.isEmpty()) return AnswerText.plain(raw)
        val builder = android.text.SpannableStringBuilder()
        rows.forEachIndexed { index, row ->
            if (index > 0) builder.append('\n')
            if (row.text.isEmpty()) return@forEachIndexed
            val start = builder.length
            if (row.bullet) builder.append("· ")
            builder.append(row.text)
            val indent = dp(12f).toInt()
            if (row.bullet) {
                builder.setSpan(android.text.style.LeadingMarginSpan.Standard(0, indent),
                    start, builder.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            val offset = if (row.bullet) 2 else 0
            row.bold.forEach { range ->
                val s = start + offset + range.first
                val e = start + offset + range.last + 1
                if (e <= builder.length) {
                    builder.setSpan(android.text.style.StyleSpan(Typeface.BOLD), s, e,
                        android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        return builder
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density

    private companion object {
        const val PANEL_PADDING_DP = 12f
    }
}
