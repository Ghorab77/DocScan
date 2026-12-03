package com.docscan.app.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import org.json.JSONArray
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Page outline on the source photo, normalized 0..1.
 * [c] = corners TL, TR, BR, BL as x,y pairs. [m] = optional edge midpoints
 * (top, right, bottom, left) for curved pages; null means straight edges.
 */
class Quad(val c: FloatArray, val m: FloatArray? = null) {
    fun toJson(): String = JSONArray().apply {
        c.forEach { put(it.toDouble()) }
        m?.forEach { put(it.toDouble()) }
    }.toString()

    fun straightMids(): FloatArray = FloatArray(8).also {
        for (e in 0 until 4) {
            val a = e; val b = (e + 1) % 4
            it[e * 2] = (c[a * 2] + c[b * 2]) / 2f
            it[e * 2 + 1] = (c[a * 2 + 1] + c[b * 2 + 1]) / 2f
        }
    }

    /** Left and right halves of an open book (split along the line between the top and bottom edge middles). */
    fun splitVertical(): Pair<Quad, Quad> {
        val mid = m ?: straightMids()
        val tx = mid[0]; val ty = mid[1]; val bx = mid[4]; val by = mid[5]
        val left = Quad(floatArrayOf(c[0], c[1], tx, ty, bx, by, c[6], c[7]))
        val right = Quad(floatArrayOf(tx, ty, c[2], c[3], c[4], c[5], bx, by))
        return left to right
    }

    companion object {
        val FULL = Quad(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))
        fun fromJson(s: String?): Quad? = runCatching {
            if (s.isNullOrEmpty()) return null
            val a = JSONArray(s)
            val v = FloatArray(a.length()) { a.getDouble(it).toFloat() }
            Quad(v.copyOfRange(0, 8), if (v.size >= 16) v.copyOfRange(8, 16) else null)
        }.getOrNull()
    }
}

object Geometry {

    /** Finds a page in a photo. Returns null when no clear page outline is found. */
    fun detect(bitmap: Bitmap): Quad? {
        val scale = 320f / max(bitmap.width, bitmap.height)
        val w = max(8, (bitmap.width * scale).roundToInt())
        val h = max(8, (bitmap.height * scale).roundToInt())
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val px = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
        val luma = IntArray(w * h) { val p = px[it]; ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000 }
        return detectLuma(luma, w, h)
    }

    /** Detection on a grayscale frame (camera preview). Coordinates normalized to the frame. */
    fun detectLuma(lumaIn: IntArray, w: Int, h: Int): Quad? {
        val luma = blur(lumaIn, w, h)
        val t = otsu(luma)
        for (bright in booleanArrayOf(true, false)) {
            val q = largestRegionQuad(luma, w, h, t, bright) ?: continue
            return q
        }
        return null
    }

    private fun blur(a: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0; var n = 0
            for (dy in -2..2) {
                val yy = y + dy
                if (yy < 0 || yy >= h) continue
                for (dx in -2..2) {
                    val xx = x + dx
                    if (xx < 0 || xx >= w) continue
                    s += a[yy * w + xx]; n++
                }
            }
            out[y * w + x] = s / n
        }
        return out
    }

    private fun otsu(a: IntArray): Int {
        val hist = IntArray(256)
        a.forEach { hist[it.coerceIn(0, 255)]++ }
        val total = a.size
        var sum = 0.0
        for (i in 0 until 256) sum += i * hist[i].toDouble()
        var sumB = 0.0; var wB = 0; var best = 0.0; var t = 128
        for (i in 0 until 256) {
            wB += hist[i]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += i * hist[i].toDouble()
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; t = i }
        }
        return t
    }

    private fun largestRegionQuad(luma: IntArray, w: Int, h: Int, t: Int, bright: Boolean): Quad? {
        val n = w * h
        val inside = BooleanArray(n) { if (bright) luma[it] > t else luma[it] <= t }
        val label = IntArray(n)
        val stack = IntArray(n)
        var bestLabel = 0; var bestArea = 0; var cur = 0
        var bestTouch = 0
        for (s in 0 until n) {
            if (!inside[s] || label[s] != 0) continue
            cur++
            var sp = 0; stack[sp++] = s; label[s] = cur
            var area = 0
            var touchL = false; var touchR = false; var touchT = false; var touchB = false
            while (sp > 0) {
                val i = stack[--sp]
                area++
                val x = i % w; val y = i / w
                if (x == 0) touchL = true
                if (x == w - 1) touchR = true
                if (y == 0) touchT = true
                if (y == h - 1) touchB = true
                if (x > 0 && inside[i - 1] && label[i - 1] == 0) { label[i - 1] = cur; stack[sp++] = i - 1 }
                if (x < w - 1 && inside[i + 1] && label[i + 1] == 0) { label[i + 1] = cur; stack[sp++] = i + 1 }
                if (y > 0 && inside[i - w] && label[i - w] == 0) { label[i - w] = cur; stack[sp++] = i - w }
                if (y < h - 1 && inside[i + w] && label[i + w] == 0) { label[i + w] = cur; stack[sp++] = i + w }
            }
            if (area > bestArea) {
                bestArea = area; bestLabel = cur
                bestTouch = listOf(touchL, touchR, touchT, touchB).count { it }
            }
        }
        // The page must be a clear region: not tiny, and not the whole background.
        if (bestArea < n * 0.12 || bestArea > n * 0.97 || bestTouch >= 4) return null

        // Boundary points of the region (left- and right-most per row is enough for a convex hull).
        val pts = ArrayList<FloatArray>()
        for (y in 0 until h) {
            var lx = -1; var rx = -1
            for (x in 0 until w) if (label[y * w + x] == bestLabel) { if (lx < 0) lx = x; rx = x }
            if (lx >= 0) { pts += floatArrayOf(lx.toFloat(), y.toFloat()); pts += floatArrayOf(rx + 1f, y.toFloat()) }
        }
        val hull = convexHull(pts)
        if (hull.size < 4) return null
        val quad = bestQuad(hull)
        val area = polyArea(quad)
        if (area < n * 0.12f) return null
        val ordered = orderCorners(quad)
        val c = FloatArray(8)
        for (i in 0 until 4) {
            c[i * 2] = (ordered[i][0] / w).coerceIn(0f, 1f)
            c[i * 2 + 1] = (ordered[i][1] / h).coerceIn(0f, 1f)
        }
        return Quad(c)
    }

    private fun convexHull(points: List<FloatArray>): List<FloatArray> {
        val p = points.sortedWith(compareBy<FloatArray>({ it[0] }, { it[1] }))
        if (p.size < 3) return p
        fun cross(o: FloatArray, a: FloatArray, b: FloatArray) = (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])
        val lower = ArrayList<FloatArray>()
        for (pt in p) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], pt) <= 0) lower.removeAt(lower.size - 1)
            lower += pt
        }
        val upper = ArrayList<FloatArray>()
        for (pt in p.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], pt) <= 0) upper.removeAt(upper.size - 1)
            upper += pt
        }
        lower.removeAt(lower.size - 1); upper.removeAt(upper.size - 1)
        return lower + upper
    }

    /** Four hull points enclosing the largest area (greedy refinement from the extremes). */
    private fun bestQuad(hull: List<FloatArray>): List<FloatArray> {
        val idx = intArrayOf(
            hull.indices.minBy { hull[it][0] + hull[it][1] },
            hull.indices.maxBy { hull[it][0] - hull[it][1] },
            hull.indices.maxBy { hull[it][0] + hull[it][1] },
            hull.indices.minBy { hull[it][0] - hull[it][1] },
        )
        repeat(3) {
            for (k in 0 until 4) {
                var bestI = idx[k]
                var bestA = -1f
                for (i in hull.indices) {
                    idx[k] = i
                    val a = polyArea(orderCorners(idx.map { hull[it] }))
                    if (a > bestA) { bestA = a; bestI = i }
                }
                idx[k] = bestI
            }
        }
        return idx.map { hull[it] }
    }

    private fun polyArea(q: List<FloatArray>): Float {
        var s = 0f
        for (i in q.indices) {
            val a = q[i]; val b = q[(i + 1) % q.size]
            s += a[0] * b[1] - b[0] * a[1]
        }
        return abs(s) / 2f
    }

    /** Clockwise from the top-left corner (screen coordinates). */
    private fun orderCorners(q: List<FloatArray>): List<FloatArray> {
        val cx = q.sumOf { it[0].toDouble() } / q.size
        val cy = q.sumOf { it[1].toDouble() } / q.size
        val sorted = q.sortedBy { atan2(it[1] - cy, it[0] - cx) } // clockwise on screen (y down)
        val start = sorted.indices.minBy { sorted[it][0] + sorted[it][1] }
        return List(4) { sorted[(start + it) % sorted.size] }
    }

    // ---- Warping

    /** Cuts the page out of the photo and makes it a flat rectangle. */
    fun warp(src: Bitmap, quad: Quad?, maxSide: Int = 2600): Bitmap {
        if (quad == null) return src
        val w = src.width.toFloat(); val h = src.height.toFloat()
        val p = FloatArray(8) { if (it % 2 == 0) quad.c[it] * w else quad.c[it] * h }
        fun d(a: Int, b: Int) = hypot(p[a * 2] - p[b * 2], p[a * 2 + 1] - p[b * 2 + 1])
        var ow = max(d(0, 1), d(3, 2))
        var oh = max(d(0, 3), d(1, 2))
        val s = min(1f, maxSide / max(ow, oh))
        ow = max(16f, ow * s); oh = max(16f, oh * s)
        val outW = ow.roundToInt(); val outH = oh.roundToInt()
        return if (quad.m == null) {
            val m = Matrix()
            m.setPolyToPoly(p, 0, floatArrayOf(0f, 0f, ow, 0f, ow, oh, 0f, oh), 0, 4)
            val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            Canvas(out).apply {
                drawColor(Color.WHITE)
                drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            }
            out
        } else coons(src, p, FloatArray(8) { if (it % 2 == 0) quad.m[it] * w else quad.m[it] * h }, outW, outH)
    }

    /** Curved-page flattening: each edge is a curve through its middle point (Coons patch). */
    private fun coons(src: Bitmap, c: FloatArray, mid: FloatArray, outW: Int, outH: Int): Bitmap {
        val sw = src.width; val sh = src.height
        val sp = IntArray(sw * sh).also { src.getPixels(it, 0, sw, 0, 0, sw, sh) }
        // Quadratic Bezier control point so that the curve passes through the middle point.
        fun ctrl(a: Int, b: Int, e: Int, k: Int) = 2f * mid[e * 2 + k] - (c[a * 2 + k] + c[b * 2 + k]) / 2f
        val top = floatArrayOf(ctrl(0, 1, 0, 0), ctrl(0, 1, 0, 1))
        val right = floatArrayOf(ctrl(1, 2, 1, 0), ctrl(1, 2, 1, 1))
        val bottom = floatArrayOf(ctrl(3, 2, 2, 0), ctrl(3, 2, 2, 1)) // from BL to BR
        val left = floatArrayOf(ctrl(0, 3, 3, 0), ctrl(0, 3, 3, 1))  // from TL to BL
        fun bez(a0: Float, cc: Float, b0: Float, t: Float) = (1 - t) * (1 - t) * a0 + 2 * t * (1 - t) * cc + t * t * b0
        val out = IntArray(outW * outH)
        for (j in 0 until outH) {
            val v = j / (outH - 1f).coerceAtLeast(1f)
            val lx = bez(c[0], left[0], c[6], v); val ly = bez(c[1], left[1], c[7], v)
            val rx = bez(c[2], right[0], c[4], v); val ry = bez(c[3], right[1], c[5], v)
            for (i in 0 until outW) {
                val u = i / (outW - 1f).coerceAtLeast(1f)
                val tx = bez(c[0], top[0], c[2], u); val ty = bez(c[1], top[1], c[3], u)
                val bx = bez(c[6], bottom[0], c[4], u); val by = bez(c[7], bottom[1], c[5], u)
                val bilX = (1 - u) * (1 - v) * c[0] + u * (1 - v) * c[2] + u * v * c[4] + (1 - u) * v * c[6]
                val bilY = (1 - u) * (1 - v) * c[1] + u * (1 - v) * c[3] + u * v * c[5] + (1 - u) * v * c[7]
                val x = (1 - v) * tx + v * bx + (1 - u) * lx + u * rx - bilX
                val y = (1 - v) * ty + v * by + (1 - u) * ly + u * ry - bilY
                out[j * outW + i] = sample(sp, sw, sh, x, y)
            }
        }
        return Bitmap.createBitmap(out, outW, outH, Bitmap.Config.ARGB_8888)
    }

    private fun sample(p: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        if (x < 0 || y < 0 || x > w - 1 || y > h - 1) return -1 // white
        val x0 = x.toInt(); val y0 = y.toInt()
        val x1 = min(x0 + 1, w - 1); val y1 = min(y0 + 1, h - 1)
        val fx = x - x0; val fy = y - y0
        var r = 0f; var g = 0f; var b = 0f
        fun add(c: Int, k: Float) { r += (c shr 16 and 0xFF) * k; g += (c shr 8 and 0xFF) * k; b += (c and 0xFF) * k }
        add(p[y0 * w + x0], (1 - fx) * (1 - fy)); add(p[y0 * w + x1], fx * (1 - fy))
        add(p[y1 * w + x0], (1 - fx) * fy); add(p[y1 * w + x1], fx * fy)
        return (0xFF shl 24) or (r.toInt().coerceIn(0, 255) shl 16) or (g.toInt().coerceIn(0, 255) shl 8) or b.toInt().coerceIn(0, 255)
    }
}
