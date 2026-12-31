package com.docscan.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.max

/**
 * The result page seen closer, to check its quality: two fingers, 1x to [MOST], moved about while closer.
 * It only changes how the page is drawn, never the page. Read while drawing.
 * [area]: where the page may be. [half]: half the page's width and height as it lies there at 1x, centred.
 */
internal class PageZoom {
    var scale by mutableFloatStateOf(1f)
        private set
    private var moved by mutableStateOf(Offset.Zero)
    var area = Rect.Zero
    var half = Size.Zero

    /** How far the page is moved from where it lies at 1x: never so far that it comes away from [area]'s sides. */
    val offset: Offset
        get() {
            val x = max(0f, half.width * scale - area.width / 2)
            val y = max(0f, half.height * scale - area.height / 2)
            return Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
        }

    /** The fingers, centred on [at], moved by [pan] and spread by [by]: what lies under them stays under them. */
    fun transform(at: Offset, pan: Offset, by: Float) {
        val next = (scale * by).coerceIn(1f, MOST)
        val from = at - area.center
        val to = from - (from - offset) * (next / scale) + pan
        scale = next
        moved = to
        moved = offset
    }

    /** A double tap: closer at that spot, or back. */
    fun toggle(at: Offset) {
        if (scale > 1f) reset() else transform(at, Offset.Zero, DOUBLE_TAP)
    }

    fun reset() {
        scale = 1f
        moved = Offset.Zero
    }

    /** Corners (x, y pairs) as they are seen. */
    fun seen(points: FloatArray): FloatArray {
        if (scale == 1f) return points
        val c = area.center
        val o = offset
        return FloatArray(points.size) { if (it % 2 == 0) c.x + (points[it] - c.x) * scale + o.x else c.y + (points[it] - c.y) * scale + o.y }
    }

    companion object {
        const val MOST = 5f
        const val DOUBLE_TAP = 2.5f
    }
}
