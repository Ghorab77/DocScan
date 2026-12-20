package com.docscan.app.image

import android.graphics.Bitmap
import android.graphics.Matrix
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The page corner model alone misses a page that is small in the frame, dim, sideways or tilted.
 * Live frames and the taken photo both go through this.
 * These extra looks find it: a second run zoomed in on the first guess, and runs on turned copies.
 * The best outline, by the model's own confidence, wins.
 */
object PageSearch {
    /** From here on no further look is needed. */
    const val SURE = 0.75f
    /** Turns tried after the picture as it is, in degrees clockwise. */
    private val TURNS = intArrayOf(90, 30, -30, 45, -45)
    /** Room left around the first guess when zooming in, as a share of its size. */
    private const val ZOOM_PAD = 0.25f

    /**
     * Turned looks start from a copy halved down to about this long side. The model sees 256 pixels whatever it
     * is given, and this still leaves two halvings of averaging before that; turning a 2400 pixel photo instead
     * costs four times the work for the same picture in the model. The zoomed look keeps using the whole photo.
     */
    internal const val TURN_SIDE = 1024

    /** How many looks (turns) the last [search] took, for the timing log. */
    @Volatile var lastLooks = 0
        private set

    /** Every look, until one is sure: for the taken photo, where a second of work is fine. */
    fun search(model: PageModel, photo: Bitmap): PageModel.Found? {
        var looks = 1
        var best = look(model, photo, 0, null)
        if (best == null || best.confidence < SURE) {
            val base = turnBase(photo)
            try {
                for (a in TURNS) {
                    if (best != null && best.confidence >= SURE) break
                    looks++
                    best = look(model, photo, a, best, base)
                }
            } finally {
                if (base !== photo) base.recycle()
            }
        }
        lastLooks = looks
        return best
    }

    /** [photo] halved (2 x 2 pixels averaged each time) while half of it is still at least [TURN_SIDE] long. */
    internal fun turnBase(photo: Bitmap): Bitmap {
        var b = photo
        while (max(b.width, b.height) / 2 >= TURN_SIDE && min(b.width, b.height) / 2 >= 1) {
            val half = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
            if (b !== photo) b.recycle()
            b = half
        }
        return b
    }

    /**
     * One look at [angle] degrees (plus a zoom when unsure); returns the better of it and [best]. A turned look
     * is made from [turnFrom], the same picture as [bmp] or a smaller copy of it; corners are shares of the
     * picture (0..1), so they are the same on both. The zoom always reads [bmp].
     */
    private fun look(model: PageModel, bmp: Bitmap, angle: Int, best: PageModel.Found?, turnFrom: Bitmap = bmp): PageModel.Found? {
        val found = (if (angle == 0) model.find(bmp) else turned(model, turnFrom, angle)) ?: return best
        if (best != null && best.confidence >= found.confidence) return best
        if (found.confidence >= SURE || found.confidence < 0.1f) return found
        val zoomed = zoomed(model, bmp, found.quad)
        return if (zoomed != null && zoomed.confidence > found.confidence) zoomed else found
    }

    /** The model on a turned copy of [bmp], its corners turned back onto [bmp]. */
    private fun turned(model: PageModel, bmp: Bitmap, angle: Int): PageModel.Found? {
        val m = Matrix().apply { postRotate(angle.toFloat()) }
        val copy = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        val found = model.find(copy)
        val tw = copy.width; val th = copy.height
        if (copy !== bmp) copy.recycle()
        if (found == null) return null
        return PageModel.Found(Quad(order(unturn(found.quad.c, angle, tw, th, bmp.width, bmp.height), bmp.width, bmp.height)), found.confidence)
    }

    /** The model on the part of [bmp] around [guess], its corners mapped back. */
    private fun zoomed(model: PageModel, bmp: Bitmap, guess: Quad): PageModel.Found? {
        val c = guess.c
        val x0 = min(min(c[0], c[2]), min(c[4], c[6])); val x1 = max(max(c[0], c[2]), max(c[4], c[6]))
        val y0 = min(min(c[1], c[3]), min(c[5], c[7])); val y1 = max(max(c[1], c[3]), max(c[5], c[7]))
        val dx = (x1 - x0) * ZOOM_PAD; val dy = (y1 - y0) * ZOOM_PAD
        val left = ((x0 - dx).coerceIn(0f, 1f) * bmp.width).toInt()
        val top = ((y0 - dy).coerceIn(0f, 1f) * bmp.height).toInt()
        val w = (((x1 + dx).coerceIn(0f, 1f) * bmp.width).roundToInt() - left).coerceAtMost(bmp.width - left)
        val h = (((y1 + dy).coerceIn(0f, 1f) * bmp.height).roundToInt() - top).coerceAtMost(bmp.height - top)
        if (w < 32 || h < 32 || (w >= bmp.width && h >= bmp.height)) return null
        val crop = Bitmap.createBitmap(bmp, left, top, w, h)
        val found = model.find(crop)
        if (crop !== bmp) crop.recycle()
        if (found == null) return null
        val back = FloatArray(8) {
            if (it % 2 == 0) (left + found.quad.c[it] * w) / bmp.width else (top + found.quad.c[it] * h) / bmp.height
        }
        return PageModel.Found(Quad(back), found.confidence)
    }

    /**
     * Corners (0..1) on a copy turned [angle] degrees clockwise, [turnedW] x [turnedH], back to
     * 0..1 on the [w] x [h] picture it was made from.
     */
    internal fun unturn(c: FloatArray, angle: Int, turnedW: Int, turnedH: Int, w: Int, h: Int): FloatArray {
        val t = Math.toRadians(-angle.toDouble())
        val out = FloatArray(8)
        for (i in 0 until 4) {
            val dx = c[i * 2] * turnedW - turnedW / 2.0
            val dy = c[i * 2 + 1] * turnedH - turnedH / 2.0
            out[i * 2] = ((cos(t) * dx - sin(t) * dy + w / 2.0) / w).toFloat().coerceIn(0f, 1f)
            out[i * 2 + 1] = ((sin(t) * dx + cos(t) * dy + h / 2.0) / h).toFloat().coerceIn(0f, 1f)
        }
        return out
    }

    /** The same four corners as top-left, top-right, bottom-right, bottom-left of the picture. */
    internal fun order(c: FloatArray, w: Int, h: Int): FloatArray {
        val cx = (0 until 4).sumOf { (c[it * 2] * w).toDouble() } / 4
        val cy = (0 until 4).sumOf { (c[it * 2 + 1] * h).toDouble() } / 4
        // With y pointing down, a growing angle goes clockwise on screen.
        val round = (0 until 4).sortedBy { atan2(c[it * 2 + 1] * h - cy, c[it * 2] * w - cx) }
        val start = (0 until 4).minByOrNull { c[round[it] * 2] * w + c[round[it] * 2 + 1] * h }!!
        return FloatArray(8) { c[round[(start + it / 2) % 4] * 2 + it % 2] }
    }

    /**
     * How far the corners of [a] are from those of [b] (largest single move, share of the frame).
     * The same outline counts as the same whichever corner is listed first, so a model that names
     * the corners of a diamond-like page differently from one frame to the next does not look like
     * a jump.
     */
    internal fun drift(a: Quad, b: Quad): Float {
        var best = Float.MAX_VALUE
        for (s in 0 until 4) {
            var worst = 0f
            for (i in 0 until 8) worst = max(worst, abs(a.c[i] - b.c[(i + s * 2) % 8]))
            best = min(best, worst)
        }
        return best
    }

    /** Another turn must beat the current one by this much confidence to take over, or the outline flips between two near-equal guesses. */
    private const val SWITCH_MARGIN = 0.05f

    /**
     * The same search spread over live frames: each frame runs the look that worked last and, while
     * unsure, one more, so the viewfinder stays quick. Used from one thread.
     */
    class Live(private val model: PageModel) {
        private val all = intArrayOf(0) + TURNS
        private var angle = 0
        private var next = 1
        private var last: Quad? = null
        private var missed = 0

        /** True when the last [find] gave back the previous outline because this frame found nothing. */
        var held = false
            private set

        fun find(frame: Bitmap): Quad? {
            held = false
            var best = look(model, frame, angle, null)
            var bestAngle = angle
            if (best == null || best.confidence < SURE) {
                val other = all[next]
                next = (next + 1) % all.size
                if (other != angle) {
                    val better = look(model, frame, other, best)
                    if (better != null && better !== best && (best == null || better.confidence >= best.confidence + SWITCH_MARGIN)) {
                        best = better; bestAngle = other
                    }
                }
            }
            if (best != null && best.confidence >= PageModel.MIN_CONFIDENCE) {
                angle = bestAngle; missed = 0; last = best.quad
                return best.quad
            }
            // One missed frame keeps the outline, so it does not blink.
            if (++missed <= 1) { held = last != null; return last }
            last = null; angle = 0
            return null
        }
    }
}
