package com.seekit.siz

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.view.View
import android.view.ViewGroup

/** Renders the ancestor backgrounds and earlier siblings into the glass's local coordinates. */
internal class GlassBackdropCapture(private val surface: View) {
    private var previous: Bitmap? = null
    private var scratch: Bitmap? = null

    fun capture(root: View): Bitmap? {
        val path = ArrayList<View>()
        val toRoot = Matrix()
        var child = surface
        while (child !== root) {
            val parent = child.parent as? ViewGroup ?: return null
            path.add(child)
            toRoot.postConcat(child.matrix)
            toRoot.postTranslate((child.left - parent.scrollX).toFloat(), (child.top - parent.scrollY).toFloat())
            child = parent
        }
        val toSurface = Matrix()
        if (path.isEmpty() || !toRoot.invert(toSurface)) return null

        val width = GlassMath.reducedSize(surface.width)
        val height = GlassMath.reducedSize(surface.height)
        val bitmap = scratch?.takeIf { it.width == width && it.height == height }
            ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bitmap)
        canvas.scale(width.toFloat() / surface.width, height.toFloat() / surface.height)
        canvas.concat(toSurface)
        if (runCatching { drawBehind(canvas, root as ViewGroup, path) }.isFailure) return null

        if (bitmap.sameAs(previous)) {
            scratch = bitmap
            return previous
        }
        scratch = previous
        previous = bitmap
        return bitmap
    }

    fun clear() {
        previous = null
        scratch = null
    }

    private fun drawBehind(canvas: Canvas, root: ViewGroup, path: List<View>) {
        var group = root
        for (child in path.asReversed()) {
            // Background bounds are normally set by View.draw, which may not have run on the first pre-draw.
            group.background?.let { background ->
                background.setBounds(0, 0, group.width, group.height)
                background.draw(canvas)
            }
            if (group.clipToPadding) {
                canvas.clipRect(group.paddingLeft, group.paddingTop,
                    group.width - group.paddingRight, group.height - group.paddingBottom)
            }
            val index = group.indexOfChild(child)
            val siblings = (0 until group.childCount).filter { i ->
                val sibling = group.getChildAt(i)
                sibling.visibility == View.VISIBLE && (sibling.z < child.z || sibling.z == child.z && i < index)
            }.sortedBy { group.getChildAt(it).z }
            for (sibling in siblings) drawSibling(canvas, group, group.getChildAt(sibling))
            if (child === surface) return
            placeChild(canvas, group, child)
            group = child as ViewGroup
        }
    }

    private fun drawSibling(canvas: Canvas, parent: ViewGroup, sibling: View) {
        val save = canvas.save()
        try {
            placeChild(canvas, parent, sibling)
            if (sibling.alpha <= 0f || outsideClip(canvas, sibling)) return
            if (sibling.alpha < 1f) {
                canvas.saveLayerAlpha(0f, 0f, sibling.width.toFloat(), sibling.height.toFloat(),
                    (sibling.alpha * 255).toInt())
            }
            canvas.translate(-sibling.scrollX.toFloat(), -sibling.scrollY.toFloat())
            sibling.draw(canvas)
        } finally {
            canvas.restoreToCount(save)
        }
    }

    @Suppress("DEPRECATION")
    private fun outsideClip(canvas: Canvas, view: View): Boolean =
        canvas.quickReject(0f, 0f, view.width.toFloat(), view.height.toFloat(), Canvas.EdgeType.AA)

    private fun placeChild(canvas: Canvas, parent: ViewGroup, child: View) {
        canvas.translate((child.left - parent.scrollX).toFloat(), (child.top - parent.scrollY).toFloat())
        canvas.concat(child.matrix)
        if (parent.clipChildren) canvas.clipRect(0, 0, child.width, child.height)
        child.clipBounds?.let { canvas.clipRect(it) }
    }
}
