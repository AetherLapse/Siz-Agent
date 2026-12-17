package com.seekit.siz

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

internal class SuggestionChips(context: Context, choices: List<String>, submit: (String) -> Unit) : LinearLayout(context) {
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    init {
        orientation = VERTICAL
        choices.ifEmpty { ListeningSuggestions.fallback }.take(4).forEach { command ->
            addView(TextView(context).apply {
                text = "$command   ›"
                contentDescription = command
                setTextColor(Color.WHITE)
                textSize = 14f
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(6), dp(12), dp(6))
                minimumHeight = dp(48)
                background = GradientDrawable().apply {
                    cornerRadius = dp(24).toFloat()
                    setColor(0x19FFFFFF)
                    setStroke(dp(1), 0x33FFFFFF)
                }
                isFocusable = true
                setOnClickListener { submit(command) }
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        }
    }
}
