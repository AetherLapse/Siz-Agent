package com.seekit.siz

import android.animation.LayoutTransition
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView

class SizOverlayView(
    context: Context,
    private val onSubmit: (String) -> Unit,
    private val onFocusChanged: (Boolean) -> Unit,
    private val onToggle: () -> Unit,
    private val onDismiss: () -> Unit,
) : LinearLayout(context) {
    private val orb = VoiceOrbView(context)
    private val status = TextView(context)
    private val responsePanel = GlassPanelLayout(context)
    private val pillPanel = GlassPanelLayout(context)
    private val toggle = BeamButton(context)
    private val confirmationRow = LinearLayout(context)
    private var confirmation: (() -> Unit)? = null
    private var confirmationDeadline = 0L
    private val responseEyebrow = TextView(context)
    private val responseBody = TextView(context)
    private val responseActions = LinearLayout(context)
    private val inputRow = LinearLayout(context)
    private val input = EditText(context)
    private var expanded = false
    private var displayedText = ""
    private var backDispatcher: OnBackInvokedDispatcher? = null
    private var backCallback: OnBackInvokedCallback? = null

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
        pillPanel.useOverlayGlass()
        responsePanel.useOverlayGlass()

        buildResponsePanel()
        addView(responsePanel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12f).toInt()
        })
        addView(pillPanel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val header = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(orb, LayoutParams(dp(48f).toInt(), dp(48f).toInt()))
        status.apply {
            text = "Listening"
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f).toInt(), 0, dp(10f).toInt(), 0)
        }
        header.addView(status, LayoutParams(0, dp(48f).toInt(), 1f))
        toggle.text = "Pause"
        toggle.textSize = 12f
        toggle.contentDescription = "Pause Siz and cancel the current command"
        toggle.setOnClickListener { onToggle() }
        header.addView(toggle, LayoutParams(dp(72f).toInt(), dp(48f).toInt()))
        header.addView(actionButton("×") { onDismiss() }.apply {
            contentDescription = "Dismiss Siz overlay; wake word stays ready"
            textSize = 20f
        }, LayoutParams(dp(42f).toInt(), dp(48f).toInt()).apply { marginStart = dp(6f).toInt() })
        pillPanel.addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        inputRow.orientation = HORIZONTAL
        inputRow.gravity = Gravity.CENTER_VERTICAL
        inputRow.visibility = View.GONE
        input.apply {
            hint = "Message Siz"
            setHintTextColor(Color.rgb(135, 135, 145))
            setTextColor(Color.WHITE)
            setSingleLine(true)
            setBackgroundColor(Color.TRANSPARENT)
            textSize = 15f
            contentDescription = "Type a command for Siz"
        }
        inputRow.addView(input, LayoutParams(0, dp(48f).toInt(), 1f))
        val send = actionButton("Send") { submit() }
        inputRow.addView(send, LayoutParams(dp(78f).toInt(), dp(42f).toInt()))
        pillPanel.addView(inputRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        input.setOnEditorActionListener { _, _, _ -> submit(); true }
        header.setOnClickListener { setExpanded(!expanded) }
        contentDescription = "Siz voice status. Tap for text mode."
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

    private fun buildResponsePanel() {
        responsePanel.apply {
            orientation = VERTICAL
            visibility = View.GONE
            setPadding(dp(14f).toInt(), dp(12f).toInt(), dp(14f).toInt(), dp(11f).toInt())
        }
        responseEyebrow.apply {
            text = "SIZ"
            setTextColor(Color.rgb(184, 169, 255))
            textSize = 11f
            letterSpacing = .16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        responseBody.apply {
            setTextColor(Color.rgb(243, 241, 255))
            textSize = 14.5f
            setLineSpacing(dp(2f), 1f)
            setPadding(0, dp(7f).toInt(), 0, dp(7f).toInt())
            maxHeight = dp(250f).toInt()
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            movementMethod = android.text.method.ScrollingMovementMethod.getInstance()
            setTextIsSelectable(true)
        }
        responseActions.apply {
            orientation = HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val copy = actionButton("Copy") {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Siz response", displayedText))
            it.text = "Copied"
            it.postDelayed({ it.text = "Copy" }, 1_200)
        }
        val close = actionButton("Close") { hideResponse() }
        responseActions.addView(Space(context), LayoutParams(0, 1, 1f))
        responseActions.addView(copy, LayoutParams(dp(74f).toInt(), dp(38f).toInt()))
        responseActions.addView(close, LayoutParams(dp(74f).toInt(), dp(38f).toInt()).apply {
            marginStart = dp(7f).toInt()
        })
        responsePanel.addView(responseEyebrow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        responsePanel.addView(responseBody, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        responsePanel.addView(responseActions, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        confirmationRow.orientation = HORIZONTAL
        confirmationRow.visibility = View.GONE
        confirmationRow.addView(actionButton("Cancel") {
            cancelConfirmation()
            showResponse("Cancelled. Nothing was sent or changed.")
        }, LayoutParams(0, dp(48f).toInt(), 1f))
        confirmationRow.addView(actionButton("Confirm") {
            val action = confirmation
            val fresh = android.os.SystemClock.elapsedRealtime() <= confirmationDeadline
            cancelConfirmation()
            if (fresh && action != null) action() else showResponse("Confirmation expired. Ask again.")
        }, LayoutParams(0, dp(48f).toInt(), 1f).apply { marginStart = dp(8f).toInt() })
        responsePanel.addView(confirmationRow)
    }

    fun setPaused(paused: Boolean) {
        toggle.text = if (paused) "Resume" else "Pause"
        toggle.contentDescription = if (paused) "Resume Siz" else "Pause Siz and cancel the current command"
    }

    fun cancelConfirmation() {
        confirmation = null
        confirmationRow.visibility = View.GONE
    }

    fun showConfirmation(message: String, action: () -> Unit) {
        showResponse(message, "SIZ · YOUR CONFIRMATION")
        confirmation = action
        confirmationDeadline = android.os.SystemClock.elapsedRealtime() + 30_000
        confirmationRow.visibility = View.VISIBLE
    }

    fun update(state: VoiceOrbView.State, label: String) {
        orb.setState(state)
        status.text = label
    }

    fun setAudioLevel(level: Float) = orb.setAudioLevel(level)

    fun showProgress(message: String, append: Boolean = false) {
        if (message.isBlank()) return
        cancelConfirmation()
        responseEyebrow.text = "SIZ · WORKING"
        val line = "• $message"
        displayedText = (if (append && displayedText.isNotBlank()) "$displayedText\n$line" else line).takeLast(4000)
        responseBody.text = displayedText
        responseActions.visibility = View.GONE
        revealResponse()
    }

    fun showResponse(message: String, title: String = "SIZ · RESPONSE") {
        if (message.isBlank()) return
        cancelConfirmation()
        responseEyebrow.text = title
        displayedText = message
        responseBody.text = message
        responseBody.scrollTo(0, 0)
        responseActions.visibility = View.VISIBLE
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

    private fun actionButton(label: String, click: (Button) -> Unit) = BeamButton(context).apply {
        text = label
        isAllCaps = false
        textSize = 12f
        setPadding(dp(8f).toInt(), 0, dp(8f).toInt(), 0)
        setOnClickListener { click(this) }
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

    private fun dp(value: Float) = value * resources.displayMetrics.density
}
