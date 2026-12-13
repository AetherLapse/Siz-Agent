package com.seekit.siz

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import kotlin.math.roundToInt

class GlassSurface @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {
    private val density = resources.displayMetrics.density
    private val defaultBlurSigma: Float = GlassMath.blurSigma(GlassMath.DEFAULT_BLUR_SIGMA_DP, density)
    private val renderer = GlassRenderer(density)
    private val capture = GlassBackdropCapture(this)
    private val visibleBounds = Rect()
    private val location = IntArray(2)
    private val backdropBounds = Rect()
    private val blendBounds = Rect()
    private var provider: (() -> Bitmap?)? = null
    private var backdrop: Bitmap? = null
    private var geometryChangedAt = 0L
    private var blurred: Bitmap? = null
    private var previousBlur: Bitmap? = null
    private var drawnBlur: Bitmap? = null
    private var blendBuffer: Bitmap? = null
    private var blendBufferAlpha = -1
    private var fadeAlpha = 1f
    private var fadeAnimator: ValueAnimator? = null
    private val blendPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private var blurSigma: Float = defaultBlurSigma
    private var lastRequest: Source? = null
    private var lastRequestSigma = defaultBlurSigma
    private var displayedSource: Source? = null
    private var sourceVersion = 0
    private var blurring = false
    private val updateAfterSettle = Runnable { invalidate() }
    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        updateBackdrop()
        true
    }

    init {
        setWillNotDraw(false)
    }

    /** The bitmap covers the surface's rectangular bounds, before rounding and refraction. */
    fun setBackdrop(bitmap: Bitmap?) {
        if (backdrop !== bitmap) sourceVersion++
        backdrop = bitmap
        invalidate()
    }

    /** The provider runs on the UI thread before draw. A null result allows the other sources to supply pixels. */
    fun setBackdropProvider(provider: (() -> Bitmap?)?) {
        if (this.provider !== provider) sourceVersion++
        this.provider = provider
        invalidate()
    }

    fun setCornerRadius(px: Float) = restyle { radius = px.nonNegative(0f) }
    fun setTint(color: Int) = restyle { tint = color }

    fun setBlurSigma(px: Float) {
        val sigma = px.nonNegative(defaultBlurSigma).coerceAtLeast(1f)
        if (blurSigma == sigma) return
        blurSigma = sigma
        invalidate()
    }

    fun setRefractionScale(px: Float = GlassMath.DEFAULT_REFRACTION_DP * density) = restyle {
        refractionScale = px.nonNegative(GlassMath.DEFAULT_REFRACTION_DP * density)
    }

    internal fun setRefractionHeight(px: Float) = restyle { refractionHeight = px.coerceAtLeast(1f) }
    internal fun captureBackdrop(scene: View): Bitmap? = capture.capture(scene)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(preDraw)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(preDraw)
        removeCallbacks(updateAfterSettle)
        capture.clear()
        finishFade()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawnBlur = when {
            fadeAlpha == 0f -> previousBlur
            fadeAlpha == 1f -> blurred
            else -> blendBackdrop()
        }
        renderer.draw(canvas, width, height, drawnBlur)
    }

    private fun updateBackdrop() {
        if (blurring || !isShown || width <= 0 || height <= 0 || !getLocalVisibleRect(visibleBounds)) return
        val sigma = blurSigma
        val now = SystemClock.uptimeMillis()
        getLocationOnScreen(location)
        val (x, y) = location
        if (backdropBounds.left != x || backdropBounds.top != y ||
            backdropBounds.width() != width || backdropBounds.height() != height
        ) {
            backdropBounds.set(x, y, x + width, y + height)
            geometryChangedAt = now
        }
        val settleAt = geometryChangedAt + 100L
        removeCallbacks(updateAfterSettle)
        if (now < settleAt) {
            postDelayed(updateAfterSettle, settleAt - now)
            return
        }

        val bitmap = provider?.invoke()?.takeUnless { it.isRecycled }
            ?: backdrop?.takeUnless { it.isRecycled }
            ?: captureBackdrop(rootView)
            ?: return
        val request = Source(bitmap, bitmap.generationId)
        if (lastRequestSigma == sigma && lastRequest?.matches(request) == true) {
            // Use the most recent provider buffer as the reference for the next frame.
            lastRequest = request
            return
        }
        lastRequest = request
        lastRequestSigma = sigma

        blurring = true
        val version = sourceVersion
        GlassBlur.request(bitmap, width, height, sigma) { result ->
            blurring = false
            if (version != sourceVersion || sigma != blurSigma) {
                lastRequest = null
            } else if (result != null) {
                val contentChanged = displayedSource?.matches(request) != true
                displayedSource = request
                if (isAttachedToWindow && contentChanged) {
                    fadeToBackdrop(result)
                } else {
                    finishFade()
                    blurred = result
                }
            }
            // The next pre-draw can pick up any changes made while the worker was busy.
            if (isAttachedToWindow) invalidate()
        }
    }

    private fun fadeToBackdrop(result: Bitmap) {
        fadeAnimator?.cancel()
        previousBlur = drawnBlur ?: blurred
        blurred = result
        // Keep the last drawn blend intact as the next fade's starting bitmap.
        if (blendBuffer === previousBlur) blendBuffer = null
        blendBufferAlpha = -1

        fadeAlpha = 0f
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 200L
            interpolator = LinearInterpolator()
            addUpdateListener { animation ->
                fadeAlpha = GlassMath.fadeAlpha(animation.animatedFraction)
                if (animation.animatedFraction == 1f) {
                    fadeAnimator = null
                    previousBlur = null
                    blendBuffer = null
                }
                postInvalidateOnAnimation()
            }
        }
        fadeAnimator = animator
        animator.start()
    }

    private fun blendBackdrop(): Bitmap? {
        val previous = previousBlur
        val current = blurred
        val source = current ?: previous ?: return null
        val currentAlpha = (fadeAlpha * 255f).roundToInt()
        if (currentAlpha == 0) return previous
        if (currentAlpha == 255) return current
        blendBuffer?.let { if (blendBufferAlpha == currentAlpha) return it }
        val buffer = blendBuffer?.takeIf { it.width == source.width && it.height == source.height }
            ?: Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also { blendBuffer = it }
        buffer.eraseColor(0)
        val canvas = Canvas(buffer)
        blendBounds.set(0, 0, buffer.width, buffer.height)
        // Add premultiplied pixels with complementary weights to preserve backdrop opacity.
        if (previous != null) {
            blendPaint.alpha = 255 - currentAlpha
            canvas.drawBitmap(previous, null, blendBounds, blendPaint)
        }
        if (current != null) {
            blendPaint.alpha = currentAlpha
            canvas.drawBitmap(current, null, blendBounds, blendPaint)
        }
        blendBufferAlpha = currentAlpha
        return buffer
    }

    private fun finishFade() {
        fadeAnimator?.cancel()
        fadeAnimator = null
        fadeAlpha = 1f
        previousBlur = null
        drawnBlur = null
        blendBuffer = null
    }

    private inline fun restyle(update: GlassRenderer.() -> Unit) {
        renderer.update()
        invalidate()
    }

    private fun Float.nonNegative(default: Float): Float = if (isFinite()) coerceAtLeast(0f) else default

    private data class Source(val bitmap: Bitmap, val generation: Int) {
        fun matches(other: Source): Boolean {
            if (bitmap === other.bitmap) return generation == other.generation
            return !bitmap.isRecycled && generation == bitmap.generationId &&
                bitmap.config != Bitmap.Config.HARDWARE && other.bitmap.config != Bitmap.Config.HARDWARE &&
                bitmap.colorSpace == other.bitmap.colorSpace && bitmap.sameAs(other.bitmap)
        }
    }
}
