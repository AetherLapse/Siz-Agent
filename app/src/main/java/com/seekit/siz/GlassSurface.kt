package com.seekit.siz

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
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
    private var provider: (() -> Bitmap?)? = null
    private var backdrop: Bitmap? = null
    private var blurred: Bitmap? = null
    private var previousBlur: Bitmap? = null
    private var drawnBlur: Bitmap? = null
    private var blendBuffer: Bitmap? = null
    private var blendBufferAlpha = -1
    private var fadeAlpha = 1f
    private var fadeAnimator: ValueAnimator? = null
    private val blendPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private var blurSigma: Float = defaultBlurSigma
    private var lastRequest: Source? = null
    private var sourceVersion = 0
    private var blurring = false
    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        updateBackdrop()
        true
    }

    init {
        setWillNotDraw(false)
    }

    /** The bitmap covers the surface's rectangular bounds, before rounding and refraction. */
    fun setBackdrop(bitmap: Bitmap?) {
        backdrop = bitmap
        resetBackdrop()
    }

    /** The provider runs on the UI thread before draw. A null result allows the other sources to supply pixels. */
    fun setBackdropProvider(provider: (() -> Bitmap?)?) {
        this.provider = provider
        resetBackdrop()
    }

    fun setCornerRadius(px: Float) = restyle { radius = px.nonNegative(0f) }
    fun setTint(color: Int) = restyle { tint = color }
    fun setBlurSigma(px: Float) {
        val sigma = px.nonNegative(defaultBlurSigma).coerceAtLeast(1f)
        if (blurSigma == sigma) return
        blurSigma = sigma
        resetBackdrop()
    }

    fun setSaturation(value: Float = GlassMath.DEFAULT_SATURATION) = restyle { saturation = GlassMath.saturation(value) }
    fun setBrightness(value: Float = GlassMath.DEFAULT_BRIGHTNESS) = restyle {
        brightness = value.nonNegative(GlassMath.DEFAULT_BRIGHTNESS)
    }
    fun setRefractionScale(px: Float = GlassMath.DEFAULT_REFRACTION_DP * density) = restyle {
        refractionScale = px.nonNegative(GlassMath.DEFAULT_REFRACTION_DP * density)
    }
    fun setSpecularStrength(value: Float = 1f) = restyle { specularStrength = value.nonNegative(1f).coerceAtMost(1f) }

    internal fun setRefractionHeight(px: Float) = restyle { refractionHeight = px.coerceAtLeast(1f) }
    internal fun captureBackdrop(scene: View): Bitmap? = capture.capture(scene)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(preDraw)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(preDraw)
        capture.clear()
        resetBackdrop(clearDisplayed = true)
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

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        resetBackdrop(clearDisplayed = true)
    }

    private fun updateBackdrop() {
        if (blurring || !isShown || width <= 0 || height <= 0 || !getLocalVisibleRect(visibleBounds)) return
        val bitmap = provider?.invoke()?.takeUnless { it.isRecycled }
            ?: backdrop?.takeUnless { it.isRecycled }
            ?: captureBackdrop(rootView)
        if (bitmap == null) {
            if (lastRequest != null || blurred != null) {
                resetBackdrop()
                fadeToBackdrop(null)
            }
            return
        }
        val request = Source(bitmap, bitmap.generationId, width, height)
        if (lastRequest?.matches(request) == true) {
            // Use the most recent provider buffer as the reference for the next frame.
            lastRequest = request
            return
        }
        lastRequest = request
        blurring = true
        val version = sourceVersion
        GlassBlur.request(bitmap, width, height, sigma = blurSigma) { result ->
            blurring = false
            if (isAttachedToWindow && version == sourceVersion && width == request.width && height == request.height) {
                fadeToBackdrop(result)
            }
            // The next pre-draw can pick up any changes made while the worker was busy.
            if (isAttachedToWindow) invalidate()
        }
    }

    private fun fadeToBackdrop(result: Bitmap?) {
        fadeAnimator?.cancel()
        fadeAnimator = null
        blurred = result
        previousBlur = drawnBlur
        // Keep the last drawn blend intact as the next fade's starting bitmap.
        if (blendBuffer === previousBlur) blendBuffer = null
        blendBufferAlpha = -1
        if (previousBlur === result) {
            fadeAlpha = 1f
            previousBlur = null
            blendBuffer = null
            postInvalidateOnAnimation()
            return
        }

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
        val buffer = blendBuffer ?: Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            .also { blendBuffer = it }
        buffer.eraseColor(0)
        val canvas = Canvas(buffer)
        // Add premultiplied pixels with complementary weights to preserve backdrop opacity.
        if (previous != null) {
            blendPaint.alpha = 255 - currentAlpha
            canvas.drawBitmap(previous, 0f, 0f, blendPaint)
        }
        if (current != null) {
            blendPaint.alpha = currentAlpha
            canvas.drawBitmap(current, 0f, 0f, blendPaint)
        }
        blendBufferAlpha = currentAlpha
        return buffer
    }

    private fun resetBackdrop(clearDisplayed: Boolean = false) {
        sourceVersion++
        lastRequest = null
        if (clearDisplayed) {
            fadeAnimator?.cancel()
            fadeAnimator = null
            fadeAlpha = 1f
            previousBlur = null
            drawnBlur = null
            blendBuffer = null
            blurred = null
        }
        invalidate()
    }

    private inline fun restyle(update: GlassRenderer.() -> Unit) {
        renderer.update()
        invalidate()
    }

    private fun Float.nonNegative(default: Float): Float = if (isFinite()) coerceAtLeast(0f) else default

    private data class Source(val bitmap: Bitmap, val generation: Int, val width: Int, val height: Int) {
        fun matches(other: Source): Boolean {
            if (width != other.width || height != other.height) return false
            if (bitmap === other.bitmap) return generation == other.generation
            return !bitmap.isRecycled && generation == bitmap.generationId &&
                bitmap.config != Bitmap.Config.HARDWARE && other.bitmap.config != Bitmap.Config.HARDWARE &&
                bitmap.colorSpace == other.bitmap.colorSpace && bitmap.sameAs(other.bitmap)
        }
    }
}
