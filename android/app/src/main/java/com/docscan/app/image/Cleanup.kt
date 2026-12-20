package com.docscan.app.image

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Page clean-up after the page is cut out of the photo (docs/capture-quality-plan.md, steps 15 to 19):
 * desk strips along the borders, fingers holding the page, screen patterns (moiré), sharpening,
 * and the text-or-picture test that picks the page's look.
 *
 * Only standard methods: colour thresholds, connected regions, the 2-D Fourier spectrum, box filters
 * and the unsharp mask. The analysis runs on a small copy (about 512 px); painting runs at full size.
 */
object Cleanup {
    /** Which fixes may run on a page. Stored per page as text (PageEntity.cleanup). */
    data class Options(val fingers: Boolean = true, val edges: Boolean = true, val moire: Boolean = true) {
        val any: Boolean get() = fingers || edges || moire

        fun encode(): String = listOfNotNull(
            "fingers".takeIf { fingers }, "edges".takeIf { edges }, "moire".takeIf { moire },
        ).joinToString(",").ifEmpty { "none" }

        companion object {
            val ALL = Options(true, true, true)
            val NONE = Options(false, false, false)

            /** Null when nothing was stored for the page. */
            fun decode(s: String?): Options? {
                if (s == null) return null
                val parts = s.split(',').map { it.trim() }.toSet()
                return Options("fingers" in parts, "edges" in parts, "moire" in parts)
            }
        }
    }

    /** What the checks found on a page (for the review chips and the clean-up sheet). */
    data class Report(val fingers: Boolean = false, val edges: Boolean = false, val moire: Boolean = false) {
        val any: Boolean get() = fingers || edges || moire
    }

    data class Result(val bitmap: Bitmap, val report: Report)

    /** [clean] keeps its small copy while the page is unchanged. Off only in the test that compares both ways. */
    @Volatile internal var reuseSmall = true

    /** Pixels of a picture, packed ARGB. */
    private class Px(val w: Int, val h: Int, val p: IntArray) {
        fun toBitmap(): Bitmap = Bitmap.createBitmap(p, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun pixels(bmp: Bitmap): Px {
        val w = bmp.width; val h = bmp.height
        return Px(w, h, IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) })
    }

    /** Area-averaged copy with its longest side at most [maxSide]. */
    private fun small(src: Px, maxSide: Int = 512): Px {
        val longest = max(src.w, src.h)
        if (longest <= maxSide) return src
        val sw = max(1, src.w * maxSide / longest)
        val sh = max(1, src.h * maxSide / longest)
        val out = IntArray(sw * sh)
        // Each band of rows writes only its own rows: the same copy as one pass, on all cores.
        Bands.rows(sh) { band -> for (y in band) {
            val y0 = y * src.h / sh; val y1 = max(y0 + 1, (y + 1) * src.h / sh)
            for (x in 0 until sw) {
                val x0 = x * src.w / sw; val x1 = max(x0 + 1, (x + 1) * src.w / sw)
                var r = 0; var g = 0; var b = 0; var n = 0
                for (yy in y0 until y1) {
                    val row = yy * src.w
                    for (xx in x0 until x1) {
                        val c = src.p[row + xx]
                        r += c shr 16 and 0xFF; g += c shr 8 and 0xFF; b += c and 0xFF; n++
                    }
                }
                out[y * sw + x] = rgb(r / n, g / n, b / n)
            }
        } }
        return Px(sw, sh, out)
    }

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    private fun luma(c: Int) = (299 * (c shr 16 and 0xFF) + 587 * (c shr 8 and 0xFF) + 114 * (c and 0xFF)) / 1000
    private fun chroma(c: Int): Int {
        val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
        return max(r, max(g, b)) - min(r, min(g, b))
    }

    // ---- Paper colour

    /** The paper's colour: the average of the brighter pixels in the middle 80 % of the page. */
    fun paperColor(bmp: Bitmap): Int = paperOf(small(pixels(bmp)))

    private fun paperOf(s: Px): Int {
        val x0 = s.w / 10; val x1 = max(x0 + 1, s.w - s.w / 10)
        val y0 = s.h / 10; val y1 = max(y0 + 1, s.h - s.h / 10)
        val hist = IntArray(256)
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) { hist[luma(s.p[y * s.w + x])]++; n++ }
        // Between the 55th and the 98th percentile of brightness: paper, not ink and not glare.
        val lo = percentile(hist, n, 0.55); val hi = percentile(hist, n, 0.98)
        var r = 0L; var g = 0L; var b = 0L; var k = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val c = s.p[y * s.w + x]
            val l = luma(c)
            if (l in lo..hi) { r += c shr 16 and 0xFF; g += c shr 8 and 0xFF; b += c and 0xFF; k++ }
        }
        if (k == 0) return rgb(255, 255, 255)
        return rgb((r / k).toInt(), (g / k).toInt(), (b / k).toInt())
    }

    private fun percentile(hist: IntArray, n: Int, q: Double): Int {
        val target = (n * q).toLong()
        var acc = 0L
        for (v in 0..255) { acc += hist[v]; if (acc > target) return v }
        return 255
    }

    /** Clearly not paper: some channel differs from the paper by more than 50 levels. */
    private fun differs(c: Int, paper: Int): Boolean =
        abs((c shr 16 and 0xFF) - (paper shr 16 and 0xFF)) > EDGE_DIFF ||
            abs((c shr 8 and 0xFF) - (paper shr 8 and 0xFF)) > EDGE_DIFF ||
            abs((c and 0xFF) - (paper and 0xFF)) > EDGE_DIFF

    private const val EDGE_DIFF = 50
    /** A desk strip is at most this share of the page deep. */
    private const val EDGE_MAX_DEPTH = 0.12
    /** ... and covers at least this share of its side. */
    private const val EDGE_MIN_COVER = 0.5

    // ---- Step 19: desk strips and objects along the borders

    /**
     * Strips of desk (or objects) left along the page borders after cropping: runs of non-paper
     * colour starting at an edge, present along most of that edge and at most 12 % deep.
     * They are painted with the paper colour. Text near an edge has paper between it and the edge,
     * so its runs are empty and it is left alone.
     */
    fun cleanEdges(bmp: Bitmap): Bitmap = edgesOn(pixels(bmp), null)?.toBitmap() ?: bmp

    /** Per side, the strip depth of each line of the small copy (0 = clean), or null when the side is clean. */
    private fun edgeDepths(s: Px, paper: Int): Array<IntArray?> = Array(4) { edgeDepth(s, paper, it) }

    /** Side 0 left, 1 right, 2 top, 3 bottom. */
    private fun edgeDepth(s: Px, paper: Int, side: Int): IntArray? {
        val lines = if (side < 2) s.h else s.w
        val across = if (side < 2) s.w else s.h
        val maxDepth = max(1, (across * EDGE_MAX_DEPTH).toInt())
        val depth = IntArray(lines)
        for (i in 0 until lines) {
            var d = 0
            while (d <= maxDepth) {
                val (x, y) = when (side) {
                    0 -> d to i
                    1 -> s.w - 1 - d to i
                    2 -> i to d
                    else -> i to s.h - 1 - d
                }
                if (!differs(s.p[y * s.w + x], paper)) break
                d++
            }
            depth[i] = if (d > maxDepth) 0 else d    // deeper than a strip: part of the page (a picture), keep
        }
        // Close one- or two-line gaps inside a strip.
        val closed = depth.copyOf()
        for (i in 0 until lines) if (depth[i] == 0) {
            var a = 0; var b = 0
            for (k in 1..2) { if (i - k >= 0 && depth[i - k] > 0) a = max(a, depth[i - k]); if (i + k < lines && depth[i + k] > 0) b = max(b, depth[i + k]) }
            if (a > 0 && b > 0) closed[i] = min(a, b)
        }
        val covered = closed.count { it > 0 }
        if (covered < lines * EDGE_MIN_COVER) return null
        // A glyph touching the strip must not make it deeper: cap at the strip's typical depth.
        val sorted = closed.filter { it > 0 }.sorted()
        val cap = ceil(sorted[sorted.size / 2] * 1.3).toInt() + 1
        return IntArray(lines) { if (closed[it] > 0) min(closed[it], cap) + 1 else 0 }   // +1: the blended boundary pixel
    }

    /** [smallIn]: the small copy of [full] as it is now, when the caller has it already. */
    private fun edgesOn(full: Px, paperIn: Int?, smallIn: Px? = null): Px? {
        val s = smallIn ?: small(full)
        val paper = paperIn ?: paperOf(s)
        val depths = edgeDepths(s, paper)
        if (depths.all { it == null }) return null
        // Painted in place: every caller hands over its own fresh pixel array (48 MB heaps have no room for a copy).
        val out = full.p
        val w = full.w; val h = full.h
        val kx = w.toDouble() / s.w; val ky = h.toDouble() / s.h
        depths[0]?.let { d -> for (y in 0 until h) { val n = ceil(d[min(s.h - 1, (y / ky).toInt())] * kx).toInt().coerceAtMost(w); for (x in 0 until n) out[y * w + x] = paper } }
        depths[1]?.let { d -> for (y in 0 until h) { val n = ceil(d[min(s.h - 1, (y / ky).toInt())] * kx).toInt().coerceAtMost(w); for (x in w - n until w) out[y * w + x] = paper } }
        depths[2]?.let { d -> for (x in 0 until w) { val n = ceil(d[min(s.w - 1, (x / kx).toInt())] * ky).toInt().coerceAtMost(h); for (y in 0 until n) out[y * w + x] = paper } }
        depths[3]?.let { d -> for (x in 0 until w) { val n = ceil(d[min(s.w - 1, (x / kx).toInt())] * ky).toInt().coerceAtMost(h); for (y in h - n until h) out[y * w + x] = paper } }
        return Px(w, h, out)
    }

    // ---- Step 19: loose specks near the border

    /** The border band where specks are looked for: this share of the page on each side. */
    private const val SPECK_BAND = 0.05
    /** Most specks found on one page; more than this is a pattern or texture, left alone. */
    private const val MAX_SPECKS = 64

    /**
     * Loose specks near the border (dust, punch-hole crumbs, staple marks): small connected
     * non-paper blobs lying wholly in the outer 5 % of the page, with no other ink within about
     * 3 % of the page (so dots, page numbers and margin notes next to text stay). Found on the
     * small copy; returns their boxes (x0, y0, x1, y1 on the small copy, inclusive) and the local
     * paper colour around each, or null when there are none.
     */
    private class Specks(val boxes: IntArray, val colours: IntArray, val count: Int)

    private fun findSpecks(s: Px, paper: Int): Specks? {
        val w = s.w; val h = s.h
        if (w < 32 || h < 32) return null
        val n = w * h
        val longest = max(w, h)
        val bandX = max(2, (w * SPECK_BAND).toInt()); val bandY = max(2, (h * SPECK_BAND).toInt())
        val maxSide = max(3, longest / 128)          // about 0.8 % of the page
        val maxArea = maxSide * maxSide
        val reach = max(4, longest / 32)              // no other ink this close (about 3 % of the page)
        fun inBand(x: Int, y: Int) = x < bandX || x >= w - bandX || y < bandY || y >= h - bandY
        val label = IntArray(n)
        val stack = IntArray(n)
        val boxes = IntArray(MAX_SPECKS * 4)
        val colours = IntArray(MAX_SPECKS)
        var count = 0
        var id = 0
        for (start in 0 until n) {
            val sx = start % w; val sy = start / w
            if (label[start] != 0 || !inBand(sx, sy) || !differs(s.p[start], paper)) continue
            id++
            // Flood one blob (8-connected), keeping only its box and size.
            var top = 0; var area = 0; var whollyInBand = true
            var x0 = sx; var x1 = sx; var y0 = sy; var y1 = sy
            stack[top++] = start; label[start] = id
            while (top > 0) {
                val i = stack[--top]
                val x = i % w; val y = i / w
                area++
                if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
                if (!inBand(x, y)) whollyInBand = false
                for (dy in -1..1) {
                    val yy = y + dy
                    if (yy < 0 || yy >= h) continue
                    for (dx in -1..1) {
                        val xx = x + dx
                        if (xx < 0 || xx >= w) continue
                        val j = yy * w + xx
                        if (label[j] == 0 && differs(s.p[j], paper)) { label[j] = id; stack[top++] = j }
                    }
                }
            }
            if (!whollyInBand || area > maxArea || x1 - x0 >= maxSide || y1 - y0 >= maxSide) continue
            // Near other ink (a line of text, a page number, a picture): keep it.
            var alone = true
            var r = 0L; var g = 0L; var b = 0L; var k = 0
            val ax0 = max(0, x0 - reach); val ax1 = min(w - 1, x1 + reach)
            val ay0 = max(0, y0 - reach); val ay1 = min(h - 1, y1 + reach)
            search@ for (yy in ay0..ay1) {
                val row = yy * w
                for (xx in ax0..ax1) {
                    val c = s.p[row + xx]
                    if (differs(c, paper)) {
                        if (label[row + xx] != id) { alone = false; break@search }
                    } else if (xx >= x0 - 3 && xx <= x1 + 3 && yy >= y0 - 3 && yy <= y1 + 3) {
                        r += c shr 16 and 0xFF; g += c shr 8 and 0xFF; b += c and 0xFF; k++
                    }
                }
            }
            if (!alone) continue
            if (count == MAX_SPECKS) return null
            boxes[count * 4] = x0; boxes[count * 4 + 1] = y0; boxes[count * 4 + 2] = x1; boxes[count * 4 + 3] = y1
            colours[count] = if (k > 0) rgb((r / k).toInt(), (g / k).toInt(), (b / k).toInt()) else paper
            count++
        }
        return if (count == 0) null else Specks(boxes, colours, count)
    }

    /** Paints the loose specks near the border with the paper around them, in place. True when any were found. */
    private fun specksOn(full: Px, paper: Int, smallIn: Px? = null): Boolean {
        val s = smallIn ?: small(full)
        val specks = findSpecks(s, paper) ?: return false
        val kx = full.w.toDouble() / s.w; val ky = full.h.toDouble() / s.h
        for (i in 0 until specks.count) {
            // The box on the small copy, one small pixel wider each way, on the full page.
            val fx0 = ((specks.boxes[i * 4] - 1) * kx).toInt().coerceIn(0, full.w)
            val fy0 = ((specks.boxes[i * 4 + 1] - 1) * ky).toInt().coerceIn(0, full.h)
            val fx1 = ceil((specks.boxes[i * 4 + 2] + 2) * kx).toInt().coerceIn(0, full.w)
            val fy1 = ceil((specks.boxes[i * 4 + 3] + 2) * ky).toInt().coerceIn(0, full.h)
            val c = specks.colours[i]
            for (y in fy0 until fy1) { val row = y * full.w; for (x in fx0 until fx1) full.p[row + x] = c }
        }
        return true
    }

    /** Loose specks near the border painted with the paper around them (part of the "edges" fix). */
    fun removeSpecks(bmp: Bitmap): Bitmap {
        val px = pixels(bmp)
        return if (specksOn(px, paperOf(small(px)))) px.toBitmap() else bmp
    }

    // ---- Step 17: fingers

    /** Skin colour in YCrCb (the widely used Chai and Ngan ranges, with a minimum brightness). */
    private fun isSkin(c: Int): Boolean {
        val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
        val y = 0.299 * r + 0.587 * g + 0.114 * b
        val cr = 128 + 0.5 * r - 0.4187 * g - 0.0813 * b
        val cb = 128 - 0.1687 * r - 0.3313 * g + 0.5 * b
        return y > 50 && cr in 133.0..173.0 && cb in 77.0..127.0
    }

    /** Fingers: skin-coloured regions touching the left, right or bottom edge, 0.1 % to 6 % of the page. */
    private const val FINGER_MIN = 0.001
    private const val FINGER_MAX = 0.06

    /**
     * Fingers holding the page: skin-coloured regions touching the left, right or bottom edge,
     * finger-sized, filled with the paper colour. Skipped when the paper itself is skin-coloured.
     */
    fun removeFingers(bmp: Bitmap): Bitmap = fingersOn(pixels(bmp), null)?.toBitmap() ?: bmp

    /** Mask (on the small copy) of the finger regions, or null when there are none. */
    private fun fingerMask(s: Px, paper: Int): BooleanArray? {
        if (isSkin(paper)) return null
        val n = s.w * s.h
        val skin = BooleanArray(n) { isSkin(s.p[it]) }
        val seen = BooleanArray(n)
        val mask = BooleanArray(n)
        val stack = IntArray(n)
        val members = IntArray(n) // one region's pixels (reused: no boxing per pixel)
        var found = false
        for (start in 0 until n) {
            if (!skin[start] || seen[start]) continue
            // Flood one region (4-connected).
            var top = 0; var count = 0
            stack[top++] = start; seen[start] = true
            var touches = false
            while (top > 0) {
                val i = stack[--top]
                members[count++] = i
                val x = i % s.w; val y = i / s.w
                if (x == 0 || x == s.w - 1 || y == s.h - 1) touches = true
                if (x > 0 && skin[i - 1] && !seen[i - 1]) { seen[i - 1] = true; stack[top++] = i - 1 }
                if (x < s.w - 1 && skin[i + 1] && !seen[i + 1]) { seen[i + 1] = true; stack[top++] = i + 1 }
                if (y > 0 && skin[i - s.w] && !seen[i - s.w]) { seen[i - s.w] = true; stack[top++] = i - s.w }
                if (y < s.h - 1 && skin[i + s.w] && !seen[i + s.w]) { seen[i + s.w] = true; stack[top++] = i + s.w }
            }
            if (touches && count >= n * FINGER_MIN && count <= n * FINGER_MAX) {
                for (k in 0 until count) mask[members[k]] = true
                found = true
            }
        }
        if (!found) return null
        // Grow by two pixels to take the finger's soft outline and shadow too.
        val grown = BooleanArray(n)
        for (y in 0 until s.h) for (x in 0 until s.w) if (mask[y * s.w + x]) {
            for (yy in max(0, y - 2)..min(s.h - 1, y + 2)) for (xx in max(0, x - 2)..min(s.w - 1, x + 2)) grown[yy * s.w + xx] = true
        }
        return grown
    }

    private fun fingersOn(full: Px, paperIn: Int?, smallIn: Px? = null): Px? {
        val s = smallIn ?: small(full)
        val paper = paperIn ?: paperOf(s)
        val mask = fingerMask(s, paper) ?: return null
        val out = full.p // in place, as in edgesOn
        for (y in 0 until full.h) {
            val sy = min(s.h - 1, y * s.h / full.h)
            for (x in 0 until full.w) {
                val sx = min(s.w - 1, x * s.w / full.w)
                if (mask[sy * s.w + sx]) out[y * full.w + x] = paper
            }
        }
        return Px(full.w, full.h, out)
    }

    // ---- Step 18: screen patterns (moiré)

    /** A periodic pattern: frequency in cycles per pixel along x and y. */
    private data class Peak(val fx: Double, val fy: Double)

    /** Peak power over its neighbourhood: clean text pages stay near 20, screen patterns go past 1000. */
    private const val MOIRE_RATIO = 200.0
    /** ... and the peak holds a real share of the page's detail. */
    private const val MOIRE_SHARE = 0.004

    /**
     * A screen pattern: a strong, sharp peak in the 2-D spectrum of 256-pixel tiles of the page,
     * away from the axes (where text line and letter spacing sit) and from the low frequencies.
     */
    private fun findPeak(full: Px): Peak? {
        var n = 1
        while (n * 2 <= min(256, min(full.w, full.h))) n *= 2
        if (n < 64) return null
        val power = DoubleArray(n * n)
        val hann = DoubleArray(n) { 0.5 - 0.5 * cos(2 * Math.PI * it / (n - 1)) }
        val centres = listOf(0.5 to 0.5, 0.25 to 0.25, 0.75 to 0.25, 0.25 to 0.75, 0.75 to 0.75)
        // The five tiles are transformed side by side, each in its own arrays (about 1 MB a tile), then
        // added up in the same order as one after the other: the same sums to the last bit.
        val tiles = arrayOfNulls<DoubleArray>(centres.size)
        Bands.each(centres.size) { k ->
            val (cxF, cyF) = centres[k]
            val re = DoubleArray(n * n); val im = DoubleArray(n * n)
            val x0 = ((full.w * cxF).toInt() - n / 2).coerceIn(0, full.w - n)
            val y0 = ((full.h * cyF).toInt() - n / 2).coerceIn(0, full.h - n)
            var mean = 0.0
            for (y in 0 until n) for (x in 0 until n) { val v = luma(full.p[(y0 + y) * full.w + x0 + x]).toDouble(); re[y * n + x] = v; mean += v }
            mean /= n * n
            for (y in 0 until n) for (x in 0 until n) { re[y * n + x] = (re[y * n + x] - mean) * hann[x] * hann[y]; im[y * n + x] = 0.0 }
            fft2(re, im, n)
            for (i in re.indices) re[i] = re[i] * re[i] + im[i] * im[i]
            tiles[k] = re
        }
        for (tile in tiles) { val t = tile!!; for (i in power.indices) power[i] += t[i] }
        fun k(i: Int) = if (i <= n / 2) i else i - n
        var best = -1; var bestP = 0.0; var total = 0.0
        val minR = n / 32.0
        for (y in 0 until n) for (x in 0 until n) {
            val kx = k(x); val ky = k(y)
            if (abs(kx) <= 3 || abs(ky) <= 3 || sqrt((kx * kx + ky * ky).toDouble()) < minR) continue
            val pw = power[y * n + x]
            total += pw
            if (pw > bestP) { bestP = pw; best = y * n + x }
        }
        if (best < 0 || total <= 0.0) return null
        val bx = best % n; val by = best / n
        var peak = 0.0; var ring = 0.0; var ringN = 0
        for (dy in -6..6) for (dx in -6..6) {
            val v = power[((by + dy + n) % n) * n + (bx + dx + n) % n]
            val d = max(abs(dx), abs(dy))
            if (d <= 1) peak += v else if (d >= 3) { ring += v; ringN++ }
        }
        val ratio = peak / max(1e-9, ring / ringN)
        val share = peak / total
        if (ratio < MOIRE_RATIO || share < MOIRE_SHARE) return null
        return Peak(k(bx).toDouble() / n, k(by).toDouble() / n)
    }

    /** In-place 2-D FFT of an n x n complex array (n a power of two). */
    private fun fft2(re: DoubleArray, im: DoubleArray, n: Int) {
        val r = DoubleArray(n); val i = DoubleArray(n)
        for (y in 0 until n) {
            for (x in 0 until n) { r[x] = re[y * n + x]; i[x] = im[y * n + x] }
            fft(r, i)
            for (x in 0 until n) { re[y * n + x] = r[x]; im[y * n + x] = i[x] }
        }
        for (x in 0 until n) {
            for (y in 0 until n) { r[y] = re[y * n + x]; i[y] = im[y * n + x] }
            fft(r, i)
            for (y in 0 until n) { re[y * n + x] = r[y]; im[y * n + x] = i[y] }
        }
    }

    /** Iterative radix-2 Cooley-Tukey FFT. */
    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * Math.PI / len
            val wr = cos(ang); val wi = sin(ang)
            var s = 0
            while (s < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = s + k; val b = a + len / 2
                    val tr = re[b] * cr - im[b] * ci
                    val ti = re[b] * ci + im[b] * cr
                    re[b] = re[a] - tr; im[b] = im[a] - ti
                    re[a] += tr; im[a] += ti
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr; cr = ncr
                }
                s += len
            }
            len = len shl 1
        }
    }

    /** The screen pattern's frequency (cycles per pixel along x and y), or null when there is none. */
    internal fun peakFrequency(bmp: Bitmap): Pair<Double, Double>? = findPeak(pixels(bmp))?.let { it.fx to it.fy }

    /**
     * Screen patterns: when a strong periodic peak is found, a box filter exactly one period long,
     * along the axis where the period is shortest, cancels it (and its harmonics); then a mild
     * unsharp mask brings the text back. Returns the input unchanged when nothing is found.
     */
    fun removeMoire(bmp: Bitmap): Bitmap = moireOn(pixels(bmp))?.toBitmap() ?: bmp

    private fun moireOn(full: Px): Px? {
        var cur = full
        var changed = false
        repeat(2) {       // a screen grid can leave a second pattern
            val peak = findPeak(cur) ?: return@repeat
            val horizontal = abs(peak.fx) >= abs(peak.fy)
            val period = 1.0 / (if (horizontal) abs(peak.fx) else abs(peak.fy))
            cur = Px(cur.w, cur.h, boxAlong(cur, period, horizontal))
            changed = true
        }
        if (!changed) return null
        return Px(cur.w, cur.h, unsharp(cur, 0.6f))
    }

    /** Box filter of (fractional) length [len] along one axis: its response is zero at 1 / len cycles per pixel. */
    private fun boxAlong(src: Px, len: Double, horizontal: Boolean): IntArray {
        val radius = ceil(len / 2).toInt() + 1
        val weights = DoubleArray(radius * 2 + 1) { (len / 2 - abs(it - radius) + 0.5).coerceIn(0.0, 1.0) }
        val sum = weights.sum()
        for (i in weights.indices) weights[i] /= sum
        val w = src.w; val h = src.h
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var r = 0.0; var g = 0.0; var b = 0.0
            for (t in weights.indices) {
                val off = t - radius
                val c = if (horizontal) src.p[y * w + (x + off).coerceIn(0, w - 1)] else src.p[(y + off).coerceIn(0, h - 1) * w + x]
                val wt = weights[t]
                r += (c shr 16 and 0xFF) * wt; g += (c shr 8 and 0xFF) * wt; b += (c and 0xFF) * wt
            }
            out[y * w + x] = rgb(r.roundToInt(), g.roundToInt(), b.roundToInt())
        }
        return out
    }

    // ---- Step 16: sharpening

    /** Unsharp mask: each pixel plus [amount] times its difference from a small blur (radius about 1 px). */
    fun sharpen(bmp: Bitmap, amount: Float): Bitmap {
        if (amount <= 0f) return bmp
        val px = pixels(bmp)
        return Px(px.w, px.h, unsharp(px, amount)).toBitmap()
    }

    /**
     * Unsharp mask against a [1 2 3 2 1]/9 blur in both directions (the same as two 3 x 3 box passes),
     * edges clamped. Works through the page with five blurred rows at a time and writes back into
     * [src]'s own array (each row is blurred before it is overwritten), so a full page needs no
     * extra pixel array: small phones have a 48 MB heap. Callers hand over a fresh array.
     *
     * The bands of rows run side by side ([Bands]). A band's blur reaches two rows into its
     * neighbours, so those rows are blurred first, before any band overwrites them.
     */
    private fun unsharp(src: Px, amount: Float): IntArray {
        val w = src.w; val h = src.h; val p = src.p
        val bands = Bands.split(h)
        val outside = bands.map { band ->
            listOf(band.first - 2, band.first - 1, band.last + 1, band.last + 2)
                .filter { it in 0 until h }
                .associateWith { y -> IntArray(w * 3).also { blurRow(p, w, y, it) } }
        }
        Bands.run(bands) { b, band -> unsharpBand(p, w, h, band, outside[b], amount) }
        return p
    }

    /** One row blurred sideways: red, green and blue sums (times 9) for each pixel. */
    private fun blurRow(p: IntArray, w: Int, y: Int, into: IntArray) {
        val base = y * w
        for (x in 0 until w) {
            var sr = 0; var sg = 0; var sb = 0
            for (j in 0 until 5) {
                val c = p[base + (x + j - 2).coerceIn(0, w - 1)]
                val kj = if (j < 3) j + 1 else 5 - j // 1 2 3 2 1
                sr += kj * (c shr 16 and 0xFF); sg += kj * (c shr 8 and 0xFF); sb += kj * (c and 0xFF)
            }
            into[x * 3] = sr; into[x * 3 + 1] = sg; into[x * 3 + 2] = sb
        }
    }

    private fun unsharpBand(p: IntArray, w: Int, h: Int, band: IntRange, outside: Map<Int, IntArray>, amount: Float) {
        val rows = Array(5) { IntArray(w * 3) }
        val held = IntArray(5) { -1 }
        fun row(y: Int): IntArray {
            if (y !in band) return outside.getValue(y)
            val slot = y % 5
            if (held[slot] != y) {
                held[slot] = y
                blurRow(p, w, y, rows[slot])
            }
            return rows[slot]
        }
        val window = arrayOfNulls<IntArray>(5)
        for (y in band) {
            for (j in 0 until 5) window[j] = row((y + j - 2).coerceIn(0, h - 1))
            val base = y * w
            val r0 = window[0]!!; val r1 = window[1]!!; val r2 = window[2]!!; val r3 = window[3]!!; val r4 = window[4]!!
            for (x in 0 until w) {
                val c = p[base + x]
                val i = x * 3
                // Blurred red, green and blue: 1 2 3 2 1 down the five rows (no allocation per pixel).
                val br = (r0[i] + 2 * r1[i] + 3 * r2[i] + 2 * r3[i] + r4[i]) / 81f
                val bg = (r0[i + 1] + 2 * r1[i + 1] + 3 * r2[i + 1] + 2 * r3[i + 1] + r4[i + 1]) / 81f
                val bb = (r0[i + 2] + 2 * r1[i + 2] + 3 * r2[i + 2] + 2 * r3[i + 2] + r4[i + 2]) / 81f
                val cr = c shr 16 and 0xFF; val cg = c shr 8 and 0xFF; val cb = c and 0xFF
                val nr = (cr + amount * (cr - br) + 0.5f).toInt().coerceIn(0, 255)
                val ng = (cg + amount * (cg - bg) + 0.5f).toInt().coerceIn(0, 255)
                val nb = (cb + amount * (cb - bb) + 0.5f).toInt().coerceIn(0, 255)
                p[base + x] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
    }

    // ---- Step 15: text page or picture page

    /** A pixel is strongly coloured when its colourfulness is this much above the paper's. */
    private const val COLOURED = 50
    /** A page with fewer strongly coloured pixels than this share is a text page. */
    private const val TEXT_MAX_COLOURED = 0.02

    /**
     * True for pages of text (black, grey or a little coloured ink), false for pages with colour
     * pictures: the share of strongly coloured pixels, measured against the paper's own tint
     * so cream paper or warm light do not count.
     */
    fun isMostlyText(bmp: Bitmap): Boolean = colouredShare(small(pixels(bmp))) < TEXT_MAX_COLOURED

    private fun colouredShare(s: Px): Double {
        val paperChroma = chroma(paperOf(s))
        var n = 0
        for (c in s.p) if (chroma(c) - paperChroma > COLOURED) n++
        return n.toDouble() / s.p.size
    }

    /** Hasler and Süsstrunk's colourfulness (0 for grey pages; above about 30 for colour photos). */
    fun colourfulness(bmp: Bitmap): Double {
        val s = small(pixels(bmp))
        var mRg = 0.0; var mYb = 0.0; var qRg = 0.0; var qYb = 0.0
        for (c in s.p) {
            val r = (c shr 16 and 0xFF).toDouble(); val g = (c shr 8 and 0xFF).toDouble(); val b = (c and 0xFF).toDouble()
            val rg = r - g; val yb = 0.5 * (r + g) - b
            mRg += rg; mYb += yb; qRg += rg * rg; qYb += yb * yb
        }
        val n = s.p.size.toDouble()
        mRg /= n; mYb /= n
        val sd = sqrt(max(0.0, qRg / n - mRg * mRg) + max(0.0, qYb / n - mYb * mYb))
        return sd + 0.3 * sqrt(mRg * mRg + mYb * mYb)
    }

    // ---- All together

    /** What the checks find on this page, without changing it. */
    fun report(bmp: Bitmap): Report {
        val full = pixels(bmp)
        val s = small(full)
        val paper = paperOf(s)
        return Report(
            fingers = fingerMask(s, paper) != null,
            edges = edgeDepths(s, paper).any { it != null } || findSpecks(s, paper) != null,
            moire = findPeak(full) != null,
        )
    }

    /** Desk edges and loose specks near the border, then fingers, then screen pattern, each only when allowed by [options]. */
    fun clean(bmp: Bitmap, options: Options = Options.ALL): Result {
        if (!options.any) return Result(bmp, Report())
        var cur = pixels(bmp)
        // One small copy for the steps while the page is unchanged; once a step has painted on it, the next
        // steps make their own (null), so each sees the page as it is then, as when every step made its own.
        var s: Px? = if (reuseSmall) small(cur) else null
        val paper = paperOf(s ?: small(cur))
        var edges = false; var fingers = false; var moire = false
        if (options.edges) {
            edgesOn(cur, paper, s)?.let { cur = it; edges = true; s = null }
            // cur is this call's own pixel copy, so the specks are painted in place.
            if (specksOn(cur, paper, s)) { edges = true; s = null }
        }
        if (options.fingers) fingersOn(cur, paper, s)?.let { cur = it; fingers = true }
        if (options.moire) moireOn(cur)?.let { cur = it; moire = true }
        val report = Report(fingers, edges, moire)
        return Result(if (report.any) cur.toBitmap() else bmp, report)
    }
}
