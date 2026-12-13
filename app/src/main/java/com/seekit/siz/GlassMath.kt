package com.seekit.siz

import kotlin.math.abs
import kotlin.math.sqrt

internal object GlassMath {
    const val DOWNSCALE = 2
    const val DEFAULT_BLUR_SIGMA_DP = 24f
    const val DEFAULT_SATURATION = 2.5f
    const val DEFAULT_BRIGHTNESS = 1.5f
    const val DEFAULT_REFRACTION_DP = 28f
    const val DEFAULT_REFRACTION_HEIGHT_DP = 16f

    data class Edge(val distance: Float, val normalX: Float, val normalY: Float)
    data class BoxKernel(val radius: Int, val outerWeight: Float)

    fun blurSigma(dp: Float, density: Float): Float = (dp * density).coerceAtLeast(1f)

    fun fadeAlpha(progress: Float): Float {
        val remaining = 1f - progress.coerceIn(0f, 1f)
        return 1f - remaining * remaining
    }

    fun reducedSize(pixels: Int): Int = (pixels / DOWNSCALE +
        if (pixels % DOWNSCALE == 0) 0 else 1).coerceAtLeast(1)

    fun saturation(value: Float): Float = if (value.isNaN()) DEFAULT_SATURATION else value.coerceIn(0f, 50f)

    fun cornerRadius(radius: Float, width: Float, height: Float): Float =
        radius.coerceIn(0f, minOf(width, height) * .5f)

    fun edge(x: Float, y: Float, width: Float, height: Float, radius: Float): Edge {
        val centerX = x - width * .5f
        val centerY = y - height * .5f
        val qx = abs(centerX) - width * .5f + radius
        val qy = abs(centerY) - height * .5f + radius
        val outsideX = qx.coerceAtLeast(0f)
        val outsideY = qy.coerceAtLeast(0f)
        val length = sqrt(outsideX * outsideX + outsideY * outsideY)
        val distance = length + minOf(maxOf(qx, qy), 0f) - radius
        val signX = if (centerX < 0f) -1f else 1f
        val signY = if (centerY < 0f) -1f else 1f
        return when {
            length > 0f -> Edge(distance, signX * outsideX / length, signY * outsideY / length)
            qx > qy -> Edge(distance, signX, 0f)
            else -> Edge(distance, 0f, signY)
        }
    }

    fun taper(distance: Float, height: Float): Float =
        if (height > 0f) smooth((1f + distance / height).coerceIn(0f, 1f)) else 0f

    fun mapChannel(normal: Float, taper: Float): Float = .5f - .5f * normal * taper

    fun rimAlpha(edge: Edge, bandWidth: Float): Float {
        val depth = -edge.distance
        if (depth > bandWidth + 2f) return 0f
        // Five taps of a one-pixel Gaussian along the SDF normal soften the band.
        val softened = .05449f * (rimBand(depth - 2f, bandWidth) + rimBand(depth + 2f, bandWidth)) +
            .24420f * (rimBand(depth - 1f, bandWidth) + rimBand(depth + 1f, bandWidth)) +
            .40262f * rimBand(depth, bandWidth)
        val light = -(edge.normalX + edge.normalY) * .7071068f
        return softened * (.72f + .22f * light)
    }

    private fun rimBand(depth: Float, width: Float): Float = smooth((1f - depth / width).coerceIn(0f, 1f))

    private fun smooth(t: Float): Float = t * t * (3f - 2f * t)

    // Match the variance of the requested Gaussian with three equal box passes.
    // Fractional end taps preserve a small blur even after quarter-scale sampling.
    fun boxKernel(sigma: Float): BoxKernel {
        val variance = sigma * sigma / 3f
        val radius = ((sqrt(1f + 12f * variance) - 1f) * .5f).toInt()
        val count = 2f * radius + 1f
        val innerVariance = radius * (radius + 1f) / 3f
        val outerDistance = radius + 1f
        val weight = (variance - innerVariance) * count / (2f * (outerDistance * outerDistance - variance))
        return BoxKernel(radius, weight.coerceIn(0f, 1f))
    }

    // AGSL counterpart to edge(), taper(), and mapChannel() above.
    const val REFRACTION = """
        uniform shader backdrop;
        uniform float2 halfSize;
        uniform float corner;
        uniform float refractionHeight;
        uniform float refractionScale;

        half4 main(float2 position) {
            float2 p = position - halfSize;
            float2 q = abs(p) - halfSize + corner;
            float2 outside = max(q, float2(0.0));
            float outsideLength = length(outside);
            float distance = outsideLength + min(max(q.x, q.y), 0.0) - corner;
            float t = smoothstep(-refractionHeight, 0.0, distance);
            if (t <= 0.0) return backdrop.eval(position);

            float2 gradient = q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0);
            if (outsideLength > 0.0) gradient = outside / outsideLength;
            float2 direction = float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
            float2 rg = float2(0.5) - 0.5 * gradient * direction * t;
            return backdrop.eval(position + refractionScale * (rg - float2(0.5)));
        }
    """
}
