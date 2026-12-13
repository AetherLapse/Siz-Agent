package com.seekit.siz

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import kotlin.math.roundToInt

internal class GlassRenderer(private val density: Float) {
    var radius = 0f
    var tint = 0
    var saturation = GlassMath.DEFAULT_SATURATION
    var brightness = GlassMath.DEFAULT_BRIGHTNESS
    var refractionScale = GlassMath.DEFAULT_REFRACTION_DP * density
    var refractionHeight = GlassMath.DEFAULT_REFRACTION_HEIGHT_DP * density
    var specularStrength = 1f

    private val bounds = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var refraction: Refraction? = null
    private var base: Shader? = null
    private var rim: Shader? = null
    private var saturatedRim: Shader? = null
    private var saturationFilter: ColorMatrixColorFilter? = null
    private var prepared: Parameters? = null

    fun draw(canvas: Canvas, width: Int, height: Int, backdrop: Bitmap?) {
        val corner = prepareForDraw(canvas, width, height, backdrop) ?: return
        drawLayer(canvas, corner, base)
        drawLayer(canvas, corner, saturatedRim, specularStrength, saturationFilter)
        paint.color = tint
        canvas.drawRoundRect(bounds, corner, corner, paint)
        drawLayer(canvas, corner, rim, .42f * specularStrength)
    }

    fun drawBackdrop(canvas: Canvas, width: Int, height: Int, backdrop: Bitmap?, alpha: Float) {
        if (backdrop == null || alpha <= 0f) return
        val corner = prepareForDraw(canvas, width, height, backdrop) ?: return
        drawLayer(canvas, corner, base, alpha.coerceAtMost(1f))
    }

    private fun prepareForDraw(canvas: Canvas, width: Int, height: Int, backdrop: Bitmap?): Float? {
        if (width <= 0 || height <= 0) return null
        val hardwareRefraction = Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated && refractionScale > 0f
        val corner = GlassMath.cornerRadius(radius, width.toFloat(), height.toFloat())
        val parameters = Parameters(width, height, corner, backdrop, backdrop?.generationId, brightness, saturation,
            hardwareRefraction, refractionScale, refractionHeight, specularStrength > 0f)
        if (prepared != parameters) prepare(parameters)
        return corner
    }

    private fun drawLayer(
        canvas: Canvas,
        corner: Float,
        shader: Shader?,
        opacity: Float = 1f,
        filter: ColorMatrixColorFilter? = null,
    ) {
        if (shader == null || opacity <= 0f) return
        paint.shader = shader
        paint.alpha = (opacity * 255f).roundToInt()
        paint.colorFilter = filter
        canvas.drawRoundRect(bounds, corner, corner, paint)
        paint.shader = null
        paint.colorFilter = null
    }

    private fun prepare(parameters: Parameters) {
        prepared = parameters
        val (width, height, corner, backdrop) = parameters
        bounds.set(0f, 0f, width.toFloat(), height.toFloat())
        base = backdrop?.let { bitmap ->
            val source = scaledShader(brighten(bitmap), width, height)
            if (Build.VERSION.SDK_INT >= 33 && parameters.refract) {
                val effect = refraction ?: Refraction().also { refraction = it }
                effect.update(source, parameters)
            } else source
        }
        rim = if (parameters.showRim) scaledShader(rimMask(width, height, corner), width, height) else null
        val baseShader = base
        val rimShader = rim
        // DST_IN applies the procedural specular mask to the displaced layer; the paint saturates its RGB.
        saturatedRim = if (baseShader != null && rimShader != null) {
            ComposeShader(baseShader, rimShader, PorterDuff.Mode.DST_IN)
        } else null
        saturationFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(saturation) })
    }

    private fun brighten(backdrop: Bitmap): Bitmap {
        if (brightness == 1f) return backdrop
        val bitmap = Bitmap.createBitmap(backdrop.width, backdrop.height, Bitmap.Config.ARGB_8888)
        val matrix = ColorMatrix().apply { setScale(brightness, brightness, brightness, 1f) }
        val filterPaint = Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) }
        Canvas(bitmap).drawBitmap(backdrop, 0f, 0f, filterPaint)
        return bitmap
    }

    private fun rimMask(width: Int, height: Int, corner: Float): Bitmap {
        val key = MaskKey(width, height, corner, density)
        masks.get(key)?.let { return it }
        val maskWidth = (width + 1) / 2
        val maskHeight = (height + 1) / 2
        val pixels = IntArray(maskWidth * maskHeight)
        for (y in 0 until maskHeight) {
            val py = (y + .5f) * height / maskHeight
            for (x in 0 until maskWidth) {
                val px = (x + .5f) * width / maskWidth
                val edge = GlassMath.edge(px, py, width.toFloat(), height.toFloat(), corner)
                val alpha = (GlassMath.rimAlpha(edge, 3f * density) * 255f).roundToInt()
                pixels[y * maskWidth + x] = (alpha shl 24) or 0xFFFFFF
            }
        }
        return Bitmap.createBitmap(pixels, maskWidth, maskHeight, Bitmap.Config.ARGB_8888).also { masks.put(key, it) }
    }

    private fun scaledShader(bitmap: Bitmap, width: Int, height: Int) =
        BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height) })
            if (Build.VERSION.SDK_INT >= 33) filterMode = BitmapShader.FILTER_MODE_LINEAR
        }

    @RequiresApi(33)
    private class Refraction {
        private val shader = RuntimeShader(GlassMath.REFRACTION)

        fun update(source: Shader, parameters: Parameters): Shader = shader.apply {
            setInputShader("backdrop", source)
            setFloatUniform("halfSize", parameters.width * .5f, parameters.height * .5f)
            setFloatUniform("corner", parameters.corner)
            setFloatUniform("refractionScale", parameters.scale)
            setFloatUniform("refractionHeight", parameters.band)
        }
    }

    private data class Parameters(
        val width: Int,
        val height: Int,
        val corner: Float,
        val backdrop: Bitmap?,
        val backdropGeneration: Int?,
        val brightness: Float,
        val saturation: Float,
        val refract: Boolean,
        val scale: Float,
        val band: Float,
        val showRim: Boolean,
    )

    private data class MaskKey(val width: Int, val height: Int, val corner: Float, val density: Float)

    private companion object {
        val masks = object : LruCache<MaskKey, Bitmap>(1024 * 1024) {
            override fun sizeOf(key: MaskKey, value: Bitmap): Int = value.allocationByteCount
        }
    }
}
