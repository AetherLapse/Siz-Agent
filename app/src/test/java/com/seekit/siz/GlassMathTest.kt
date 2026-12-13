package com.seekit.siz

import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassMathTest {
    @Test fun `fade alpha starts at zero and ends at one`() {
        assertEquals(0f, GlassMath.fadeAlpha(0f), EPSILON)
        assertEquals(1f, GlassMath.fadeAlpha(1f), EPSILON)
    }

    @Test fun `fade alpha increases and decelerates`() {
        val steps = (0..10).map { GlassMath.fadeAlpha(it / 10f) }.zipWithNext { start, end -> end - start }
        assertTrue(steps.all { it > 0f })
        assertTrue(steps.zipWithNext().all { (earlier, later) -> earlier > later })
    }

    @Test fun `fade alpha clamps progress outside the animation range`() {
        assertEquals(0f, GlassMath.fadeAlpha(-.5f), EPSILON)
        assertEquals(1f, GlassMath.fadeAlpha(1.5f), EPSILON)
    }

    @Test fun `distance is negative inside and positive outside`() {
        assertEquals(-30f, GlassMath.edge(60f, 30f, 120f, 60f, 12f).distance, EPSILON)
        assertEquals(0f, GlassMath.edge(60f, 0f, 120f, 60f, 12f).distance, EPSILON)
        assertEquals(4f, GlassMath.edge(60f, -4f, 120f, 60f, 12f).distance, EPSILON)
    }

    @Test fun `the corner uses radial distance instead of the rectangular edge`() {
        val edge = GlassMath.edge(0f, 0f, 120f, 60f, 12f)
        assertEquals(12f * (sqrt(2f) - 1f), edge.distance, EPSILON)
        assertEquals(-1f / sqrt(2f), edge.normalX, EPSILON)
        assertEquals(edge.normalX, edge.normalY, EPSILON)
    }

    @Test fun `the gradient points out of straight edges`() {
        assertEquals(GlassMath.Edge(0f, -1f, 0f), GlassMath.edge(0f, 30f, 120f, 60f, 12f))
        assertEquals(GlassMath.Edge(0f, 1f, 0f), GlassMath.edge(120f, 30f, 120f, 60f, 12f))
        assertEquals(GlassMath.Edge(0f, 0f, -1f), GlassMath.edge(60f, 0f, 120f, 60f, 12f))
    }

    @Test fun `radius is capped by the short dimension`() {
        assertEquals(30f, GlassMath.cornerRadius(100f, 120f, 60f), EPSILON)
        assertEquals(0f, GlassMath.cornerRadius(-4f, 120f, 60f), EPSILON)
        assertEquals(12f, GlassMath.cornerRadius(12f, 120f, 60f), EPSILON)
    }

    @Test fun `taper reaches zero one refraction height inward`() {
        assertEquals(1f, GlassMath.taper(0f, 16f), EPSILON)
        assertEquals(.5f, GlassMath.taper(-8f, 16f), EPSILON)
        assertEquals(0f, GlassMath.taper(-16f, 16f), EPSILON)
        assertEquals(0f, GlassMath.taper(-40f, 16f), EPSILON)
        assertEquals(0f, GlassMath.taper(0f, 0f), EPSILON)
    }

    @Test fun `the taper rolls off smoothly`() {
        assertTrue(GlassMath.taper(-1f, 16f) > 15f / 16f)
        assertTrue(GlassMath.taper(-15f, 16f) < 1f / 16f)
    }

    @Test fun `RG encodes signed displacement with a neutral midpoint`() {
        val left = GlassMath.edge(0f, 30f, 120f, 60f, 12f)
        assertEquals(1f, GlassMath.mapChannel(left.normalX, 1f), EPSILON)
        assertEquals(.5f, GlassMath.mapChannel(left.normalY, 1f), EPSILON)
        assertEquals(.5f, GlassMath.mapChannel(left.normalX, 0f), EPSILON)
        val bottom = GlassMath.edge(60f, 60f, 120f, 60f, 12f)
        assertEquals(.5f, GlassMath.mapChannel(bottom.normalX, 1f), EPSILON)
        assertEquals(0f, GlassMath.mapChannel(bottom.normalY, 1f), EPSILON)
    }

    @Test fun `saturation clamps to the supported filter range`() {
        assertEquals(0f, GlassMath.saturation(-1f), EPSILON)
        assertEquals(2.5f, GlassMath.saturation(2.5f), EPSILON)
        assertEquals(50f, GlassMath.saturation(50f), EPSILON)
        assertEquals(50f, GlassMath.saturation(Float.POSITIVE_INFINITY), EPSILON)
        assertEquals(2.5f, GlassMath.saturation(Float.NaN), EPSILON)
    }

    @Test fun `reduced size rounds up and never yields an empty bitmap`() {
        val scale = GlassMath.DOWNSCALE
        assertEquals(1, GlassMath.reducedSize(0))
        assertEquals(1, GlassMath.reducedSize(1))
        assertEquals(1, GlassMath.reducedSize(scale))
        assertEquals(2, GlassMath.reducedSize(scale + 1))
        assertEquals((361 + scale - 1) / scale, GlassMath.reducedSize(361))
    }

    @Test fun `blur sigma is unchanged at density one`() {
        assertEquals(24f, GlassMath.blurSigma(24f, 1f), EPSILON)
    }

    @Test fun `blur sigma triples at density three`() {
        assertEquals(72f, GlassMath.blurSigma(24f, 3f), EPSILON)
    }

    @Test fun `blur sigma is at least one pixel`() {
        assertEquals(1f, GlassMath.blurSigma(.25f, 3f), EPSILON)
    }

    @Test fun `default blur sigma is at least twelve dp`() {
        assertTrue(GlassMath.DEFAULT_BLUR_SIGMA_DP >= 12f)
    }

    @Test fun `the rim fades inward with a top left bias`() {
        val top = GlassMath.edge(60f, 0f, 120f, 60f, 12f)
        val bottom = GlassMath.edge(60f, 60f, 120f, 60f, 12f)
        val inside = GlassMath.edge(60f, 3f, 120f, 60f, 12f)
        val center = GlassMath.edge(60f, 30f, 120f, 60f, 12f)
        assertTrue(GlassMath.rimAlpha(top, 4f) > GlassMath.rimAlpha(bottom, 4f))
        assertTrue(GlassMath.rimAlpha(top, 4f) > GlassMath.rimAlpha(inside, 4f))
        assertEquals(0f, GlassMath.rimAlpha(center, 4f), EPSILON)
    }

    @Test fun `box passes preserve the Gaussian variance at quarter resolution`() {
        val sigma = 1f / GlassMath.DOWNSCALE
        val kernel = GlassMath.boxKernel(sigma)
        assertEquals(0, kernel.radius)
        val variance = 3f * (2f * kernel.outerWeight) / (1f + 2f * kernel.outerWeight)
        assertEquals(sigma * sigma, variance, EPSILON)
    }

    @Test fun `wider kernels keep the Gaussian variance`() {
        val sigma = 10.5f
        val (radius, outerWeight) = GlassMath.boxKernel(sigma)
        val innerSquares = (-radius..radius).sumOf { it * it }
        val outer = radius + 1f
        val variance = 3f * (innerSquares + 2f * outer * outer * outerWeight) / (2f * radius + 1f + 2f * outerWeight)
        assertEquals(sigma * sigma, variance, EPSILON)
    }

    private companion object {
        const val EPSILON = .0001f
    }
}
