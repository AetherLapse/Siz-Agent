package com.seekit.siz

import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import android.os.Bundle
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class ChatListActivity : AppCompatActivity() {
    private lateinit var store: ChatStore
    private lateinit var rows: LinearLayout
    private val relativeTimeFormatter = RelativeDateTimeFormatter.getInstance()
    private val historyListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ChatStore(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(CHAT_BACKGROUND)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(label("Chats", 24f).apply {
            setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bar.addView(label("+ New chat", 15f).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, dp(12), 0)
            setTextColor(Color.parseColor("#B8FFD9"))
            setTypeface(typeface, Typeface.BOLD)
            setOnClickListener { open(store.create().id) }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)))
        root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        rows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(ScrollView(this).apply {
            id = android.R.id.list
            addView(rows, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setChatContent(root)
    }

    override fun onStart() {
        super.onStart()
        store.register(historyListener)
        refresh()
    }

    override fun onStop() {
        store.unregister(historyListener)
        super.onStop()
    }

    private fun refresh() {
        rows.removeAllViews()
        val threads = store.list()
        if (threads.isEmpty()) {
            rows.addView(label("No conversations yet", 15f, muted))
            return
        }
        val now = System.currentTimeMillis()
        threads.forEach { thread ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#191922"))
                setPadding(dp(14), dp(14), dp(14), dp(14))
                isFocusable = true
                setOnClickListener { open(thread.id) }
            }
            val heading = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            heading.addView(label(thread.title, 16f).apply {
                setTypeface(typeface, Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            heading.addView(label(relativeTime(now - thread.updatedAt), 12f, muted), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginStart = dp(12)
            })
            row.addView(heading, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            row.addView(label(ChatThreads.preview(thread), 14f, muted).apply {
                setPadding(0, dp(4), 0, 0)
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            rows.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) })
        }
    }

    private fun label(value: CharSequence, size: Float, color: Int = Color.parseColor("#F3F0FF")) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

    private fun open(id: String) = startActivity(ChatActivity.intent(this, id))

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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private val muted = Color.parseColor("#A8A5B8")
}
