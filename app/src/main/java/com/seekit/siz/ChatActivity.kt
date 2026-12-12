package com.seekit.siz

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.View
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.seekit.siz.ChatThreads.Message
import com.seekit.siz.ChatThreads.Role
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * The chat window: the same assistant as the overlay, but readable and scrollable.
 *
 * Answers come from the same planner and the same web search, so a question asked here and the same question asked
 * aloud get the same treatment. Every message is persisted, so closing the app does not lose the exchange.
 */
class ChatActivity : AppCompatActivity() {

    private lateinit var planner: PlannerClient
    private lateinit var store: ChatStore
    private lateinit var threadId: String
    private lateinit var titleView: TextView
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var send: TextView
    private lateinit var status: TextView
    private val io = Executors.newSingleThreadExecutor()
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private var displayedMessages = emptyList<Message>()
    private val historyListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == threadId) refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        threadId = intent.getStringExtra(EXTRA_THREAD_ID) ?: run { finish(); return }
        planner = PlannerClient(applicationContext)
        store = ChatStore(this)
        setChatContent(buildRoot())
        input.setText(savedInstanceState?.getString("draft"))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::input.isInitialized) outState.putString("draft", input.text.toString())
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        if (!::store.isInitialized) return
        store.register(historyListener)
        refresh()
    }

    override fun onStop() {
        if (::store.isInitialized) store.unregister(historyListener)
        super.onStop()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun buildRoot(): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(CHAT_BACKGROUND)
            setPadding(dp(16), dp(20), dp(16), dp(12))
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bar.addView(TextView(this).apply {
            text = "‹"
            contentDescription = "Back to chats"
            setTextColor(Color.parseColor("#B8FFD9"))
            textSize = 26f
            gravity = Gravity.CENTER
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(40), dp(48)))
        titleView = TextView(this).apply {
            setTextColor(Color.parseColor("#F3F0FF"))
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        bar.addView(titleView, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        status = TextView(this).apply {
            setTextColor(Color.parseColor("#8B84FF"))
            textSize = 12f
            setPadding(0, dp(4), 0, dp(8))
            visibility = View.GONE
        }
        root.addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        messages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(messages, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        input = EditText(this).apply {
            hint = "Message Siz"
            setHintTextColor(Color.parseColor("#6E6C80"))
            setTextColor(Color.parseColor("#F3F0FF"))
            textSize = 16f
            background = rounded(Color.parseColor("#1B1B24"), dp(22).toFloat())
            setPadding(dp(18), dp(12), dp(18), dp(12))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_NULL) {
                    send()
                    true
                } else false
            }
        }
        composer.addView(input, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        send = TextView(this).apply {
            text = "↑"
            contentDescription = "Send message"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#0B0B0F"))
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(Color.parseColor("#B8FFD9"), dp(24).toFloat())
            setOnClickListener { send() }
        }
        composer.addView(send, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(10) })
        root.addView(composer, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return root
    }

    private fun send() {
        if (threadId in pendingReplies) return
        val question = input.text?.toString()?.trim().orEmpty()
        if (question.isEmpty()) return
        val now = System.currentTimeMillis()
        pendingReplies.add(threadId)
        val prior = store.append(threadId, Message(Role.USER, question, now))
        if (prior == null) {
            pendingReplies.remove(threadId)
            refresh()
            return
        }
        input.setText("")

        MathQuestion.answer(question)?.let { answer ->
            saveReply(Role.ANSWER, answer.text)
            return
        }
        val context = ChatThreads.context(prior)
        val query = ChatThreads.searchQuery(prior, question, now)
        io.execute {
            val sources = if (query != null) {
                WebSearchClient.sourcesBlock(WebSearchClient.search(query))
            } else "(no results)"
            val answer = planner.answer(question, sources, context)
            runOnUiThread {
                answer.fold(
                    onSuccess = { saveReply(Role.ANSWER, it) },
                    onFailure = { saveReply(Role.ERROR, "Couldn’t reach the planner. Check the endpoint and key in settings.") },
                )
            }
        }
    }

    private fun saveReply(role: Role, text: String) {
        pendingReplies.remove(threadId)
        store.append(threadId, Message(role, text, System.currentTimeMillis()))
    }

    private fun refresh() {
        val thread = store.load(threadId)
        if (thread == null) {
            titleView.text = "Chat unavailable"
            status.text = "This chat is no longer in your history."
            status.visibility = View.VISIBLE
            input.isEnabled = false
            send.isEnabled = false
            send.alpha = 0.4f
            return
        }
        titleView.text = thread.title
        val busy = threadId in pendingReplies
        status.text = "Thinking…"
        status.visibility = if (busy) View.VISIBLE else View.GONE
        send.isEnabled = !busy
        send.alpha = if (busy) 0.4f else 1f
        if (displayedMessages == thread.messages) return
        if (thread.messages.take(displayedMessages.size) == displayedMessages) {
            thread.messages.drop(displayedMessages.size).forEach(::addBubble)
        } else {
            messages.removeAllViews()
            thread.messages.forEach(::addBubble)
        }
        displayedMessages = thread.messages
        scrollToBottom()
    }

    private fun addBubble(message: Message) {
        val fromUser = message.role == Role.USER
        val action = message.role == Role.ACTION
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (fromUser) Gravity.END else Gravity.START
        }
        val bubble = TextView(this).apply {
            text = message.text
            textSize = if (action) 13f else 15f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(when {
                fromUser -> CHAT_BACKGROUND
                action -> Color.parseColor("#A8A5B8")
                else -> Color.parseColor("#EEEBFF")
            })
            if (!action) background = rounded(
                if (fromUser) Color.parseColor("#B8FFD9") else Color.parseColor("#191922"),
                dp(if (fromUser) 20 else 6).toFloat(),
            )
            setPadding(dp(16), dp(12), dp(16), dp(12))
            maxWidth = resources.displayMetrics.widthPixels * 8 / 10
        }
        row.addView(bubble, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrapper.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        wrapper.addView(TextView(this).apply {
            text = timeFormat.format(Date(message.at))
            setTextColor(Color.parseColor("#9996AD"))
            textSize = 10f
            gravity = if (fromUser) Gravity.END else Gravity.START
            setPadding(0, dp(3), 0, dp(10))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        messages.addView(wrapper)
    }

    private fun scrollToBottom() {
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun rounded(color: Int, radius: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val EXTRA_THREAD_ID = "threadId"
        private val pendingReplies = mutableSetOf<String>()

        fun intent(context: Context, threadId: String): Intent =
            Intent(context, ChatActivity::class.java).putExtra(EXTRA_THREAD_ID, threadId)
    }
}

internal val CHAT_BACKGROUND = Color.parseColor("#0B0B0F")

internal fun AppCompatActivity.setChatContent(root: View) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val left = root.paddingLeft
    val top = root.paddingTop
    val right = root.paddingRight
    val bottom = root.paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
        val safe = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
        )
        view.updatePadding(left + safe.left, top + safe.top, right + safe.right, bottom + safe.bottom)
        insets
    }
    setContentView(root)
    ViewCompat.requestApplyInsets(root)
}
