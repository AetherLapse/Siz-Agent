package com.seekit.siz

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.animation.ValueAnimator
import android.content.Intent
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

/** The floating listener pill and answer sheet. */
class SizOverlayView(
    context: Context,
    private val onSubmit: (String) -> Unit,
    private val onFocusChanged: (Boolean) -> Unit,
    private val onToggle: () -> Unit,
    private val onDismiss: () -> Unit,
    private val onSpeak: (String) -> Unit = {},
) : LinearLayout(context) {

    // Cached: onMeasure runs repeatedly while the sheet animates.
    private val prefs = context.getSharedPreferences("siz", Context.MODE_PRIVATE)
    private val orb = VoiceOrbView(context)
    private val status = TextView(context)
    private val responseContent = LinearLayout(context)
    private val responseScroll = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(responseContent, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
    private val responsePanel = FlatGlassPanel(
        context, responseScroll, radiusDp = 28f, maxHeightDp = 380f, maxScreenFraction = .48f,
    )
    private val pillContent = LinearLayout(context)
    private val pillPanel = FlatGlassPanel(context, pillContent, radiusDp = 30f)
    private val contentPadding = dp(PANEL_PADDING_DP).toInt()
    private val toggle = BeamButton(context)
    private val confirmationRow = LinearLayout(context)
    private var confirmation: (() -> Unit)? = null
    internal var onConfirmationCancelled: (() -> Unit)? = null
    private var confirmationDeadline = 0L

    private val commandRow = LinearLayout(context)
    private val commandBubble = TextView(context)
    private var commandText = ""
    private var commandExpanded = false
    private val answerLabel = TextView(context)
    private val responseBody = TextView(context)
    private val accessory = LinearLayout(context)
    private var suggesting = false
    internal var onTyping: (() -> Unit)? = null
    private val disclaimer = TextView(context)
    private val iconRow = LinearLayout(context)
    private val confirmationLabel = TextView(context)
    private val inputRow = LinearLayout(context)
    private val input = EditText(context)
    private var expanded = false
    private var displayedText = ""
    private var backDispatcher: OnBackInvokedDispatcher? = null
    private var backCallback: OnBackInvokedCallback? = null

    // One red/black/white glass palette, shared with settings and chat.
    private val palette = SizTheme.palette(context)
    private val textPrimary = palette.textPrimary
    private val textSecondary = palette.textSecondary
    private val accent = palette.accent
    private val danger = palette.danger

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12f).toInt(), dp(7f).toInt(), dp(12f).toInt(), dp(7f).toInt())
        background = null
        elevation = 0f
        clipToPadding = false
        clipChildren = false
        setWillNotDraw(false)
        pillContent.apply {
            orientation = VERTICAL
            setPadding(contentPadding, contentPadding, contentPadding, contentPadding)
        }

        buildAnswerSheet()
        // Size the sheet to its content and let the scroll viewport constrain longer responses.
        addView(responsePanel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10f).toInt()
        })
        addView(pillPanel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(orb, LayoutParams(dp(48f).toInt(), dp(48f).toInt()))
        status.apply {
            text = "Listening"
            setTextColor(textPrimary)
            textSize = 15f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPaddingRelative(contentPadding / 2, 0, contentPadding / 2, 0)
        }
        header.addView(status, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        // The pill is attached while idle: a perpetual 20fps beam redraw
        // is pure battery cost. Static button in the overlay.
        toggle.animateBeam = false
        toggle.text = "Pause"
        toggle.textSize = 12f
        toggle.minimumHeight = dp(48f).toInt()
        toggle.contentDescription = "Pause Siz and cancel the current command"
        toggle.setOnClickListener { onToggle() }
        header.addView(toggle, LayoutParams(dp(72f).toInt(), LayoutParams.WRAP_CONTENT))
        header.addView(dismissButton(), LayoutParams(dp(48f).toInt(), LayoutParams.WRAP_CONTENT).apply {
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

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val available = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val pillDp = SizSettings.overlayPillWidthDp(
            prefs.getInt(SizSettings.OVERLAY_PILL_SIZE, SizSettings.DEFAULT_OVERLAY_PILL_SIZE)
        )
        pillPanel.layoutParams.width = available.coerceIn(0, dp(pillDp.toFloat()).toInt())
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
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
        // Space for the heading, two body lines, disclaimer, and action row at the default text size.
        responseScroll.minimumHeight = dp(176f).toInt()
        responseContent.apply {
            orientation = VERTICAL
            val padding = contentPadding + contentPadding / 2
            setPadding(padding, padding, padding, padding)
        }

        // User's command as a small top-right bubble, above progress and the final card.
        commandRow.apply {
            orientation = HORIZONTAL
            gravity = Gravity.END
            visibility = View.GONE
            setPadding(0, 0, 0, dp(8f).toInt())
        }
        commandBubble.apply {
            setTextColor(textPrimary)
            textSize = 13.5f
            gravity = Gravity.END
            maxLines = 3
            setPadding(dp(12f).toInt(), dp(7f).toInt(), dp(12f).toInt(), dp(7f).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16f)
                setColor(palette.bubble)
                setStroke(dp(1f).toInt(), palette.bubbleStroke)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (CommandBubble.isTruncatable(commandText)) {
                    commandExpanded = !commandExpanded
                    refreshCommandBubble()
                }
            }
        }
        commandRow.addView(commandBubble, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        responseContent.addView(commandRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        answerLabel.apply {
            setTextColor(accent)
            textSize = 12f
            letterSpacing = .1f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            setPadding(dp(4f).toInt(), 0, dp(8f).toInt(), 0)
            visibility = View.GONE
        }
        responseContent.addView(answerLabel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        responseBody.apply {
            setTextColor(textPrimary)
            textSize = 16.5f
            setLineSpacing(dp(4f), 1f)
            setPadding(dp(4f).toInt(), dp(8f).toInt(), dp(8f).toInt(), 0)
            setTextIsSelectable(true)
        }
        responseContent.addView(responseBody, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        responseContent.addView(accessory, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        disclaimer.apply {
            text = DEFAULT_DISCLAIMER
            setTextColor(textSecondary)
            textSize = 12f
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
            LayoutParams(dp(48f).toInt(), dp(48f).toInt()))
        iconRow.addView(iconButton(R.drawable.ic_siz_share, "Share the answer") { shareAnswer() },
            LayoutParams(dp(48f).toInt(), dp(48f).toInt()))
        iconRow.addView(iconButton(R.drawable.ic_siz_speaker, "Read the answer aloud") { onSpeak(displayedText) },
            LayoutParams(dp(48f).toInt(), dp(48f).toInt()))
        iconRow.addView(Space(context), LayoutParams(0, 1, 1f))
        iconRow.addView(iconButton(R.drawable.ic_siz_close, "Close the answer") { hideResponse() },
            LayoutParams(dp(48f).toInt(), dp(48f).toInt()))
        responseContent.addView(iconRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        confirmationLabel.apply {
            setTextColor(accent)
            textSize = 13f
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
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
        confirmationRow.addView(primaryButton("Confirm") {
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
                setColor(palette.input)
                setStroke(dp(1f).toInt(), palette.divider)
            }
            setPadding(dp(6f).toInt(), dp(3f).toInt(), dp(6f).toInt(), dp(3f).toInt())
        }
        inputRow.addView(iconButton(R.drawable.ic_siz_plus, "Back to voice") { setExpanded(false) },
            LayoutParams(dp(48f).toInt(), dp(48f).toInt()))
        input.apply {
            hint = "Ask Siz"
            setHintTextColor(textSecondary)
            setTextColor(textPrimary)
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
                setColor(palette.accentDeep)
            }
            setColorFilter(palette.onAccent)
            scaleType = ImageView.ScaleType.CENTER
            setPadding(dp(9f).toInt(), dp(9f).toInt(), dp(9f).toInt(), dp(9f).toInt())
            contentDescription = "Send this command"
            setOnClickListener { submit() }
        }
        inputRow.addView(mic, LayoutParams(dp(48f).toInt(), dp(48f).toInt()).apply {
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
        confirmationLabel.setTextColor(accent)
        confirmationLabel.visibility = View.VISIBLE
        confirmationRow.visibility = View.VISIBLE
        popIn(confirmationLabel)
        popIn(confirmationRow)
    }

    fun update(state: VoiceOrbView.State, label: String) {
        orb.setState(state)
        if (status.text != label) {
            status.text = label
            // Orb breathes out a touch while working/solving, settles listening.
            val target = when (state) {
                VoiceOrbView.State.WORKING, VoiceOrbView.State.SOLVING,
                VoiceOrbView.State.SEARCHING, VoiceOrbView.State.COMPOSING -> 1.07f
                else -> 1f
            }
            if (ValueAnimator.areAnimatorsEnabled()) {
                orb.animate().scaleX(target).scaleY(target).setDuration(320)
                    .setInterpolator(android.view.animation.Interpolator { SizTheme.springFraction(it) })
                    .start()
                status.alpha = 0f
                status.animate().alpha(1f).setDuration(220).start()
            }
        }
    }

    fun setAudioLevel(level: Float) = orb.setAudioLevel(level)

    private fun clearAccessory() {
        suggesting = false
        accessory.removeAllViews()
        responseBody.visibility = VISIBLE
    }

    fun resetSheet() {
        responsePanel.animate().cancel()
        clearAccessory()
        displayedText = ""
        commandText = ""
        commandExpanded = false
        refreshCommandBubble()
        responsePanel.visibility = GONE
    }

    /** Sets the command shown in the top-right bubble for the current progress/final card. */
    fun setCommand(command: String) {
        commandText = command.trim()
        commandExpanded = false
        refreshCommandBubble()
    }

    private fun refreshCommandBubble() {
        if (commandText.isBlank()) {
            commandRow.visibility = View.GONE
            return
        }
        commandBubble.text = CommandBubble.display(commandText, commandExpanded)
        commandBubble.contentDescription = "Your command: $commandText" +
            if (CommandBubble.isTruncatable(commandText)) ". Tap to ${if (commandExpanded) "collapse" else "expand"}." else ""
        commandRow.visibility = View.VISIBLE
    }

    fun cancelSuggestions() {
        if (suggesting) resetSheet()
    }

    fun showSuggestions(choices: List<String>, submit: (String) -> Unit) {
        if (expanded) return
        clearAccessory()
        suggesting = true
        commandRow.visibility = View.GONE
        answerLabel.visibility = GONE
        responseBody.text = "Try saying"
        responseBody.textSize = 16f
        responseBody.setTextColor(textPrimary)
        accessory.addView(SuggestionChips(context, choices, submit), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        disclaimer.visibility = GONE
        iconRow.visibility = GONE
        responseScroll.scrollTo(0, 0)
        revealResponse()
    }

    internal fun showDeviceResult(result: DeviceResult) {
        showResponse(result.summary, result.title)
        refreshCommandBubble()
        disclaimer.visibility = GONE
        responseBody.text = result.value
        responseBody.textSize = if (result.value.length <= 10) 30f else 19f
        val detail = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(4f).toInt(), dp(6f).toInt(), dp(4f).toInt(), dp(8f).toInt())
        }
        val accent = if (result.percent != null && result.percent <= 20) danger else this.accent
        result.percent?.let { percent ->
            detail.addView(android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = percent
                progressTintList = android.content.res.ColorStateList.valueOf(accent)
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x30FFFFFF)
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(10f).toInt()).apply { bottomMargin = dp(8f).toInt() })
        }
        detail.addView(TextView(context).apply {
            text = result.status
            textSize = 14f
            setTextColor(accent)
        })
        accessory.addView(detail, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun showPlayer(controller: android.media.session.MediaController?, fallback: String, provider: String?) {
        clearAccessory()
        refreshCommandBubble()
        responseBody.visibility = GONE
        disclaimer.visibility = GONE
        val card = NowPlayingCard(context, controller, fallback) { track, source ->
            val player = source ?: provider
            answerLabel.text = player ?: "Now playing"
            displayedText = "Playing: $track" + (player?.let { " on $it" } ?: "")
        }
        accessory.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        responseScroll.scrollTo(0, 0)
    }

    fun showProgress(message: String, append: Boolean = false) {
        if (message.isBlank()) return
        val plain = AnswerText.plain(
            if (append && displayedText.isNotBlank()) "$displayedText\n· $message" else message
        ).takeLast(4000)
        if (plain.isBlank()) return
        clearAccessory()
        cancelConfirmation()
        refreshCommandBubble()
        disclaimer.text = DEFAULT_DISCLAIMER
        answerLabel.visibility = View.GONE
        displayedText = plain
        responseBody.textSize = 14f
        responseBody.setTextColor(textPrimary)
        responseBody.text = styledAnswer(displayedText)
        iconRow.visibility = View.GONE
        disclaimer.visibility = View.VISIBLE
        revealResponse()
    }

    fun showResponse(message: String, title: String = "") {
        if (message.isBlank()) return
        val body = styledAnswer(message)
        if (body.isBlank()) return
        clearAccessory()
        cancelConfirmation()
        refreshCommandBubble()
        disclaimer.text = DEFAULT_DISCLAIMER
        displayedText = AnswerText.plain(message)
        responseBody.textSize = 16f
        responseBody.setTextColor(textPrimary)
        responseBody.text = body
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

    /** Generic list card: title, headline, tappable rows with an optional action button. */
    internal fun showListCard(card: SizListCard, onAction: (SizListRow) -> Unit) {
        clearAccessory()
        cancelConfirmation()
        refreshCommandBubble()
        displayedText = card.summary()
        answerLabel.text = card.title
        answerLabel.setTextColor(textSecondary)
        answerLabel.visibility = if (card.title.isBlank()) View.GONE else View.VISIBLE
        responseBody.textSize = 16f
        responseBody.setTextColor(textPrimary)
        responseBody.text = card.headline.ifBlank { card.emptyText }
        responseBody.visibility = if (responseBody.text.isBlank()) View.GONE else View.VISIBLE
        val list = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(0, dp(6f).toInt(), 0, dp(2f).toInt())
        }
        card.rows.take(12).forEach { row ->
            val rowView = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52f).toInt()
                setPadding(dp(4f).toInt(), dp(6f).toInt(), dp(4f).toInt(), dp(6f).toInt())
                if (row.action != SizRowAction.None) {
                    isClickable = true
                    isFocusable = true
                    contentDescription = listOf(row.title, row.subtitle, row.actionLabel.orEmpty())
                        .filter { it.isNotBlank() }.joinToString(". ")
                    setOnClickListener { onAction(row) }
                }
            }
            val texts = LinearLayout(context).apply { orientation = VERTICAL }
            texts.addView(TextView(context).apply {
                text = row.title
                setTextColor(textPrimary)
                textSize = 15f
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            if (row.subtitle.isNotBlank()) texts.addView(TextView(context).apply {
                text = row.subtitle
                setTextColor(textSecondary)
                textSize = 13f
                setPadding(0, dp(2f).toInt(), 0, 0)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            rowView.addView(texts, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            val actionLabel = row.actionLabel
            if (actionLabel != null && row.action != SizRowAction.None) {
                rowView.addView(ghostButton(actionLabel, accent) { onAction(row) },
                    LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                        marginStart = dp(8f).toInt()
                    })
            }
            list.addView(rowView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        accessory.addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        disclaimer.text = card.footer.ifBlank { DEFAULT_DISCLAIMER }
        disclaimer.visibility = View.VISIBLE
        iconRow.visibility = View.VISIBLE
        responseScroll.scrollTo(0, 0)
        revealResponse()
    }

    fun hideResponse() {
        cancelConfirmation()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            clearAccessory()
            responsePanel.visibility = View.GONE
            displayedText = ""
            return
        }
        responsePanel.animate().alpha(0f).translationY(dp(14f)).scaleX(.98f).scaleY(.98f)
            .setDuration(170).withEndAction {
                clearAccessory()
                responsePanel.visibility = View.GONE
                responsePanel.alpha = 1f
                responsePanel.translationY = 0f
                responsePanel.scaleX = 1f
                responsePanel.scaleY = 1f
                displayedText = ""
            }.start()
    }

    /**
     * Spring entrance: the sheet rises with a soft overshoot while its rows
     * stagger in (command bubble, label, body, accessory, actions).
     * Reduced motion (animators disabled system-wide) shows it instantly.
     */
    private fun revealResponse() {
        responsePanel.animate().cancel()
        if (responsePanel.visibility == View.VISIBLE) {
            responsePanel.alpha = 1f
            responsePanel.translationY = 0f
            responsePanel.scaleX = 1f
            responsePanel.scaleY = 1f
            return
        }
        responsePanel.visibility = View.VISIBLE
        if (!ValueAnimator.areAnimatorsEnabled()) {
            responsePanel.alpha = 1f
            responsePanel.translationY = 0f
            return
        }
        responsePanel.alpha = 0f
        responsePanel.translationY = dp(22f)
        responsePanel.scaleX = .96f
        responsePanel.scaleY = .96f
        responsePanel.pivotY = 0f
        val spring = android.view.animation.Interpolator { SizTheme.springFraction(it) }
        responsePanel.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(340).setInterpolator(spring).start()
        listOf(commandRow, answerLabel, responseBody, accessory, iconRow, confirmationRow)
            .filter { it.visibility == View.VISIBLE }
            .forEachIndexed { index, child ->
                child.animate().cancel()
                child.alpha = 0f
                child.translationY = dp(10f)
                child.animate().alpha(1f).translationY(0f)
                    .setStartDelay(40L + index * 45L).setDuration(300)
                    .setInterpolator(spring).start()
            }
    }

    /** Small spring pop used when confirmation appears inside the output box. */
    private fun popIn(view: View) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        view.alpha = 0f
        view.translationY = dp(8f)
        view.scaleX = .97f
        view.scaleY = .97f
        view.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(300)
            .setInterpolator(android.view.animation.Interpolator { SizTheme.springFraction(it) })
            .start()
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
        setOnTouchListener { view, event ->
            if (ValueAnimator.areAnimatorsEnabled()) {
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN ->
                        view.animate().scaleX(.88f).scaleY(.88f).setDuration(90).start()
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                        view.animate().scaleX(1f).scaleY(1f).setDuration(180)
                            .setInterpolator(android.view.animation.Interpolator { SizTheme.springFraction(it) })
                            .start()
                }
            }
            false
        }
    }

    private fun dismissButton() = TextView(context).apply {
        text = "✕"
        setTextColor(textSecondary)
        textSize = 17f
        minimumHeight = dp(48f).toInt()
        gravity = Gravity.CENTER
        contentDescription = "Dismiss Siz overlay; wake word stays ready"
        setOnClickListener { onDismiss() }
    }

    /** Filled red confirmation action inside the output box. */
    private fun primaryButton(label: String, click: () -> Unit) = TextView(context).apply {
        text = label
        setTextColor(palette.onAccent)
        textSize = 13.5f
        minimumHeight = dp(48f).toInt()
        letterSpacing = .04f
        gravity = Gravity.CENTER
        setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        setPadding(dp(20f).toInt(), 0, dp(20f).toInt(), 0)
        isClickable = true
        isFocusable = true
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(22f)
            setColor(palette.accentDeep)
        }
        setOnClickListener { click() }
    }

    private fun ghostButton(label: String, color: Int, click: () -> Unit) = TextView(context).apply {
        text = label
        setTextColor(color)
        textSize = 13f
        minimumHeight = dp(48f).toInt()
        letterSpacing = .06f
        gravity = Gravity.CENTER
        setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        setPadding(dp(16f).toInt(), 0, dp(16f).toInt(), 0)
        isClickable = true
        isFocusable = true
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(22f)
            setColor(palette.ghost)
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
        if (value) onTyping?.invoke()
        expanded = value
        inputRow.visibility = if (value) View.VISIBLE else View.GONE
        if (value) popIn(inputRow)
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
        const val DEFAULT_DISCLAIMER = "Siz can make mistakes — check anything important."
    }
}
