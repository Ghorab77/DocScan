package com.docscan.app.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One recognized line. Box is normalized 0..1 with the origin at the top-left. */
data class OcrLine(val text: String, val x: Float, val y: Float, val w: Float, val h: Float)

fun List<OcrLine>.toJson(): String = JSONArray().also { arr ->
    forEach { arr.put(JSONObject().put("t", it.text).put("x", it.x).put("y", it.y).put("w", it.w).put("h", it.h)) }
}.toString()

fun ocrLinesFromJson(json: String?): List<OcrLine> {
    if (json.isNullOrEmpty()) return emptyList()
    val arr = JSONArray(json)
    return (0 until arr.length()).map {
        val o = arr.getJSONObject(it)
        OcrLine(o.getString("t"), o.getDouble("x").toFloat(), o.getDouble("y").toFloat(),
            o.getDouble("w").toFloat(), o.getDouble("h").toFloat())
    }
}

/**
 * On-device OCR with PaddleOCR PP-OCRv5 mobile models on ONNX Runtime:
 * PP-OCRv5_mobile_det (text lines) + arabic_PP-OCRv5_mobile_rec (Arabic, English, digits).
 * Models and dictionary are bundled in assets/ocr by the build.
 */
class OcrEngine private constructor(context: Context) {
    private val env = OrtEnvironment.getEnvironment()
    private val det: OrtSession
    private val rec: OrtSession
    private val dict: List<String>

    init {
        val assets = context.assets
        val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(4) }
        det = env.createSession(assets.open("ocr/det.onnx").use { it.readBytes() }, options)
        rec = env.createSession(assets.open("ocr/rec.onnx").use { it.readBytes() }, options)
        val json = JSONArray(assets.open("ocr/dict.json").use { it.readBytes().toString(Charsets.UTF_8) })
        dict = (0 until json.length()).map { json.getString(it) }
    }

    @Synchronized
    fun recognize(page: Bitmap): List<OcrLine> {
        val boxes = detect(page)
        return boxes.mapNotNull { box ->
            val text = recognizeLine(page, box).trim()
            if (text.isEmpty()) null
            else OcrLine(
                text,
                box.left / page.width, box.top / page.height,
                (box.right - box.left) / page.width, (box.bottom - box.top) / page.height,
            )
        }
    }

    private data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float)

    // ---- Detection (DBNet): probability map -> connected regions -> expanded boxes

    private fun detect(page: Bitmap): List<Box> {
        val w0 = page.width
        val h0 = page.height
        val scale = 960f / max(w0, h0)
        val rw = max(32, (w0 * scale / 32f).roundToInt() * 32)
        val rh = max(32, (h0 * scale / 32f).roundToInt() * 32)
        val resized = Bitmap.createScaledBitmap(page, rw, rh, true)
        val px = IntArray(rw * rh).also { resized.getPixels(it, 0, rw, 0, 0, rw, rh) }

        // BGR, ImageNet mean/std, CHW
        val plane = rw * rh
        val input = FloatArray(3 * plane)
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)
        for (i in 0 until plane) {
            val p = px[i]
            val b = (p and 0xFF) / 255f
            val g = (p shr 8 and 0xFF) / 255f
            val r = (p shr 16 and 0xFF) / 255f
            input[i] = (b - mean[0]) / std[0]
            input[plane + i] = (g - mean[1]) / std[1]
            input[2 * plane + i] = (r - mean[2]) / std[2]
        }

        val prob: FloatArray = OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, rh.toLong(), rw.toLong())).use { tensor ->
            det.run(mapOf(det.inputNames.first() to tensor)).use { out ->
                val buf = (out[0] as OnnxTensor).floatBuffer
                FloatArray(buf.remaining()).also { buf.get(it) }
            }
        }

        // Connected components on the binarized map (4-connectivity).
        val labels = IntArray(plane)
        val stack = IntArray(plane)
        val boxes = ArrayList<Box>()
        var label = 0
        for (start in 0 until plane) {
            if (prob[start] <= 0.3f || labels[start] != 0) continue
            label++
            var sp = 0
            stack[sp++] = start
            labels[start] = label
            var minX = rw; var minY = rh; var maxX = 0; var maxY = 0
            var sum = 0f; var count = 0
            while (sp > 0) {
                val idx = stack[--sp]
                val x = idx % rw
                val y = idx / rw
                minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
                sum += prob[idx]; count++
                if (x > 0) push(idx - 1, prob, labels, label, stack, sp)?.let { sp = it }
                if (x < rw - 1) push(idx + 1, prob, labels, label, stack, sp)?.let { sp = it }
                if (y > 0) push(idx - rw, prob, labels, label, stack, sp)?.let { sp = it }
                if (y < rh - 1) push(idx + rw, prob, labels, label, stack, sp)?.let { sp = it }
            }
            val bw = maxX - minX + 1
            val bh = maxY - minY + 1
            if (min(bw, bh) < 3 || sum / count < 0.6f) continue
            val d = bw * bh * 1.5f / (2f * (bw + bh)) // unclip distance
            val l = max(0f, minX - d); val t = max(0f, minY - d)
            val r = min(rw.toFloat(), minX + bw + d); val b = min(rh.toFloat(), minY + bh + d)
            boxes += Box(l * w0 / rw, t * h0 / rh, r * w0 / rw, b * h0 / rh)
        }
        // Reading order: rows top to bottom, then left to right.
        val rowHeight = max(8f, h0 / 60f)
        return boxes.sortedWith(compareBy<Box>({ (it.top / rowHeight).toInt() }, { it.left }))
    }

    private fun push(idx: Int, prob: FloatArray, labels: IntArray, label: Int, stack: IntArray, sp: Int): Int? {
        if (prob[idx] <= 0.3f || labels[idx] != 0) return null
        labels[idx] = label
        stack[sp] = idx
        return sp + 1
    }

    // ---- Recognition (CTC)

    private fun recognizeLine(page: Bitmap, box: Box): String {
        val l = box.left.toInt().coerceIn(0, page.width - 1)
        val t = box.top.toInt().coerceIn(0, page.height - 1)
        val cw = (box.right.toInt() - l).coerceIn(1, page.width - l)
        val ch = (box.bottom.toInt() - t).coerceIn(1, page.height - t)
        val crop = Bitmap.createBitmap(page, l, t, cw, ch)
        val nh = 48
        val nw = ceil(nh * cw / ch.toFloat()).toInt().coerceIn(16, 3200)
        val line = Bitmap.createScaledBitmap(crop, nw, nh, true)
        val px = IntArray(nw * nh).also { line.getPixels(it, 0, nw, 0, 0, nw, nh) }
        val plane = nw * nh
        val input = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val p = px[i]
            input[i] = ((p and 0xFF) / 255f - 0.5f) / 0.5f
            input[plane + i] = ((p shr 8 and 0xFF) / 255f - 0.5f) / 0.5f
            input[2 * plane + i] = ((p shr 16 and 0xFF) / 255f - 0.5f) / 0.5f
        }

        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, nh.toLong(), nw.toLong())).use { tensor ->
            rec.run(mapOf(rec.inputNames.first() to tensor)).use { out ->
                val result = out[0] as OnnxTensor
                val shape = result.info.shape // [1, T, C]
                val steps = shape[1].toInt()
                val classes = shape[2].toInt()
                val buf = result.floatBuffer
                val probs = FloatArray(buf.remaining()).also { buf.get(it) }
                val hasSpace = classes == dict.size + 2
                val sb = StringBuilder()
                var prev = -1
                for (s in 0 until steps) {
                    var best = 0
                    var bestP = -1f
                    val off = s * classes
                    for (c in 0 until classes) {
                        val v = probs[off + c]
                        if (v > bestP) { bestP = v; best = c }
                    }
                    if (best != prev && best != 0) {
                        val k = best - 1
                        when {
                            k < dict.size -> sb.append(dict[k])
                            hasSpace -> sb.append(' ')
                        }
                    }
                    prev = best
                }
                val text = sb.toString()
                return if (ARABIC.containsMatchIn(text)) visualToLogical(text) else text
            }
        }
    }

    companion object {
        private val ARABIC = Regex("[\\u0600-\\u06FF]")
        private val LTR_RUN = Regex("[a-zA-Z0-9 :*./%+-]")

        /**
         * The Arabic model reads characters in visual (left-to-right) order. Reverse the
         * line while keeping runs of Latin letters and digits in their own order.
         */
        fun visualToLogical(s: String): String {
            val parts = ArrayList<String>()
            val cur = StringBuilder()
            for (c in s) {
                if (!LTR_RUN.matches(c.toString())) {
                    if (cur.isNotEmpty()) { parts += cur.toString(); cur.clear() }
                    parts += c.toString()
                } else cur.append(c)
            }
            if (cur.isNotEmpty()) parts += cur.toString()
            return parts.asReversed().joinToString("")
        }

        @Volatile private var instance: OcrEngine? = null
        fun get(context: Context): OcrEngine = instance ?: synchronized(this) {
            instance ?: OcrEngine(context.applicationContext).also { instance = it }
        }
    }
}
