package com.seekit.siz

import android.animation.ValueAnimator
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.seekit.siz.ChatThreads.Message
import com.seekit.siz.ChatThreads.Role
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

internal class ChatPage(
    private val activity: AppCompatActivity,
    savedState: Bundle?,
    private val onThreadChanged: (Boolean) -> Unit,
) : FrameLayout(activity), DefaultLifecycleObserver {
    private val appContext = context.applicationContext
    private val store = ChatStore(appContext)
    private val planner = PlannerClient(appContext)
    private val relativeTimeFormatter = RelativeDateTimeFormatter.getInstance()
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
    private val dayFormat = DateTimeFormatter.ofPattern("d MMM")
    private var threadId: String? = savedState?.getString("chatThreadId")
    val hasOpenThread: Boolean get() = threadId != null

    private var displayedMessages = emptyList<Message>()
    private var displayedDay: LocalDate? = null
    private var displayedToday: LocalDate? = null
    private val historyListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (visibility == VISIBLE && (threadId == null || key == threadId || key == null)) refresh()
    }

    private val rows = column()
    private val titleView = singleLine("", 15f).apply { setTypeface(typeface, Typeface.BOLD) }
    private val messages = column()
    private val scroll = ScrollView(context).apply {
        addView(messages, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val oldHeight = oldBottom - oldTop
            if (oldHeight > 0 && bottom - top < oldHeight && scrollY + oldHeight >= messages.height) {
                scrollTo(0, messages.height)
            }
        }
    }
    private val status = label("", 12f, MUTED).apply {
        setPadding(dp(16), dp(10), dp(16), dp(10))
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val input = EditText(context).apply {
        hint = "Message Siz"
        setHintTextColor(MUTED)
        setTextColor(TITLE)
        textSize = 16f
        background = null
        setPadding(dp(8), 0, dp(8), 0)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setSingleLine()
        imeOptions = EditorInfo.IME_ACTION_SEND
        setText(savedState?.getString("chatDraft"))
        setOnEditorActionListener { _, actionId, event ->
            when {
                actionId == EditorInfo.IME_ACTION_SEND && event == null -> {
                    sendMessage()
                    true
                }
                event?.keyCode == KeyEvent.KEYCODE_ENTER -> {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) sendMessage()
                    true
                }
                else -> false
            }
        }
    }
    private val send = label("↑", 22f, INK).apply {
        contentDescription = "Send message"
        gravity = Gravity.CENTER
        includeFontPadding = false
        setTypeface(typeface, Typeface.BOLD)
        background = RippleDrawable(ColorStateList.valueOf(0x220B0B0F), rounded(MINT, 22), null)
        isFocusable = true
        setOnClickListener { sendMessage() }
    }
    private val listPane = buildList()
    private val threadPane = buildThread()

    init {
        setPadding(dp(20), dp(12), dp(20), dp(4))
        isFocusableInTouchMode = true
        addView(listPane, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(threadPane, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        showCurrentPane()
    }

    override fun onStart(owner: LifecycleOwner) {
        store.register(historyListener)
        if (visibility == VISIBLE) refresh()
    }

    override fun onStop(owner: LifecycleOwner) {
        store.unregister(historyListener)
    }

    fun saveState(outState: Bundle) {
        outState.putString("chatThreadId", threadId)
        outState.putString("chatDraft", input.text.toString())
    }

    fun hideKeyboard() {
        if (!input.hasFocus()) return
        WindowCompat.getInsetsController(activity.window, input).hide(WindowInsetsCompat.Type.ime())
        requestFocus()
    }

    fun showList() {
        hideKeyboard()
        threadId = null
        showCurrentPane()
        refresh()
    }

    fun refresh() {
        val id = threadId
        if (id == null) refreshList() else refreshThread(id)
    }

    private fun openThread(id: String) {
        threadId = id
        input.setText("")
        displayedMessages = emptyList()
        displayedDay = null
        displayedToday = null
        messages.removeAllViews()
        scroll.scrollTo(0, 0)
        showCurrentPane()
        refresh()
    }

    private fun showCurrentPane() {
        listPane.visibility = if (hasOpenThread) GONE else VISIBLE
        threadPane.visibility = if (hasOpenThread) VISIBLE else GONE
        onThreadChanged(hasOpenThread)
    }

    private fun buildList() = column().apply {
        val bar = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(label("Chats", 24f).apply {
            setTypeface(typeface, Typeface.BOLD)
            ViewCompat.setAccessibilityHeading(this, true)
        }, weightedWidth())
        bar.addView(BeamButton(context).apply {
            text = ChatThreads.NEW_CHAT
            textSize = 14f
            animateBeam = false
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { openThread(store.create().id) }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)))
        addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
        addView(ScrollView(context).apply {
            isFillViewport = true
            addView(rows, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }, weightedHeight())
    }

    private fun refreshList() {
        rows.removeAllViews()
        val threads = store.list()
        rows.gravity = if (threads.isEmpty()) Gravity.CENTER else Gravity.TOP
        if (threads.isEmpty()) {
            rows.addView(label("No conversations yet", 14f, MUTED).apply { gravity = Gravity.CENTER })
            return
        }
        val now = System.currentTimeMillis()
        threads.forEach { thread ->
            val glass = LiquidGlassView(context).apply {
                cornerRadius = dp(22).toFloat()
                material = GlassMaterial.REGULAR
                glassTint = 0x2EFFFFFF
                refractionHeight = dp(16).toFloat()
                bevelWidth = dp(22).toFloat()
                dispersionStrength = 0.06f
                enableSensorHighlight = true
                enableAdaptiveTint = true
                enableDynamicBackground = true
                isFocusable = true
                clipChildren = false
                foreground = RippleDrawable(
                    ColorStateList.valueOf(0x22FFFFFF), null, rounded(0xFFFFFFFF.toInt(), 22),
                )
                setOnClickListener { openThread(thread.id) }
            }
            val card = column().apply { setPadding(dp(16), dp(13), dp(16), dp(13)) }
            glass.addView(card, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            val heading = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            heading.addView(singleLine(thread.title, 15f).apply {
                setTypeface(typeface, Typeface.BOLD)
            }, weightedWidth())
            heading.addView(singleLine(relativeTime(now - thread.updatedAt), 11f, SUBTLE),
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(12) })
            card.addView(heading, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            card.addView(singleLine(ChatThreads.preview(thread), 12f, MUTED).apply {
                setPadding(0, dp(4), 0, 0)
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            rows.addView(glass, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(13) })
        }
    }

    private fun buildThread() = column().apply {
        val bar = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(label("‹ Chats", 15f, MINT).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(6), 0, dp(18), 0)
            isFocusable = true
            setOnClickListener { showList() }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)))
        titleView.setTextSize(16f)
        titleView.setPaddingRelative(0, 0, dp(14), 0)
        bar.addView(titleView, weightedWidth())
        addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(scroll, weightedHeight())
        addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val composerGlass = LiquidGlassView(context).apply {
            cornerRadius = dp(28).toFloat()
            material = GlassMaterial.REGULAR
            glassTint = 0x2AFFFFFF
            refractionHeight = dp(14).toFloat()
            bevelWidth = dp(20).toFloat()
            dispersionStrength = 0.06f
            enableSensorHighlight = true
            enableAdaptiveTint = true
            enableDynamicBackground = true
            clipChildren = false
        }
        val composer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(6), dp(6), dp(6))
        }
        composer.addView(input, LinearLayout.LayoutParams(0, dp(44), 1f))
        composer.addView(send, LinearLayout.LayoutParams(dp(44), dp(44)))
        composerGlass.addView(composer, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(composerGlass, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    private fun sendMessage() {
        val id = threadId ?: return
        val question = input.text.toString().trim()
        if (question.isEmpty() || !pendingReplies.add(id)) return
        val now = System.currentTimeMillis()
        val prior = store.append(id, Message(Role.USER, question, now))
        if (prior == null) {
            pendingReplies.remove(id)
            refresh()
            return
        }
        input.setText("")
        MathQuestion.answer(question)?.let { answer ->
            saveReply(store, id, Role.ANSWER, answer.text)
            return
        }

        val history = ChatThreads.context(prior)
        val query = ChatThreads.searchQuery(prior, question, now)
        val planner = planner
        val store = store
        val main = ContextCompat.getMainExecutor(appContext)
        io.execute {
            val answer = runCatching {
                val sources = if (query != null) {
                    WebSearchClient.sourcesBlock(WebSearchClient.search(query))
                } else "(no results)"
                planner.answer(question, sources, history).getOrThrow()
            }
            main.execute {
                answer.fold(
                    onSuccess = { saveReply(store, id, Role.ANSWER, it) },
                    onFailure = {
                        saveReply(store, id, Role.ERROR, "Couldn’t reach the planner. Check the endpoint and key in settings.")
                    },
                )
            }
        }
    }

    private fun refreshThread(id: String) {
        val thread = store.load(id)
        val busy = id in pendingReplies
        titleView.text = thread?.title ?: "Chat unavailable"
        status.text = if (thread == null) "This chat is no longer in your history." else "Thinking…"
        status.visibility = if (thread == null || busy) VISIBLE else GONE
        input.isEnabled = thread != null
        send.isEnabled = thread != null && !busy
        send.alpha = if (send.isEnabled) 1f else .4f

        val updated = thread?.messages.orEmpty()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        if (updated == displayedMessages && today == displayedToday) return
        // At the history limit, a new message also removes the oldest one.
        val overlap = (minOf(displayedMessages.size, updated.size) downTo 1).firstOrNull { count ->
            displayedMessages.takeLast(count) == updated.take(count)
        } ?: 0
        val rebuild = overlap != displayedMessages.size || today != displayedToday
        val animate = displayedToday != null && isShown && ValueAnimator.areAnimatorsEnabled()
        if (rebuild) {
            messages.removeAllViews()
            displayedDay = null
        }
        for (index in (if (rebuild) 0 else overlap) until updated.size) {
            addMessage(updated[index], zone, today, animate && index >= overlap)
        }
        displayedMessages = updated
        displayedToday = today
        if (updated.isNotEmpty()) scroll.post { scroll.scrollTo(0, messages.height) }
    }

    private fun addMessage(message: Message, zone: ZoneId, today: LocalDate, animate: Boolean) {
        val dateTime = Instant.ofEpochMilli(message.at).atZone(zone)
        val day = dateTime.toLocalDate()
        if (day != displayedDay) {
            val date = when (day) {
                today -> "TODAY"
                today.minusDays(1) -> "YESTERDAY"
                else -> dayFormat.format(day).uppercase(Locale.getDefault())
            }
            messages.addView(label(date, 10f, SEPARATOR).apply {
                gravity = Gravity.CENTER
                letterSpacing = .12f
                setPadding(0, dp(12), 0, dp(12))
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            displayedDay = day
        }
        val row = if (message.role == Role.ACTION) {
            label("· ${message.text.uppercase(Locale.getDefault())}", 11f, ACTION).apply {
                gravity = Gravity.CENTER
                letterSpacing = .08f
                setPadding(dp(12), dp(5), dp(12), dp(10))
            }
        } else {
            messageBubble(message, timeFormat.format(dateTime))
        }
        messages.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        if (animate) {
            row.alpha = 0f
            row.translationY = dp(8).toFloat()
            row.animate().alpha(1f).translationY(0f).setDuration(160L).start()
        }
    }

    private fun messageBubble(message: Message, time: String): View {
        val fromUser = message.role == Role.USER
        val error = message.role == Role.ERROR
        val row = LinearLayout(context).apply {
            gravity = if (fromUser) Gravity.END else Gravity.START
            setPaddingRelative(if (fromUser) dp(36) else 0, 0, if (fromUser) 0 else dp(28), dp(10))
        }
        if (message.role == Role.ANSWER) {
            row.addView(ImageView(context).apply {
                setImageResource(R.drawable.siz_brand_logo)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = rounded(0xFF252332.toInt(), 8)
                clipToOutline = true
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                marginStart = dp(1)
                marginEnd = dp(8)
            })
        }
        val stack = column().apply { gravity = if (fromUser) Gravity.END else Gravity.START }
        val bubbleColor = when {
            fromUser -> MINT
            error -> 0x33FF6B6B
            else -> 0xFF201F2B.toInt()
        }
        val textColor = when {
            fromUser -> INK
            error -> 0xFFFFC9C9.toInt()
            else -> 0xFFEEEBFF.toInt()
        }
        stack.addView(label(message.text, if (error) 13f else 15f, textColor).apply {
            setLineSpacing(dp(3).toFloat(), 1f)
            background = if (fromUser || error) rounded(bubbleColor, 20) else GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xF22A2938.toInt(), 0xF21B1A24.toInt()),
            ).apply {
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), 0x33FFFFFF)
            }
            val vertical = dp(if (error) 8 else 11)
            setPadding(dp(14), vertical, dp(14), vertical)
        })
        stack.addView(label(time, 10f, TIMESTAMP).apply {
            setPadding(dp(4), dp(3), dp(4), 0)
        })
        row.addView(stack, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        return row
    }

    private fun relativeTime(ageMs: Long): String {
        val minutes = ageMs / DateUtils.MINUTE_IN_MILLIS
        val hours = ageMs / DateUtils.HOUR_IN_MILLIS
        val days = ageMs / DateUtils.DAY_IN_MILLIS
        val (amount, unit) = when {
            minutes < 1 -> return "Just now"
            hours < 1 -> minutes to RelativeUnit.MINUTES
            days < 1 -> hours to RelativeUnit.HOURS
            days < 7 -> days to RelativeUnit.DAYS
            days < 30 -> (days / 7) to RelativeUnit.WEEKS
            days < 365 -> (days / 30) to RelativeUnit.MONTHS
            else -> (days / 365) to RelativeUnit.YEARS
        }
        return relativeTimeFormatter.format(amount.toDouble(), Direction.LAST, unit)
    }

    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun weightedWidth() = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
    private fun weightedHeight() = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)

    private fun label(value: CharSequence, size: Float, color: Int = TITLE) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    private fun singleLine(value: CharSequence, size: Float, color: Int = TITLE) =
        label(value, size, color).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val TITLE = 0xFFF3F0FF.toInt()
        const val MUTED = 0xFF918FA3.toInt()
        const val SUBTLE = 0xFF6E6C80.toInt()
        const val TIMESTAMP = 0xFF5E5C70.toInt()
        const val SEPARATOR = 0xFF8E8BA3.toInt()
        const val INK = 0xFF0B0B0F.toInt()
        const val MINT = 0xFFB8FFD9.toInt()
        const val ACTION = 0xFF8B84FF.toInt()

        val pendingReplies = mutableSetOf<String>()
        val io = Executors.newSingleThreadExecutor()

        fun saveReply(store: ChatStore, id: String, role: Role, text: String) {
            pendingReplies.remove(id)
            store.append(id, Message(role, text, System.currentTimeMillis()))
        }
    }
}
