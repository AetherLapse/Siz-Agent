package com.seekit.siz

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import androidx.appcompat.widget.SwitchCompat

/** Android owns this state. Tapping requests access or opens system settings for revocation. */
class PermissionSwitch @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    SwitchCompat(context, attrs) {
    init {
        isSaveEnabled = false
        setTextColor(Color.WHITE)
        textSize = 16f
        minimumHeight = (48 * resources.displayMetrics.density).toInt()
    }

    override fun toggle() = Unit

    // SwitchCompat's drag path sets checked directly, bypassing toggle().
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_MOVE) return true
        return super.onTouchEvent(event)
    }
}

internal fun backCircle(context: Context, label: String, back: () -> Unit): View {
    val arrow = ImageView(context).apply {
        setImageResource(R.drawable.ic_back_circle_arrow)
        scaleType = ImageView.ScaleType.CENTER
    }
    return AppGlass(context, arrow, 24).apply {
        contentDescription = label
        isFocusable = true
        setOnClickListener { back() }
    }
}

internal fun View.enterPage(direction: Int) {
    animate().cancel()
    alpha = 1f
    translationX = 0f
    if (direction == 0 || !isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) return
    translationX = direction * 22f * resources.displayMetrics.density
    alpha = .2f
    animate().translationX(0f).alpha(1f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
}
