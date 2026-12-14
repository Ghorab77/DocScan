package com.docscan.app.image

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.nio.FloatBuffer
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Finds the page's four corners in a photo with DocQuadNet-256, a small corner model from
 * MakeACopy (github.com/egdels/makeacopy, Apache-2.0, see assets/docquad/NOTICE), run on the
 * ONNX Runtime that OCR already uses.
 *
 * The photo is fitted into a 256 x 256 picture (black bars, RGB 0..1). The model returns four
 * corner heatmaps (TL, TR, BR, BL) and a page mask, each 64 x 64. Each corner is the heatmap's
 * peak, refined to a fraction of a cell. Confidence = the weakest corner peak (as a probability)
 * x how well the corner outline agrees with the page mask (intersection over union), as MakeACopy
 * does: about 0.9 for a clear page, near 0 when there is none.
 *
 * The live viewfinder and the final photo both use it, with the extra looks of [PageSearch].
 */
class PageModel private constructor(bytes: ByteArray) {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession = env.createSession(
        bytes, OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) },
    )
    private val inputName = session.inputNames.first()

    /** A page outline and how sure the model is of it (0..1). */
    class Found(val quad: Quad, val confidence: Float)

    /** The page in [bitmap], or null when the model's outline is not a usable quadrilateral. */
    @Synchronized
    fun find(bitmap: Bitmap): Found? {
        val box = Letterbox.of(bitmap.width, bitmap.height)
        val input = toInput(bitmap, box)
        val (heat, mask) = OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, SIZE.toLong(), SIZE.toLong())).use { t ->
            session.run(mapOf(inputName to t)).use { r ->
                val heat = (r.get(HEATMAPS).orElse(r.get(0)) as OnnxTensor).floatBuffer.toArray()
                val mask = (r.get(MASK).orElse(r.get(1)) as OnnxTensor).floatBuffer.toArray()
                heat to mask
            }
        }
        return decode(heat, mask, box)
    }

    /** How the photo sits in the 256 x 256 model input: its size there and the black bars. */
    internal class Letterbox(val srcW: Int, val srcH: Int, val w: Int, val h: Int, val ox: Int, val oy: Int) {
        /** Model-input pixel -> 0..1 on the photo. */
        fun toPhotoX(x: Double) = ((x - ox) / w).toFloat()
        fun toPhotoY(y: Double) = ((y - oy) / h).toFloat()

        companion object {
            fun of(srcW: Int, srcH: Int): Letterbox {
                val s = min(SIZE.toDouble() / srcW, SIZE.toDouble() / srcH)
                val w = (srcW * s).roundToInt().coerceIn(1, SIZE)
                val h = (srcH * s).roundToInt().coerceIn(1, SIZE)
                return Letterbox(srcW, srcH, w, h, (SIZE - w) / 2, (SIZE - h) / 2)
            }
        }
    }

    companion object {
        private const val TAG = "PageModel"
        const val ASSET = "docquad/docquadnet256_trained_opset17.ort"
        /** From this confidence on the model's outline is used; below it the hand-written finder. */
        const val MIN_CONFIDENCE = 0.5f
        internal const val SIZE = 256
        internal const val GRID = 64
        private const val HEATMAPS = "corner_heatmaps"
        private const val MASK = "mask_logits"

        @Volatile private var instance: PageModel? = null
        @Volatile private var failed = false

        /**
         * The loaded model (loaded once, on the calling thread: call it off the main thread), or
         * null when it cannot be loaded, in which case the app keeps using [Geometry.detect].
         */
        fun get(context: Context): PageModel? {
            instance?.let { return it }
            if (failed) return null
            synchronized(this) {
                instance?.let { return it }
                if (failed) return null
                return runCatching {
                    PageModel(context.applicationContext.assets.open(ASSET).use { it.readBytes() })
                }.onFailure {
                    failed = true
                    Log.w(TAG, "Page model not loaded; using the hand-written finder", it)
                }.getOrNull().also { instance = it }
            }
        }

        /**
         * The page in a photo: the model's outline when it is confident, else [live] (the outline
         * the viewfinder showed when the shot was taken), else the rule-based finder's, else null.
         * Runs the model one or more times, so call it off the main thread.
         */
        fun detect(context: Context, bitmap: Bitmap, live: Quad? = null): Quad? {
            val found = runCatching { get(context)?.let { PageSearch.search(it, bitmap) } }
                .onFailure { Log.w(TAG, "Page model failed on this photo", it) }
                .getOrNull()
            if (found != null && found.confidence >= MIN_CONFIDENCE) return found.quad
            return live ?: Geometry.detect(bitmap)
        }

        /** RGB 0..1, channels first, photo scaled into the middle of a black 256 x 256 square. */
        internal fun toInput(bitmap: Bitmap, box: Letterbox): FloatArray {
            // Halve first so the final scale-down averages enough pixels (a 2600 px photo down to
            // 256 in one bilinear step would skip most of them and alias).
            var b = bitmap
            while (b.width >= box.w * 2 && b.height >= box.h * 2) {
                val half = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
                if (b !== bitmap) b.recycle()
                b = half
            }
            val small = if (b.width == box.w && b.height == box.h) b else Bitmap.createScaledBitmap(b, box.w, box.h, true)
            if (b !== bitmap && b !== small) b.recycle()
            val px = IntArray(box.w * box.h)
            small.getPixels(px, 0, box.w, 0, 0, box.w, box.h)
            if (small !== bitmap) small.recycle()
            val plane = SIZE * SIZE
            val out = FloatArray(3 * plane)
            for (y in 0 until box.h) {
                for (x in 0 until box.w) {
                    val p = px[y * box.w + x]
                    val i = (y + box.oy) * SIZE + x + box.ox
                    out[i] = (p shr 16 and 0xFF) / 255f
                    out[plane + i] = (p shr 8 and 0xFF) / 255f
                    out[2 * plane + i] = (p and 0xFF) / 255f
                }
            }
            return out
        }

        /**
         * Model outputs -> page outline on the photo. [heat] is 4 x 64 x 64 corner logits (TL, TR,
         * BR, BL), [mask] 64 x 64 page logits. Null if the corners do not form a clockwise convex
         * quadrilateral roughly inside the photo.
         */
        internal fun decode(heat: FloatArray, mask: FloatArray, box: Letterbox): Found? {
            val cell = GRID * GRID
            val c256 = DoubleArray(8)
            var minPeak = 1.0
            for (k in 0 until 4) {
                val (x, y, logit) = peak(heat, k * cell)
                c256[k * 2] = x * (SIZE / GRID)
                c256[k * 2 + 1] = y * (SIZE / GRID)
                minPeak = min(minPeak, sigmoid(logit.toDouble()))
            }
            val c = FloatArray(8) { if (it % 2 == 0) box.toPhotoX(c256[it]) else box.toPhotoY(c256[it]) }
            if (c.any { it.isNaN() || it < -0.25f || it > 1.25f }) return null
            if (!convexClockwise(c, box.srcW.toFloat(), box.srcH.toFloat())) return null
            val confidence = (minPeak * maskAgreement(c256, mask)).toFloat()
            return Found(Quad(FloatArray(8) { c[it].coerceIn(0f, 1f) }), confidence)
        }

        /** Heatmap peak in 64-grid units (cell centre + parabolic sub-cell fit) and its logit. */
        private fun peak(h: FloatArray, off: Int): Triple<Double, Double, Float> {
            var best = -Float.MAX_VALUE
            var bx = 0
            var by = 0
            for (y in 0 until GRID) for (x in 0 until GRID) {
                val v = h[off + y * GRID + x]
                if (v > best) { best = v; bx = x; by = y }
            }
            fun at(x: Int, y: Int) = h[off + y * GRID + x].toDouble()
            fun fit(l: Double, c: Double, r: Double): Double {
                val d = l - 2 * c + r
                return if (d < -1e-12) (0.5 * (l - r) / d).coerceIn(-0.5, 0.5) else 0.0
            }
            val dx = if (bx in 1 until GRID - 1) fit(at(bx - 1, by), at(bx, by), at(bx + 1, by)) else 0.0
            val dy = if (by in 1 until GRID - 1) fit(at(bx, by - 1), at(bx, by), at(bx, by + 1)) else 0.0
            return Triple(bx + 0.5 + dx, by + 0.5 + dy, best)
        }

        /** Intersection over union, on the 64 x 64 grid, of the corner outline and the page mask. */
        internal fun maskAgreement(c256: DoubleArray, mask: FloatArray): Double {
            val q = DoubleArray(8) { c256[it] / (SIZE / GRID) }
            var inter = 0
            var union = 0
            val xs = DoubleArray(4)
            for (y in 0 until GRID) {
                val cy = y + 0.5
                var n = 0
                for (i in 0 until 4) {
                    val ax = q[i * 2]; val ay = q[i * 2 + 1]
                    val bx = q[(i + 1) % 4 * 2]; val by = q[(i + 1) % 4 * 2 + 1]
                    if ((ay > cy) != (by > cy)) xs[n++] = ax + (cy - ay) * (bx - ax) / (by - ay)
                }
                xs.sort(0, n)
                var k = 0
                var inside = false
                for (x in 0 until GRID) {
                    val cx = x + 0.5
                    while (k < n && xs[k] <= cx) { inside = !inside; k++ }
                    val inMask = mask[y * GRID + x] > 0f
                    if (inside && inMask) inter++
                    if (inside || inMask) union++
                }
            }
            return if (union == 0) 0.0 else inter.toDouble() / union
        }

        /** TL, TR, BR, BL going clockwise on screen with every turn the same way (in pixels). */
        private fun convexClockwise(c: FloatArray, w: Float, h: Float): Boolean {
            for (i in 0 until 4) {
                val a = i; val b = (i + 1) % 4; val d = (i + 2) % 4
                val abx = (c[b * 2] - c[a * 2]) * w; val aby = (c[b * 2 + 1] - c[a * 2 + 1]) * h
                val bdx = (c[d * 2] - c[b * 2]) * w; val bdy = (c[d * 2 + 1] - c[b * 2 + 1]) * h
                if (abx * bdy - aby * bdx <= 0f) return false
            }
            return true
        }

        private fun sigmoid(x: Double) = 1.0 / (1.0 + exp(-x))

        private fun FloatBuffer.toArray(): FloatArray = FloatArray(remaining()).also { get(it) }
    }
}
