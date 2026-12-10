package com.docscan.app.image

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.nio.FloatBuffer
import kotlin.math.floor

/**
 * Flattens a curved page (an open book, a bent sheet) with UVDoc, a grid-based unwarping model
 * (github.com/tanguymagne/UVDoc, MIT, see assets/uvdoc/NOTICE), run on the ONNX Runtime the app
 * already ships.
 *
 * The photo is stretched to 488 x 712 (RGB 0..1). The model returns a 31 x 45 grid: for each point
 * of the flat page, where it is in the photo (x and y, -1..1). The full-size photo is then
 * resampled through that grid, like UVDoc's own bilinear_unwarping (and cv::remap): the grid is
 * upsampled bilinearly to the output size, then each output pixel is read bilinearly from the
 * photo. The model also finds the page's own edges, so a little desk around the page is cut off.
 */
class Unwarp private constructor(bytes: ByteArray) {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession = env.createSession(
        bytes, OrtSession.SessionOptions().apply { setIntraOpNumThreads(4) },
    )
    private val inputName = session.inputNames.first()

    /** The model's grid for [bitmap]: x values (GH x GW) then y values, -1..1 on the photo. */
    @Synchronized
    fun grid(bitmap: Bitmap): FloatArray =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(toInput(bitmap)), longArrayOf(1, 3, IN_H.toLong(), IN_W.toLong())).use { t ->
            session.run(mapOf(inputName to t)).use { r ->
                val b = (r.get(0) as OnnxTensor).floatBuffer
                FloatArray(b.remaining()).also { b.get(it) }
            }
        }

    /** [bitmap] flattened, the same size, or null when the model's grid does not look like a page. */
    fun flatten(bitmap: Bitmap): Bitmap? {
        val g = runCatching { grid(bitmap) }.onFailure { Log.w(TAG, "Unwarp model failed on this picture", it) }.getOrNull()
            ?: return null
        if (!plausible(g)) {
            Log.i(TAG, "Unwarp grid does not look like a page; picture kept as it was")
            return null
        }
        return remap(bitmap, g)
    }

    companion object {
        private const val TAG = "Unwarp"
        const val ASSET = "uvdoc/uvdoc_fp16w.onnx"
        internal const val IN_W = 488
        internal const val IN_H = 712
        internal const val GW = 31
        internal const val GH = 45

        @Volatile private var instance: Unwarp? = null
        @Volatile private var failed = false

        /** The loaded model (loaded once, on the calling thread: call it off the main thread), or null. */
        fun get(context: Context): Unwarp? {
            instance?.let { return it }
            if (failed) return null
            synchronized(this) {
                instance?.let { return it }
                if (failed) return null
                return runCatching {
                    Unwarp(context.applicationContext.assets.open(ASSET).use { it.readBytes() })
                }.onFailure {
                    failed = true
                    Log.w(TAG, "Unwarp model not loaded; curved pages stay as they are", it)
                }.getOrNull().also { instance = it }
            }
        }

        /**
         * [bitmap] with its curve flattened, or null when the model cannot be loaded or its result
         * looks wrong. Takes about a second on a phone: call it off the main thread.
         */
        fun flatten(context: Context, bitmap: Bitmap): Bitmap? = get(context)?.flatten(bitmap)

        /** RGB 0..1, channels first, the picture stretched to 488 x 712. */
        internal fun toInput(bitmap: Bitmap): FloatArray {
            // Halve first so the last scale-down averages enough pixels.
            var b = bitmap
            while (b.width >= IN_W * 2 && b.height >= IN_H * 2) {
                val half = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
                if (b !== bitmap) b.recycle()
                b = half
            }
            val small = if (b.width == IN_W && b.height == IN_H) b else Bitmap.createScaledBitmap(b, IN_W, IN_H, true)
            if (b !== bitmap && b !== small) b.recycle()
            val px = IntArray(IN_W * IN_H)
            small.getPixels(px, 0, IN_W, 0, 0, IN_W, IN_H)
            if (small !== bitmap) small.recycle()
            val plane = IN_W * IN_H
            val out = FloatArray(3 * plane)
            for (i in 0 until plane) {
                val p = px[i]
                out[i] = (p shr 16 and 0xFF) / 255f
                out[plane + i] = (p shr 8 and 0xFF) / 255f
                out[2 * plane + i] = (p and 0xFF) / 255f
            }
            return out
        }

        /**
         * Whether the grid looks like a page: finite, roughly inside the photo, x growing to the
         * right and y growing downwards almost everywhere (no folds), and covering a fair part of
         * the photo (not collapsed onto a corner).
         */
        internal fun plausible(g: FloatArray): Boolean {
            if (g.size != 2 * GH * GW) return false
            if (g.any { !it.isFinite() || it < -1.5f || it > 1.5f }) return false
            val y0 = GH * GW
            var ok = 0
            var total = 0
            for (r in 0 until GH) for (c in 0 until GW - 1) {
                total++
                if (g[r * GW + c + 1] > g[r * GW + c]) ok++
            }
            for (r in 0 until GH - 1) for (c in 0 until GW) {
                total++
                if (g[y0 + (r + 1) * GW + c] > g[y0 + r * GW + c]) ok++
            }
            if (ok < total * 0.95) return false
            var spanX = 0f
            for (r in 0 until GH) spanX += g[r * GW + GW - 1] - g[r * GW]
            var spanY = 0f
            for (c in 0 until GW) spanY += g[y0 + (GH - 1) * GW + c] - g[y0 + c]
            // Spans are on -1..1 (2 = the whole photo); the page should cover at least a quarter.
            return spanX / GH >= 0.5f && spanY / GW >= 0.5f
        }

        /**
         * Resamples [src] through grid [g] into a picture the size of [src] (or [outW] x [outH]):
         * bilinear upsampling of the grid with aligned corners, bilinear sampling of the photo,
         * edges repeated outside it.
         */
        internal fun remap(src: Bitmap, g: FloatArray, outW: Int = src.width, outH: Int = src.height): Bitmap {
            val sw = src.width
            val sh = src.height
            val px = IntArray(sw * sh).also { src.getPixels(it, 0, sw, 0, 0, sw, sh) }
            val out = IntArray(outW * outH)
            val y0 = GH * GW
            val rowX = FloatArray(GW)
            val rowY = FloatArray(GW)
            val maxX = (sw - 1).toFloat()
            val maxY = (sh - 1).toFloat()
            for (oy in 0 until outH) {
                val fy = if (outH > 1) oy * (GH - 1f) / (outH - 1) else 0f
                val r0 = floor(fy).toInt().coerceAtMost(GH - 2)
                val wy = fy - r0
                for (c in 0 until GW) {
                    val a = r0 * GW + c
                    val b = a + GW
                    rowX[c] = g[a] + (g[b] - g[a]) * wy
                    rowY[c] = g[y0 + a] + (g[y0 + b] - g[y0 + a]) * wy
                }
                for (ox in 0 until outW) {
                    val fx = if (outW > 1) ox * (GW - 1f) / (outW - 1) else 0f
                    val c0 = floor(fx).toInt().coerceAtMost(GW - 2)
                    val wx = fx - c0
                    val u = rowX[c0] + (rowX[c0 + 1] - rowX[c0]) * wx
                    val v = rowY[c0] + (rowY[c0 + 1] - rowY[c0]) * wx
                    val sx = ((u + 1f) * 0.5f * maxX).coerceIn(0f, maxX)
                    val sy = ((v + 1f) * 0.5f * maxY).coerceIn(0f, maxY)
                    val x0 = sx.toInt().coerceAtMost(sw - 1)
                    val yy0 = sy.toInt().coerceAtMost(sh - 1)
                    val x1 = (x0 + 1).coerceAtMost(sw - 1)
                    val y1 = (yy0 + 1).coerceAtMost(sh - 1)
                    val ax = sx - x0
                    val ay = sy - yy0
                    val p00 = px[yy0 * sw + x0]; val p10 = px[yy0 * sw + x1]
                    val p01 = px[y1 * sw + x0]; val p11 = px[y1 * sw + x1]
                    fun ch(s: Int): Int {
                        val top = (p00 shr s and 0xFF) + ((p10 shr s and 0xFF) - (p00 shr s and 0xFF)) * ax
                        val bot = (p01 shr s and 0xFF) + ((p11 shr s and 0xFF) - (p01 shr s and 0xFF)) * ax
                        return (top + (bot - top) * ay + 0.5f).toInt().coerceIn(0, 255)
                    }
                    out[oy * outW + ox] = (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
                }
            }
            return Bitmap.createBitmap(out, outW, outH, Bitmap.Config.ARGB_8888)
        }
    }
}
