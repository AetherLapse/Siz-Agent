package com.seekit.siz

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import kotlin.math.roundToInt

internal object GlassBlur {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun request(source: Bitmap, width: Int, height: Int, sigma: Float, onReady: (Bitmap?) -> Unit) {
        // Providers may reuse mutable buffers on the next pre-draw.
        val snapshot = if (source.isMutable) source.copy(Bitmap.Config.ARGB_8888, false) else source
        worker.execute {
            val blurred = snapshot?.let { runCatching { blur(it, width, height, sigma) }.getOrNull() }
            main.post { onReady(blurred) }
        }
    }

    private fun blur(source: Bitmap, width: Int, height: Int, sigma: Float): Bitmap {
        val smallWidth = GlassMath.reducedSize(width)
        val smallHeight = GlassMath.reducedSize(height)
        val bitmap = Bitmap.createBitmap(smallWidth, smallHeight, Bitmap.Config.ARGB_8888)
        val readable = if (source.config == Bitmap.Config.HARDWARE) {
            checkNotNull(source.copy(Bitmap.Config.ARGB_8888, false))
        } else source
        Canvas(bitmap).drawBitmap(readable, null, Rect(0, 0, smallWidth, smallHeight), Paint(Paint.FILTER_BITMAP_FLAG))

        val pixels = IntArray(smallWidth * smallHeight)
        val scratch = IntArray(pixels.size)
        bitmap.getPixels(pixels, 0, smallWidth, 0, 0, smallWidth, smallHeight)
        for (index in pixels.indices) pixels[index] = premultiply(pixels[index])
        val horizontal = GlassMath.boxKernel(sigma * smallWidth / width)
        val vertical = GlassMath.boxKernel(sigma * smallHeight / height)
        repeat(3) {
            sweep(pixels, scratch, smallHeight, smallWidth, smallWidth, 1, horizontal)
            sweep(scratch, pixels, smallWidth, smallHeight, 1, smallWidth, vertical)
        }
        for (index in pixels.indices) pixels[index] = unpremultiply(pixels[index])
        bitmap.setPixels(pixels, 0, smallWidth, 0, 0, smallWidth, smallHeight)
        return bitmap
    }

    private fun sweep(
        source: IntArray,
        output: IntArray,
        lines: Int,
        length: Int,
        lineStride: Int,
        pixelStride: Int,
        kernel: GlassMath.BoxKernel,
    ) {
        output.fill(0)
        val radius = kernel.radius
        val outer = kernel.outerWeight
        val divisor = 2 * radius + 1 + 2f * outer
        for (line in 0 until lines) {
            val start = line * lineStride
            for (shift in 0..24 step 8) {
                fun channel(position: Int) =
                    (source[start + position.coerceIn(0, length - 1) * pixelStride] ushr shift) and 0xff

                var sum = 0
                for (offset in -radius..radius) sum += channel(offset)
                for (position in 0 until length) {
                    val left = channel(position - radius - 1)
                    val right = channel(position + radius + 1)
                    val value = ((sum + outer * (left + right)) / divisor).roundToInt()
                    val index = start + position * pixelStride
                    output[index] = output[index] or (value shl shift)
                    sum += right - channel(position - radius)
                }
            }
        }
    }

    private fun premultiply(pixel: Int): Int {
        val alpha = pixel ushr 24
        if (alpha == 255) return pixel
        var result = alpha shl 24
        for (shift in 0..16 step 8) {
            val channel = (pixel ushr shift) and 0xff
            result = result or (((channel * alpha + 127) / 255) shl shift)
        }
        return result
    }

    private fun unpremultiply(pixel: Int): Int {
        val alpha = pixel ushr 24
        if (alpha == 0 || alpha == 255) return pixel
        var result = alpha shl 24
        for (shift in 0..16 step 8) {
            val channel = (pixel ushr shift) and 0xff
            result = result or (((channel * 255 + alpha / 2) / alpha).coerceAtMost(255) shl shift)
        }
        return result
    }
}
