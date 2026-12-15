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
import kotlin.math.sqrt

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

    /**
     * Detection on a grayscale frame (camera preview or a scaled-down photo). Coordinates normalized
     * to the frame.
     *
     * Several candidate outlines are found in different ways, then each is scored by how much of
     * its four sides runs along a real edge in the picture; the best one wins:
     *  - desk light removed: the desk's light is modelled from the frame's outer band and taken
     *    away, then the page is what stands out (a white receipt on a light grey table);
     *  - edges: the region the page's edges enclose;
     *  - brightness: the largest region lighter (or darker) than the Otsu threshold.
     */
    fun detectLuma(lumaIn: IntArray, w: Int, h: Int): Quad? {
        val luma = blur(lumaIn, w, h)
        val grad = gradient(luma, w, h)
        val edgeT = edgeThreshold(grad)
        // Along an outline, an edge counts when it clearly beats the photo's own grain. (A bar set
        // from the strongest edges would be text, which is far sharper than a page's border.)
        val supportT = max(6, (2.5f * percentile(grad, 0.5)).toInt())
        val candidates = ArrayList<Quad>()
        val desk = deskLight(luma, w, h)
        for (sign in intArrayOf(1, -1)) standsOutQuad(luma, desk, w, h, sign)?.let { candidates += it }
        enclosedRegionQuad(grad, w, h, edgeT)?.let { candidates += it }
        val t = otsu(luma)
        for (bright in booleanArrayOf(true, false)) largestRegionQuad(luma, w, h, t, bright)?.let { candidates += it }
        // Of the outlines that run along real edges, the biggest wins: a line across rows of text
        // also lies on edges, so a box inside the page can score as well as the page itself.
        var best: Quad? = null
        var bestScore = 0f
        for (q in candidates) {
            if (!plausible(q, w, h)) continue
            val support = edgeSupport(q, grad, w, h, supportT)
            if (support < MIN_SUPPORT) continue
            val p = List(4) { floatArrayOf(q.c[it * 2] * w, q.c[it * 2 + 1] * h) }
            val score = support * polyArea(p) / (w * h)
            if (score > bestScore) { bestScore = score; best = q }
        }
        return best
    }

    /** Share of the outline that must lie on a picture edge for a page to count as found. */
    private const val MIN_SUPPORT = 0.55f

    /** Sobel gradient strength. */
    private fun gradient(l: IntArray, w: Int, h: Int): IntArray {
        val g = IntArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val gx = (l[i - w + 1] + 2 * l[i + 1] + l[i + w + 1]) - (l[i - w - 1] + 2 * l[i - 1] + l[i + w - 1])
            val gy = (l[i + w - 1] + 2 * l[i + w] + l[i + w + 1]) - (l[i - w - 1] + 2 * l[i - w] + l[i - w + 1])
            g[i] = (abs(gx) + abs(gy)) / 4
        }
        return g
    }

    private fun percentile(a: IntArray, p: Double): Int {
        val hist = IntArray(1024)
        a.forEach { hist[it.coerceIn(0, 1023)]++ }
        var acc = 0; val want = a.size * p
        for (v in 0 until 1024) { acc += hist[v]; if (acc >= want) return v }
        return 1023
    }

    /**
     * The desk's light as a smooth surface (quadratic in x and y), fitted on the outer tenth of the
     * frame, where the desk shows. Three passes drop the worst-fitting fifth (page or shadow
     * reaching the border).
     */
    private fun deskLight(l: IntArray, w: Int, h: Int): FloatArray {
        val bx = max(2, w / 10); val by = max(2, h / 10)
        // Runs on every camera frame: primitive arrays and no allocation per pixel (low-end phones).
        var count = 0
        for (y in 0 until h) for (x in 0 until w) if (x < bx || x >= w - bx || y < by || y >= h - by) count++
        val xs = IntArray(count); val ys = IntArray(count)
        count = 0
        for (y in 0 until h) for (x in 0 until w) if (x < bx || x >= w - bx || y < by || y >= h - by) { xs[count] = x; ys[count] = y; count++ }
        val t = DoubleArray(6)
        fun terms(x: Int, y: Int) { val X = x.toDouble() / w; val Y = y.toDouble() / h; t[0] = 1.0; t[1] = X; t[2] = Y; t[3] = X * X; t[4] = X * Y; t[5] = Y * Y }
        fun fit(c: DoubleArray): Double { var acc = 0.0; for (k in 0 until 6) acc += t[k] * c[k]; return acc }
        var keep = BooleanArray(xs.size) { true }
        var c = DoubleArray(6)
        val res = DoubleArray(xs.size)
        val sorted = DoubleArray(xs.size)
        repeat(3) {
            val ata = Array(6) { DoubleArray(6) }; val atb = DoubleArray(6)
            for (i in xs.indices) if (keep[i]) {
                terms(xs[i], ys[i]); val v = l[ys[i] * w + xs[i]].toDouble()
                for (r in 0 until 6) { atb[r] += t[r] * v; for (k in 0 until 6) ata[r][k] += t[r] * t[k] }
            }
            c = solve(ata, atb) ?: return FloatArray(w * h) { l[it].toFloat() }
            for (i in xs.indices) { terms(xs[i], ys[i]); res[i] = abs(fit(c) - l[ys[i] * w + xs[i]]) }
            res.copyInto(sorted); sorted.sort()
            val cut = sorted[(res.size * 0.8).toInt().coerceAtMost(res.size - 1)]
            keep = BooleanArray(xs.size) { res[it] <= cut }
        }
        return FloatArray(w * h) { i -> terms(i % w, i / w); fit(c).toFloat() }
    }

    /** Gaussian elimination for the small least-squares system. */
    private fun solve(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
        val n = b.size
        val m = Array(n) { r -> DoubleArray(n + 1) { k -> if (k < n) a[r][k] else b[r] } }
        for (col in 0 until n) {
            val piv = (col until n).maxBy { abs(m[it][col]) }
            if (abs(m[piv][col]) < 1e-12) return null
            val tmp = m[col]; m[col] = m[piv]; m[piv] = tmp
            for (r in 0 until n) if (r != col) {
                val f = m[r][col] / m[col][col]
                for (k in col..n) m[r][k] -= f * m[col][k]
            }
        }
        return DoubleArray(n) { m[it][n] / m[it][it] }
    }

    /** The largest region lighter ([sign] 1) or darker (-1) than the desk around it. */
    private fun standsOutQuad(l: IntArray, desk: FloatArray, w: Int, h: Int, sign: Int): Quad? {
        val diff = FloatArray(w * h) { (l[it] - desk[it]) * sign }
        val typical = FloatArray(diff.size) { abs(diff[it]) }.also { it.sort() }[diff.size / 2]
        val t = max(8f, typical * 2.5f)
        val inside = BooleanArray(w * h) { diff[it] > t }
        return regionQuad(inside, w, h, minShare = 0.06f, maxShare = 0.97f, maxTouch = 3)
    }

    /** Edge strength that counts as an edge: the strongest 12 % of the picture, never below a floor. */
    private fun edgeThreshold(g: IntArray): Int {
        val hist = IntArray(1024)
        g.forEach { hist[it.coerceIn(0, 1023)]++ }
        var acc = 0; val want = g.size * 0.88
        for (v in 0 until 1024) { acc += hist[v]; if (acc >= want) return max(10, v) }
        return 10
    }

    /**
     * The largest area that edges close off from the picture border: flood the picture from its
     * border through non-edge pixels, and what stays dry is inside some outline.
     */
    private fun enclosedRegionQuad(grad: IntArray, w: Int, h: Int, t: Int): Quad? {
        val n = w * h
        // Edges, thickened by one pixel so small gaps in a page border do not let the flood in.
        val edge = BooleanArray(n)
        for (y in 0 until h) for (x in 0 until w) {
            if (grad[y * w + x] <= t) continue
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h) edge[yy * w + xx] = true
            }
        }
        val outside = BooleanArray(n)
        val stack = IntArray(n)
        var sp = 0
        fun seed(i: Int) { if (!edge[i] && !outside[i]) { outside[i] = true; stack[sp++] = i } }
        for (x in 0 until w) { seed(x); seed((h - 1) * w + x) }
        for (y in 0 until h) { seed(y * w); seed(y * w + w - 1) }
        while (sp > 0) {
            val i = stack[--sp]; val x = i % w; val y = i / w
            if (x > 0) seed(i - 1)
            if (x < w - 1) seed(i + 1)
            if (y > 0) seed(i - w)
            if (y < h - 1) seed(i + w)
        }
        // Everything not reached (inner areas and the edges around them) is the candidate page.
        val inside = BooleanArray(n) { !outside[it] }
        return regionQuad(inside, w, h, minShare = 0.12f, maxShare = 0.985f, maxTouch = 4)
    }

    /** Outline of the largest connected region of [inside], as four corners. */
    private fun regionQuad(inside: BooleanArray, w: Int, h: Int, minShare: Float, maxShare: Float, maxTouch: Int): Quad? {
        val n = w * h
        val label = IntArray(n)
        val stack = IntArray(n)
        var bestLabel = 0; var bestArea = 0; var cur = 0; var bestTouch = 0
        for (s in 0 until n) {
            if (!inside[s] || label[s] != 0) continue
            cur++
            var sp = 0; stack[sp++] = s; label[s] = cur
            var area = 0
            var touch = 0
            while (sp > 0) {
                val i = stack[--sp]; area++
                val x = i % w; val y = i / w
                if (x == 0) touch = touch or 1
                if (x == w - 1) touch = touch or 2
                if (y == 0) touch = touch or 4
                if (y == h - 1) touch = touch or 8
                if (x > 0 && inside[i - 1] && label[i - 1] == 0) { label[i - 1] = cur; stack[sp++] = i - 1 }
                if (x < w - 1 && inside[i + 1] && label[i + 1] == 0) { label[i + 1] = cur; stack[sp++] = i + 1 }
                if (y > 0 && inside[i - w] && label[i - w] == 0) { label[i - w] = cur; stack[sp++] = i - w }
                if (y < h - 1 && inside[i + w] && label[i + w] == 0) { label[i + w] = cur; stack[sp++] = i + w }
            }
            if (area > bestArea) { bestArea = area; bestLabel = cur; bestTouch = Integer.bitCount(touch) }
        }
        if (bestArea < n * minShare || bestArea > n * maxShare || bestTouch > maxTouch) return null
        return hullQuad(label, bestLabel, w, h)
    }

    /** A believable page: convex, big enough, no corner squeezed flat. */
    private fun plausible(q: Quad, w: Int, h: Int): Boolean {
        val p = List(4) { floatArrayOf(q.c[it * 2] * w, q.c[it * 2 + 1] * h) }
        if (polyArea(p) < w * h * 0.06f) return false
        var sign = 0
        for (i in 0 until 4) {
            val a = p[i]; val b = p[(i + 1) % 4]; val c = p[(i + 2) % 4]
            val cross = (b[0] - a[0]) * (c[1] - b[1]) - (b[1] - a[1]) * (c[0] - b[0])
            val s = if (cross > 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
            // Angle at b between ba and bc: between 35 and 145 degrees.
            val ux = a[0] - b[0]; val uy = a[1] - b[1]; val vx = c[0] - b[0]; val vy = c[1] - b[1]
            val cos = (ux * vx + uy * vy) / (hypot(ux, uy) * hypot(vx, vy) + 1e-6f)
            if (abs(cos) > 0.82f) return false
        }
        return true
    }

    /**
     * Share of points along the outline that sit on an edge (within 2 px). A side lying on the
     * picture border counts half: a page can run off the frame, but so can a shadow, so at least
     * two sides must be real edges, and none of those may be mostly missing.
     */
    private fun edgeSupport(q: Quad, grad: IntArray, w: Int, h: Int, t: Int): Float {
        var hit = 0f; var total = 0
        var weakest = 1f; var real = 0
        val steps = 40
        for (side in 0 until 4) {
            val ax = q.c[side * 2] * (w - 1); val ay = q.c[side * 2 + 1] * (h - 1)
            val bx = q.c[(side + 1) % 4 * 2] * (w - 1); val by = q.c[(side + 1) % 4 * 2 + 1] * (h - 1)
            val onBorder = (ax < 2 && bx < 2) || (ax > w - 3 && bx > w - 3) || (ay < 2 && by < 2) || (ay > h - 3 && by > h - 3)
            total += steps - 1
            if (onBorder) { hit += 0.5f * (steps - 1); continue }
            real++
            var sideHit = 0
            for (k in 1 until steps) {
                val x = (ax + (bx - ax) * k / steps).roundToInt(); val y = (ay + (by - ay) * k / steps).roundToInt()
                var ok = false
                loop@ for (dy in -2..2) for (dx in -2..2) {
                    val xx = x + dx; val yy = y + dy
                    if (xx in 0 until w && yy in 0 until h && grad[yy * w + xx] >= t) { ok = true; break@loop }
                }
                if (ok) sideHit++
            }
            hit += sideHit
            weakest = min(weakest, sideHit / (steps - 1f))
        }
        return if (real < 2 || weakest < 0.3f) 0f else hit / total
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

        return hullQuad(label, bestLabel, w, h)
    }

    /** Four corners around the region labelled [which], normalized to the frame. */
    private fun hullQuad(label: IntArray, which: Int, w: Int, h: Int): Quad? {
        val n = w * h
        val bestLabel = which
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
        if (area < n * 0.06f) return null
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
    fun warp(src: Bitmap, quad: Quad?, maxSide: Int = ImageProcessor.fullSide): Bitmap {
        if (quad == null) return src
        val w = src.width.toFloat(); val h = src.height.toFloat()
        val p = FloatArray(8) { if (it % 2 == 0) quad.c[it] * w else quad.c[it] * h }
        fun d(a: Int, b: Int) = hypot(p[a * 2] - p[b * 2], p[a * 2 + 1] - p[b * 2 + 1])
        // The long side stays as long as the page's longest edge in the photo; the other side
        // follows the page's true proportions (PageShape), not the sides' lengths in the photo.
        val long = max(max(d(0, 1), d(3, 2)), max(d(0, 3), d(1, 2)))
        val ratio = PageShape.snap(PageShape.aspect(p, w, h))
        var ow = if (ratio >= 1f) long else long * ratio
        var oh = if (ratio >= 1f) long / ratio else long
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

/**
 * The real shape of a page seen at an angle, from its four corners in the photo.
 *
 * Standard whiteboard rectification (Zhang and He, "Whiteboard scanning and image enhancement",
 * 2007): the corners of a rectangle fix the camera's focal length (from the two vanishing points)
 * and then the rectangle's width-to-height ratio. The image centre is taken as the optical
 * centre. When the outline is nearly a parallelogram (a vanishing point far away) the focal length
 * cannot be measured, and a typical phone camera's is used instead.
 */
object PageShape {
    /** Typical phone main camera: focal length as a share of the photo's long side (about 26 mm equivalent). */
    const val DEFAULT_FOCAL = 0.8

    /** Below this perspective strength on either axis, the focal length is not measured from the corners. */
    private const val MIN_PERSPECTIVE = 0.1

    /** Known paper shapes (long side over short side): A4 and other ISO A sizes, US Letter, ID-1 card. */
    val KNOWN = floatArrayOf(1.4142f, 1.2941f, 1.5858f)

    /** Within this share of a known shape, the page takes that shape exactly. */
    const val SNAP = 0.03f

    /**
     * Width over height of the real page. [c] holds the corners TL, TR, BR, BL as x,y pixel pairs
     * on a [imgW] x [imgH] photo. [focalPx]: the camera's focal length in pixels of this photo when
     * known (from the camera's lens data); 0 = unknown, then it is measured from the corners or
     * the typical one is used.
     */
    fun aspect(c: FloatArray, imgW: Float, imgH: Float, focalPx: Float = 0f): Float {
        val naive = naive(c)
        val l = max(imgW, imgH).toDouble()
        // Corners as homogeneous points, centred on the image and scaled by its long side.
        fun pt(i: Int) = doubleArrayOf((c[i * 2] - imgW / 2.0) / l, (c[i * 2 + 1] - imgH / 2.0) / l, 1.0)
        val m1 = pt(0); val m2 = pt(1); val m4 = pt(2); val m3 = pt(3) // TL, TR, BR, BL (paper's naming)
        val d2 = dot(cross(m2, m4), m3); val d3 = dot(cross(m3, m4), m2)
        if (abs(d2) < 1e-12 || abs(d3) < 1e-12) return naive
        val k2 = dot(cross(m1, m4), m3) / d2
        val k3 = dot(cross(m1, m4), m2) / d3
        val n2 = DoubleArray(3) { k2 * m2[it] - m1[it] } // along the top edge
        val n3 = DoubleArray(3) { k3 * m3[it] - m1[it] } // along the left edge
        val len2 = hypot(n2[0], n2[1]); val len3 = hypot(n3[0], n3[1])
        if (len2 < 1e-12 || len3 < 1e-12 || !k2.isFinite() || !k3.isFinite()) return naive
        var f2 = DEFAULT_FOCAL * DEFAULT_FOCAL
        if (focalPx > 0f && focalPx.isFinite()) f2 = (focalPx / l) * (focalPx / l)
        else if (min(abs(n2[2]) / len2, abs(n3[2]) / len3) > MIN_PERSPECTIVE) {
            val est = -(n2[0] * n3[0] + n2[1] * n3[1]) / (n2[2] * n3[2])
            // A believable lens only (very wide to long zoom); otherwise keep the typical one.
            if (est.isFinite() && est > 0.4 * 0.4 && est < 3.0 * 3.0) f2 = est
        }
        val r = sqrt((n2[0] * n2[0] + n2[1] * n2[1] + f2 * n2[2] * n2[2]) / (n3[0] * n3[0] + n3[1] * n3[1] + f2 * n3[2] * n3[2]))
        if (!r.isFinite() || r <= 0.0) return naive
        // Corners that make no sense as a rectangle: trust the side lengths instead.
        if (r > naive * 2.0 || r < naive / 2.0) return naive
        return r.toFloat()
    }

    /** Width over height from the sides' lengths in the photo (what the page looks like, not what it is). */
    fun naive(c: FloatArray): Float {
        fun d(a: Int, b: Int) = hypot(c[a * 2] - c[b * 2], c[a * 2 + 1] - c[b * 2 + 1])
        val w = (d(0, 1) + d(3, 2)) / 2f; val h = (d(0, 3) + d(1, 2)) / 2f
        return if (w > 0f && h > 0f) w / h else 1f
    }

    /** The nearest known paper shape (either way up) when [ratio] is within [SNAP] of it. */
    fun snap(ratio: Float): Float {
        if (ratio <= 0f || !ratio.isFinite()) return 1f
        val tall = ratio < 1f
        val r = if (tall) 1f / ratio else ratio
        var best = r; var bestErr = SNAP
        for (k in KNOWN) {
            val err = abs(r / k - 1f)
            if (err <= bestErr) { bestErr = err; best = k }
        }
        return if (tall) 1f / best else best
    }

    private fun cross(a: DoubleArray, b: DoubleArray) =
        doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

    private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
}
