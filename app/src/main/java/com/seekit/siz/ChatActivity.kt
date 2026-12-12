package com.seekit.siz

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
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
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var send: TextView
    private lateinit var status: TextView
    private val io = Executors.newSingleThreadExecutor()
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        planner = PlannerClient(this)
        store = ChatStore(this)
        setContentView(buildRoot())
        store.load().forEach { addBubble(it, persist = false) }
        if (store.load().isEmpty()) addBubble(
            ChatStore.Message(false, "Ask me anything — prices, specs, or something on your phone.", System.currentTimeMillis()),
            persist = false,
        )
        scrollToBottom()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun buildRoot(): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0B0F"))
            setPadding(dp(16), dp(20), dp(16), dp(12))
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bar.addView(TextView(this).apply {
            text = "Siz"
            setTextColor(Color.parseColor("#F3F0FF"))
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bar.addView(TextView(this).apply {
            text = "Clear"
            setTextColor(Color.parseColor("#9C9AAE"))
            textSize = 14f
            setPadding(dp(12), dp(8), 0, dp(8))
            setOnClickListener {
                store.clear()
                messages.removeAllViews()
                addBubble(ChatStore.Message(false, "Cleared. What next?", System.currentTimeMillis()))
            }
        })
        root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        status = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#8B84FF"))
            textSize = 12f
            setPadding(0, dp(4), 0, dp(8))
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
        val question = input.text?.toString()?.trim().orEmpty()
        if (question.isEmpty()) return
        input.setText("")
        addBubble(ChatStore.Message(true, question, System.currentTimeMillis()))
        setBusy(true)

        MathQuestion.answer(question)?.let { answer ->
            setBusy(false)
            addBubble(ChatStore.Message(false, answer.text, System.currentTimeMillis()))
            return
        }
        io.execute {
            val factual = AnswerIntent.looksFactual(question)
            val sources = if (factual) {
                runOnUiThread { status.text = "Searching the web…" }
                WebSearchClient.sourcesBlock(WebSearchClient.search(question))
            } else "(no results)"
            val answer = planner.answer(question, sources, contextLine())
            runOnUiThread {
                setBusy(false)
                answer.fold(
                    onSuccess = { text -> addBubble(ChatStore.Message(false, text, System.currentTimeMillis())) },
                    onFailure = { addBubble(ChatStore.Message(false, "Couldn’t reach the planner. Check the endpoint and key in settings.", System.currentTimeMillis())) },
                )
            }
        }
    }

    private fun contextLine(): String = store.load().takeLast(6)
        .joinToString("\n") { (if (it.fromUser) "user: " else "siz: ") + it.text.take(180) }

    private fun setBusy(busy: Boolean) {
        status.text = if (busy) "Thinking…" else ""
        send.isEnabled = !busy
        send.alpha = if (busy) 0.4f else 1f
    }

    private fun addBubble(message: ChatStore.Message, persist: Boolean = true) {
        if (persist) store.append(message)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (message.fromUser) Gravity.END else Gravity.START
        }
        val bubble = TextView(this).apply {
            text = message.text
            textSize = 15f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(if (message.fromUser) Color.parseColor("#0B0B0F") else Color.parseColor("#EEEBFF"))
            background = rounded(
                if (message.fromUser) Color.parseColor("#B8FFD9") else Color.parseColor("#191922"),
                dp(if (message.fromUser) 20 else 6).toFloat(),
            )
            setPadding(dp(16), dp(12), dp(16), dp(12))
            maxWidth = resources.displayMetrics.widthPixels * 8 / 10
        }
        row.addView(bubble, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrapper.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        wrapper.addView(TextView(this).apply {
            text = timeFormat.format(Date(message.at))
            setTextColor(Color.parseColor("#5E5C70"))
            textSize = 10f
            gravity = if (message.fromUser) Gravity.END else Gravity.START
            setPadding(0, dp(3), 0, dp(10))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        messages.addView(wrapper)
        scrollToBottom()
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
}
