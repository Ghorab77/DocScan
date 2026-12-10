package com.docscan.app.image

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Blur and page-change measures for the camera (capture-quality plan, steps 6 and 7).
 * Standard public methods only: variance of the Laplacian, a re-blur ratio, and mean absolute frame difference.
 * Every function works on grey values (0..255) in a row-major [IntArray] of [w] x [h] pixels;
 * a [Quad] is in normalised 0..1 frame coordinates.
 */
object Sharpness {
    /** Below this grey-level variance the page area has nothing to judge (blank paper): never called blurry. */
    private const val MIN_CONTRAST = 60.0
    /** A sharp page loses most of its Laplacian energy when blurred again; a soft one loses little. Above this it is soft. */
    const val SOFT_RATIO = 0.45
    /** Laplacian energy left after re-blurring, relative to the page's contrast. Below this the page is soft even when noisy. */
    const val MIN_DETAIL = 0.03
    /** Mean grey difference (0..255) between two pages' small pictures above which the page has changed. */
    const val PAGE_CHANGED = 6.0

    /** Pixels inside the page, shrunk 15 % towards its centre so the page edges (strong lines) do not count. Null: whole frame. */
    fun pageMask(w: Int, h: Int, quad: Quad?): BooleanArray? {
        quad ?: return null
        val cx = (quad.c[0] + quad.c[2] + quad.c[4] + quad.c[6]) / 4f
        val cy = (quad.c[1] + quad.c[3] + quad.c[5] + quad.c[7]) / 4f
        val px = FloatArray(4) { (cx + (quad.c[it * 2] - cx) * 0.85f) * w }
        val py = FloatArray(4) { (cy + (quad.c[it * 2 + 1] - cy) * 0.85f) * h }
        val x0 = max(0, px.min().toInt()); val x1 = min(w - 1, px.max().toInt() + 1)
        val y0 = max(0, py.min().toInt()); val y1 = min(h - 1, py.max().toInt() + 1)
        val mask = BooleanArray(w * h)
        for (y in y0..y1) for (x in x0..x1) {
            var sign = 0; var inside = true
            for (i in 0 until 4) {
                val j = (i + 1) % 4
                val cr = (px[j] - px[i]) * (y - py[i]) - (py[j] - py[i]) * (x - px[i])
                val s = if (cr >= 0) 1 else -1
                if (sign == 0) sign = s else if (s != sign) { inside = false; break }
            }
            if (inside) mask[y * w + x] = true
        }
        return mask
    }

    /** Variance of the 4-neighbour Laplacian over the page area: high for a sharp page, low for a blurred one. */
    fun laplacianVariance(luma: IntArray, w: Int, h: Int, quad: Quad? = null): Double =
        laplacianVariance(luma, w, h, pageMask(w, h, quad))

    private fun laplacianVariance(luma: IntArray, w: Int, h: Int, mask: BooleanArray?): Double {
        var n = 0; var sum = 0.0; var sq = 0.0
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (mask != null && !mask[i]) continue
                val l = (luma[i - 1] + luma[i + 1] + luma[i - w] + luma[i + w] - 4 * luma[i]).toDouble()
                sum += l; sq += l * l; n++
            }
        }
        if (n < 16) return 0.0
        val mean = sum / n
        return sq / n - mean * mean
    }

    private fun variance(luma: IntArray, mask: BooleanArray?): Double {
        var n = 0; var sum = 0.0; var sq = 0.0
        for (i in luma.indices) {
            if (mask != null && !mask[i]) continue
            val v = luma[i].toDouble(); sum += v; sq += v * v; n++
        }
        if (n == 0) return 0.0
        val mean = sum / n
        return sq / n - mean * mean
    }

    /** The picture blurred once more with the [1 2 1] x [1 2 1] / 16 kernel. */
    fun reblur(luma: IntArray, w: Int, h: Int): IntArray {
        val tmp = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            tmp[i] = luma[if (x > 0) i - 1 else i] + 2 * luma[i] + luma[if (x < w - 1) i + 1 else i]
        }
        return IntArray(w * h) { i ->
            val y = i / w
            (tmp[if (y > 0) i - w else i] + 2 * tmp[i] + tmp[if (y < h - 1) i + w else i] + 8) / 16
        }
    }

    /** How the page reads: the re-blur ratio and the detail left, as used by [isBlurry]. */
    class Verdict(val softRatio: Double, val detail: Double, val contrast: Double) {
        val blurry: Boolean get() = contrast >= MIN_CONTRAST && (softRatio > SOFT_RATIO || detail < MIN_DETAIL)
    }

    /**
     * Judges a still picture on its own, without a scene to compare with (the shot after a manual press).
     * The picture is blurred once more: a sharp page loses most of its Laplacian energy (ratio around 0.1 to 0.2),
     * a soft one keeps most of it (0.5 and up). The detail left after re-blurring, against the page's contrast,
     * catches very blurred pages where camera noise would fool the ratio.
     */
    fun judge(luma: IntArray, w: Int, h: Int, quad: Quad? = null): Verdict {
        val mask = pageMask(w, h, quad)
        val contrast = variance(luma, mask)
        val lap = laplacianVariance(luma, w, h, mask)
        val lapBlur = laplacianVariance(reblur(luma, w, h), w, h, mask)
        val ratio = if (lap > 0) lapBlur / lap else 1.0
        val detail = if (contrast > 0) lapBlur / contrast else 0.0
        return Verdict(ratio, detail, contrast)
    }

    fun isBlurry(luma: IntArray, w: Int, h: Int, quad: Quad? = null): Boolean = judge(luma, w, h, quad).blurry

    /** Grey values of a photo, downscaled by halving (which averages pixels, so sensor noise fades) to about [maxSide]. */
    fun lumaOf(bmp: Bitmap, maxSide: Int = 960): Triple<IntArray, Int, Int> {
        var b = bmp
        while (max(b.width, b.height) > maxSide * 2) {
            val next = Bitmap.createScaledBitmap(b, max(1, b.width / 2), max(1, b.height / 2), true)
            if (b !== bmp) b.recycle()
            b = next
        }
        if (max(b.width, b.height) > maxSide) {
            val k = maxSide.toFloat() / max(b.width, b.height)
            val next = Bitmap.createScaledBitmap(b, max(1, (b.width * k).toInt()), max(1, (b.height * k).toInt()), true)
            if (b !== bmp) b.recycle()
            b = next
        }
        val w = b.width; val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        if (b !== bmp) b.recycle()
        for (i in px.indices) {
            val c = px[i]
            px[i] = ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
        }
        return Triple(px, w, h)
    }

    /** Is this photo's page clearly soft? (Manual shots: the review then warns and offers Retake first.) */
    fun isBlurry(bmp: Bitmap, quad: Quad?): Boolean {
        val (luma, w, h) = lumaOf(bmp)
        return isBlurry(luma, w, h, quad)
    }

    /**
     * The page area resampled to a small fixed grid ([gw] x [gh]), each cell the mean of a patch about the cell's size,
     * with the mean brightness taken away. Two shots of the same page give nearly the same grid
     * even when the phone moved a little; a turned page gives a different one.
     */
    fun pageSignature(luma: IntArray, w: Int, h: Int, quad: Quad?, gw: Int = 24, gh: Int = 18): IntArray {
        val q = quad ?: Quad.FULL
        val c = q.c
        val qw = max(abs(c[2] - c[0]), abs(c[4] - c[6])) * w; val qh = max(abs(c[7] - c[1]), abs(c[5] - c[3])) * h
        val r = max(1, (min(qw / gw, qh / gh) / 2).toInt())
        val out = IntArray(gw * gh)
        for (gy in 0 until gh) {
            val v = (gy + 0.5f) / gh
            for (gx in 0 until gw) {
                val u = (gx + 0.5f) / gw
                // Bilinear position between the corners TL, TR, BR, BL.
                val tx = c[0] + (c[2] - c[0]) * u; val ty = c[1] + (c[3] - c[1]) * u
                val bx = c[6] + (c[4] - c[6]) * u; val by = c[7] + (c[5] - c[7]) * u
                val x = ((tx + (bx - tx) * v) * w).toInt(); val y = ((ty + (by - ty) * v) * h).toInt()
                var s = 0; var n = 0
                for (dy in -r..r) for (dx in -r..r) {
                    val xx = x + dx; val yy = y + dy
                    if (xx in 0 until w && yy in 0 until h) { s += luma[yy * w + xx]; n++ }
                }
                out[gy * gw + gx] = if (n > 0) s / n else 0
            }
        }
        val mean = out.average().toInt()
        for (i in out.indices) out[i] -= mean
        return out
    }

    /** Mean absolute difference of two equal-size grey pictures (every [step]-th pixel). */
    fun meanAbsDiff(a: IntArray, b: IntArray, step: Int = 1): Double {
        if (a.size != b.size || a.isEmpty()) return 255.0
        var s = 0L; var n = 0
        var i = 0
        while (i < a.size) { s += abs(a[i] - b[i]); n++; i += step }
        return s.toDouble() / n
    }

    /** Has the page under the camera changed since [last] (both from [pageSignature])? */
    fun pageChanged(last: IntArray?, now: IntArray): Boolean = last == null || meanAbsDiff(last, now) > PAGE_CHANGED
}
