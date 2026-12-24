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
import android.speech.tts.TextToSpeech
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
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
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
    private val palette = SizTheme.palette(context)
    private val TITLE = palette.textPrimary
    private val MUTED = palette.textSecondary
    private val SUBTLE = palette.textSecondary
    private val TIMESTAMP = palette.textSecondary
    private val SEPARATOR = palette.textSecondary
    private val INK = palette.onAccent
    private val ACCENT = palette.accentDeep
    private val ACTION = palette.accent
    private val appearance = context.getSharedPreferences("siz", 0)
    private val store = ChatStore(appContext)
    private val planner = PlannerClient(appContext)
    private val relativeTimeFormatter = RelativeDateTimeFormatter.getInstance()
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
    private val dayFormat = DateTimeFormatter.ofPattern("d MMM")
    private var threadId: String? = savedState?.getString("chatThreadId")
        ?: if (appearance.getBoolean(SizSettings.CHAT_RESUME_LAST, false)) store.list().firstOrNull()?.id else null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null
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
        setPadding(dp(12), 0, dp(12), 0)
        addView(messages, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val oldHeight = oldBottom - oldTop
            if (appearance.getBoolean(SizSettings.CHAT_AUTO_SCROLL, true) &&
                oldHeight > 0 && bottom - top < oldHeight && scrollY + oldHeight >= messages.height) {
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
        minimumHeight = dp(44)
        setText(savedState?.getString("chatDraft"))
        doAfterTextChanged { text ->
            val id = threadId
            if (id != null && appearance.getBoolean(SizSettings.CHAT_KEEP_DRAFT, true)) {
                val editor = appearance.edit()
                if (text.isNullOrBlank()) editor.remove(SizSettings.CHAT_DRAFT_PREFIX + id)
                else editor.putString(SizSettings.CHAT_DRAFT_PREFIX + id, text.toString())
                editor.apply()
            }
        }
        setOnEditorActionListener { _, actionId, event ->
            when {
                !appearance.getBoolean(SizSettings.CHAT_ENTER_TO_SEND, true) -> false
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
        background = RippleDrawable(ColorStateList.valueOf(0x220B0B0F), rounded(ACCENT, 22), null)
        isFocusable = true
        setOnClickListener { sendMessage() }
    }
    private val listPane = buildList()
    private val threadPane = buildThread()

    init {
        setPadding(dp(20), dp(12), dp(20), dp(88))
        isFocusableInTouchMode = true
        addView(listPane, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(threadPane, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        applyComposerMode()
        if (input.text.isNullOrEmpty()) restoreDraft()
        showCurrentPane()
    }

    override fun onStart(owner: LifecycleOwner) {
        store.register(historyListener)
        if (visibility == VISIBLE) refresh()
    }

    override fun onStop(owner: LifecycleOwner) {
        store.unregister(historyListener)
        stopSpeaking()
        tts?.shutdown()
        tts = null
        ttsReady = false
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

    fun reloadAppearance() {
        displayedToday = null
    }

    /** Re-reads composer/draft/speech preferences after a settings toggle. */
    fun applyChatSettings() {
        applyComposerMode()
        if (!appearance.getBoolean(SizSettings.CHAT_KEEP_DRAFT, true)) clearDrafts()
        if (!appearance.getBoolean(SizSettings.CHAT_SPEAK_REPLIES, false)) stopSpeaking()
    }

    fun clearHistory() {
        stopSpeaking()
        threadId = null
        store.clearAll()
        clearDrafts()
        input.setText("")
        displayedMessages = emptyList()
        displayedDay = null
        displayedToday = null
        messages.removeAllViews()
        showCurrentPane()
        refresh()
    }

    /** Plain-text export of every non-empty conversation, or null when there is nothing to export. */
    fun exportText(): String? {
        val threads = store.list().filter { it.messages.isNotEmpty() }
        if (threads.isEmpty()) return null
        val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        val zone = ZoneId.systemDefault()
        return ChatThreads.export(threads) { at -> format.format(Instant.ofEpochMilli(at).atZone(zone)) }
    }

    private fun applyComposerMode() {
        val enterToSend = appearance.getBoolean(SizSettings.CHAT_ENTER_TO_SEND, true)
        val selection = input.selectionStart.coerceAtLeast(0)
        input.setSingleLine(enterToSend)
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
            if (enterToSend) 0 else InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.maxLines = if (enterToSend) 1 else 4
        input.imeOptions = if (enterToSend) EditorInfo.IME_ACTION_SEND else EditorInfo.IME_ACTION_NONE
        input.gravity = Gravity.START or if (enterToSend) Gravity.CENTER_VERTICAL else Gravity.TOP
        input.setSelection(selection.coerceAtMost(input.text.length))
    }

    private fun restoreDraft() {
        val id = threadId ?: return
        val draft = if (appearance.getBoolean(SizSettings.CHAT_KEEP_DRAFT, true)) {
            appearance.getString(SizSettings.CHAT_DRAFT_PREFIX + id, "").orEmpty()
        } else ""
        input.setText(draft)
        input.setSelection(input.text.length)
    }

    private fun clearDrafts() {
        val editor = appearance.edit()
        appearance.all.keys.filter { it.startsWith(SizSettings.CHAT_DRAFT_PREFIX) }
            .forEach { editor.remove(it) }
        editor.apply()
    }

    private fun speakReply(text: String) {
        if (!appearance.getBoolean(SizSettings.CHAT_SPEAK_REPLIES, false)) return
        if (tts == null) {
            tts = TextToSpeech(appContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    tts?.language = Locale.getDefault()
                    tts?.let { VoiceOutput.apply(it, appearance) }
                    pendingSpeech?.let { speakNow(it) }
                }
                pendingSpeech = null
            }
        }
        if (ttsReady) speakNow(text) else pendingSpeech = text
    }

    private fun speakNow(text: String) {
        tts?.let { VoiceOutput.speak(it, appearance, text, "chat-reply") }
    }

    private fun stopSpeaking() {
        pendingSpeech = null
        tts?.stop()
    }

    fun refresh() {
        val id = threadId
        if (id == null) refreshList() else refreshThread(id)
    }

    private fun openThread(id: String) {
        threadId = id
        restoreDraft()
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
        if (hasOpenThread) threadPane.enterPage(1) else listPane.enterPage(-1)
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
            val card = column().apply { setPadding(dp(16), dp(13), dp(16), dp(13)) }
            val glass = AppGlass(context, card).apply {
                isFocusable = true
                foreground = RippleDrawable(ColorStateList.valueOf(palette.ghost), null, rounded(palette.textPrimary, 22))
                setOnClickListener { openThread(thread.id) }
            }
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
        bar.addView(backCircle(context, "Back to chats", ::showList),
            LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(12) })
        titleView.setTextSize(16f)
        titleView.setPaddingRelative(0, 0, dp(14), 0)
        bar.addView(titleView, weightedWidth())
        addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
        addView(AppGlass(context, scroll), weightedHeight())
        addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val composer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(6), dp(6), dp(6))
        }
        composer.addView(input, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        composer.addView(send, LinearLayout.LayoutParams(dp(44), dp(44)))
        val composerGlass = AppGlass(context, composer, 28)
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
        PersistentMemoryLogic.parse(question)?.let { command ->
            val reply = PersistentMemoryStore(appContext).execute(command)
            saveReply(store, id, Role.ANSWER, reply)
            speakReply(reply)
            return
        }
        MathQuestion.answer(question)?.let { answer ->
            saveReply(store, id, Role.ANSWER, answer.text)
            speakReply(answer.text)
            return
        }

        val history = ChatThreads.context(prior)
        val query = ChatThreads.searchQuery(prior, question, now)
        val planner = planner
        val store = store
        val main = ContextCompat.getMainExecutor(appContext)
        io.execute {
            val answer = runCatching {
                when {
                    // Small talk wins even inside a factual thread ("how are you?" after a price question).
                    AnswerIntent.isConversational(question) -> planner.chat(question, history).getOrThrow()
                    // Crypto fast path: live keyless price, no model, no snippet lottery.
                    query != null -> CryptoClient.answerFor(query) ?: factualAnswer(planner, question, query, history)
                    // Small talk / opinions / capability questions, and anything non-factual: plain chat.
                    // Chat cannot run phone commands, so the default here is conversation, never search.
                    else -> planner.chat(question, history).getOrThrow()
                }
            }
            main.execute {
                answer.fold(
                    onSuccess = {
                        saveReply(store, id, Role.ANSWER, it)
                        speakReply(it)
                    },
                    onFailure = {
                        saveReply(store, id, Role.ERROR, "Couldn’t reach the planner. Check the endpoint and key in settings.")
                    },
                )
            }
        }
    }

    /**
     * Factual route: search + sourced answer. Empty search or an unconfirmed answer becomes an honest
     * fallback (what was found + next step), never a bare "couldn't find". Local models keep the old
     * no-live-web answer path, since snippets are not sent to them.
     */
    private fun factualAnswer(planner: PlannerClient, question: String, query: String, history: String): String {
        if (planner.local) return planner.answer(question, "(no results)", history).getOrThrow()
        val results = WebSearchClient.search(query)
        if (results.isEmpty()) return WebSearchClient.fallbackMessage(query, results, canOpenSearch = false)
        val text = planner.answer(question, WebSearchClient.sourcesBlock(results), history).getOrThrow()
        return if (WebSearchClient.looksUnconfirmed(text)) {
            WebSearchClient.fallbackMessage(query, results, canOpenSearch = false)
        } else text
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

        val wasEmpty = displayedMessages.isEmpty()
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
        if (updated.isNotEmpty() && (wasEmpty || appearance.getBoolean(SizSettings.CHAT_AUTO_SCROLL, true))) {
            scroll.post { scroll.scrollTo(0, messages.height) }
        }
    }

    private fun addMessage(message: Message, zone: ZoneId, today: LocalDate, animate: Boolean) {
        if (message.role == Role.ACTION && !appearance.getBoolean(SizSettings.CHAT_SHOW_ACTIONS, true)) return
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
        val stack = column().apply { gravity = if (fromUser) Gravity.END else Gravity.START }
        val bubbleColor = when {
            fromUser -> palette.bubble
            error -> 0x44B53650
            else -> palette.ghost
        }
        val size = if (appearance.getBoolean(SizSettings.CHAT_LARGE, false)) 18f else 15f
        stack.addView(label(message.text, size, if (error) palette.danger else TITLE).apply {
            setLineSpacing(dp(3).toFloat(), 1f)
            background = rounded(bubbleColor, 20).apply { setStroke(dp(1), if (fromUser) palette.bubbleStroke else palette.divider) }
            val vertical = dp(if (error) 8 else 11)
            setPadding(dp(14), vertical, dp(14), vertical)
        })
        if (appearance.getBoolean(SizSettings.CHAT_TIMES, true)) stack.addView(label(time, 10f, TIMESTAMP).apply {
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

        val pendingReplies = mutableSetOf<String>()
        val io = Executors.newSingleThreadExecutor()

        fun saveReply(store: ChatStore, id: String, role: Role, text: String) {
            pendingReplies.remove(id)
            store.append(id, Message(role, text, System.currentTimeMillis()))
        }
    }
}
