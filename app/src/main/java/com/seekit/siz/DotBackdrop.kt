package com.seekit.siz

import android.content.Context
import android.graphics.Color
import android.widget.ImageView

/** Keep the supplied artwork at the bottom and the rest of the glass source black. */
internal class DotBackdrop(context: Context) : ImageView(context) {
    init {
        tag = SOURCE
        setBackgroundColor(Color.BLACK)
        scaleType = ScaleType.FIT_END
        setImageResource(R.drawable.siz_dots)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    companion object {
        const val SOURCE = "siz.dot.backdrop"
    }
}
