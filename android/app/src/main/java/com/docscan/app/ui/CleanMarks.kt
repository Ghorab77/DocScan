package com.docscan.app.ui

import android.graphics.Bitmap
import android.graphics.RectF
import com.docscan.app.data.PageEntity
import com.docscan.app.image.Cleanup
import com.docscan.app.image.Geometry
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.PageStore
import com.docscan.app.image.Quad
import kotlin.math.max
import kotlin.math.min

/**
 * What clean-up found on a page (design 4.6) and where: finger and desk-edge regions as rectangles
 * from 0 to 1 over the page as shown (rotation applied), and the page's width over height, for the
 * dashed marks over the preview.
 */
data class CleanMarks(val report: Cleanup.Report, val fingers: List<RectF>, val edges: List<RectF>, val aspect: Float) {
    companion object {
        /** Side of the copy the regions are measured on (Cleanup checks a copy of about this size too). */
        private const val SIDE = 512

        fun find(store: PageStore, page: PageEntity): CleanMarks? {
            val (source, quad) = ImageProcessor.decodePage(store.source(page.id), Quad.fromJson(page.quad), 1600) ?: return null
            val warped = Geometry.warp(source, quad, 1600)
            val report = Cleanup.report(warped)
            val small = ImageProcessor.capSize(warped, SIDE)
            val fingers = if (report.fingers) boxes(changed(small, Cleanup.removeFingers(small))) else emptyList()
            val edges = if (report.edges) strips(changed(small, Cleanup.cleanEdges(small))) else emptyList()
            val turn = ((page.rotation % 4) + 4) % 4
            val aspect = if (turn % 2 == 1) warped.height.toFloat() / warped.width else warped.width.toFloat() / warped.height
            return CleanMarks(report, fingers.map { turned(it, turn) }, edges.map { turned(it, turn) }, aspect)
        }

        private class Mask(val w: Int, val h: Int, val on: BooleanArray)

        private fun changed(a: Bitmap, b: Bitmap): Mask {
            val w = a.width; val h = a.height
            if (a === b || b.width != w || b.height != h) return Mask(w, h, BooleanArray(w * h))
            val pa = IntArray(w * h).also { a.getPixels(it, 0, w, 0, 0, w, h) }
            val pb = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
            return Mask(w, h, BooleanArray(w * h) { pa[it] != pb[it] })
        }

        /** Bounding boxes of the changed regions (4-connected), ignoring specks. */
        private fun boxes(m: Mask): List<RectF> {
            val n = m.w * m.h
            val seen = BooleanArray(n)
            val stack = IntArray(n)
            val out = ArrayList<RectF>()
            for (start in 0 until n) {
                if (!m.on[start] || seen[start]) continue
                var top = 0; var count = 0
                var x0 = m.w; var y0 = m.h; var x1 = 0; var y1 = 0
                stack[top++] = start; seen[start] = true
                while (top > 0) {
                    val i = stack[--top]; count++
                    val x = i % m.w; val y = i / m.w
                    x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
                    if (x > 0 && m.on[i - 1] && !seen[i - 1]) { seen[i - 1] = true; stack[top++] = i - 1 }
                    if (x < m.w - 1 && m.on[i + 1] && !seen[i + 1]) { seen[i + 1] = true; stack[top++] = i + 1 }
                    if (y > 0 && m.on[i - m.w] && !seen[i - m.w]) { seen[i - m.w] = true; stack[top++] = i - m.w }
                    if (y < m.h - 1 && m.on[i + m.w] && !seen[i + m.w]) { seen[i + m.w] = true; stack[top++] = i + m.w }
                }
                if (count >= n * 0.0005) out += RectF(x0.toFloat() / m.w, y0.toFloat() / m.h, (x1 + 1f) / m.w, (y1 + 1f) / m.h)
            }
            return out
        }

        /** One strip per cleaned side: as deep as the deepest run from that side, as long as the rows it covers. */
        private fun strips(m: Mask): List<RectF> {
            val out = ArrayList<RectF>()
            fun side(lines: Int, at: (line: Int, depth: Int) -> Int, across: Int, make: (depth: Float, from: Float, to: Float) -> RectF) {
                var deepest = 0; var first = -1; var last = -1
                for (l in 0 until lines) {
                    var d = 0
                    while (d < across / 3 && m.on[at(l, d)]) d++
                    if (d > 0) { deepest = max(deepest, d); if (first < 0) first = l; last = l }
                }
                if (deepest > 0 && last - first + 1 >= lines / 4) out += make(deepest.toFloat() / across, first.toFloat() / lines, (last + 1f) / lines)
            }
            side(m.h, { y, d -> y * m.w + d }, m.w) { d, a, b -> RectF(0f, a, d, b) }
            side(m.h, { y, d -> y * m.w + (m.w - 1 - d) }, m.w) { d, a, b -> RectF(1f - d, a, 1f, b) }
            side(m.w, { x, d -> d * m.w + x }, m.h) { d, a, b -> RectF(a, 0f, b, d) }
            side(m.w, { x, d -> (m.h - 1 - d) * m.w + x }, m.h) { d, a, b -> RectF(a, 1f - d, b, 1f) }
            return out
        }

        /** [r] after the page is turned [quarters] quarter turns clockwise (as the page is drawn). */
        private fun turned(r: RectF, quarters: Int): RectF = when (quarters) {
            1 -> RectF(1f - r.bottom, r.left, 1f - r.top, r.right)
            2 -> RectF(1f - r.right, 1f - r.bottom, 1f - r.left, 1f - r.top)
            3 -> RectF(r.top, 1f - r.right, r.bottom, 1f - r.left)
            else -> r
        }
    }
}
