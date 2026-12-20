package com.docscan.app.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import org.json.JSONArray
import org.json.JSONObject
import java.nio.FloatBuffer
import java.util.concurrent.CancellationException
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One recognized line. Box is normalized 0..1 with the origin at the top-left. */
data class OcrLine(val text: String, val x: Float, val y: Float, val w: Float, val h: Float)

fun List<OcrLine>.toJson(): String = JSONArray().also { arr ->
    forEach { arr.put(JSONObject().put("t", it.text).put("x", it.x).put("y", it.y).put("w", it.w).put("h", it.h)) }
}.toString()

fun ocrLinesFromJson(json: String?): List<OcrLine> = runCatching {
    if (json.isNullOrEmpty()) return@runCatching emptyList<OcrLine>()
    val arr = JSONArray(json)
    (0 until arr.length()).map {
        val o = arr.getJSONObject(it)
        OcrLine(o.getString("t"), o.getDouble("x").toFloat(), o.getDouble("y").toFloat(),
            o.getDouble("w").toFloat(), o.getDouble("h").toFloat())
    }
}.getOrDefault(emptyList()) // a damaged text record shows no text instead of crashing the screen

/** Where an upright check spent its time (for the shot's timing log): waiting its turn, finding lines, reading them. */
class OcrTimes {
    internal var waitedNs = 0L
    internal var linesNs = 0L
    internal var readNs = 0L
    val waitedMs: Long get() = waitedNs / 1_000_000
    val linesMs: Long get() = linesNs / 1_000_000
    val readMs: Long get() = readNs / 1_000_000
}

/** A text box on a page, in pixels. */
internal data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * Which way up a page is (plan step 13), from the text boxes and the reader's confidence alone.
 * Kept apart from the models so the decision can be tested with a stand-in reader.
 */
internal object Upright {
    /** Fewer text boxes than this: too little to go on. */
    const val MIN_BOXES = 3
    /** The widest lines are read both ways up. */
    const val LINES = 6
    /** The reader must be this much more confident one way up than the other. */
    const val MARGIN = 0.12f

    /** Most boxes are much taller than wide: the lines run down the page, which lies on its side. */
    fun linesRunDown(boxes: List<Box>): Boolean {
        val tall = boxes.count { it.height > 1.5f * it.width }
        val wide = boxes.count { it.width > 1.5f * it.height }
        return tall >= MIN_BOXES && tall > 2 * wide
    }

    /**
     * [boxesAt] gives the text boxes on the page turned that many quarters clockwise.
     * [confidence] gives the reader's mean confidence on those boxes of the page turned that many
     * quarters, or (flipped) on the same lines with the page turned half round more.
     */
    fun turns(boxesAt: (Int) -> List<Box>, confidence: (turns: Int, boxes: List<Box>, flipped: Boolean) -> Float): Int {
        var base = 0
        var boxes = boxesAt(0)
        if (linesRunDown(boxes)) {
            base = 1
            boxes = boxesAt(1)
            if (linesRunDown(boxes)) return 0
        }
        if (boxes.size < MIN_BOXES) return 0
        val widest = boxes.sortedByDescending { it.width }.take(LINES)
        val asIs = confidence(base, widest, false)
        val flipped = confidence(base, widest, true)
        return when {
            asIs - flipped >= MARGIN -> base
            flipped - asIs >= MARGIN -> (base + 2) % 4
            else -> 0
        }
    }
}

/**
 * Reading order of the lines on a page: rows top to bottom; within a row right to left when the row
 * is Arabic, otherwise left to right.
 *
 * Lines share a row when they overlap vertically by at least half the shorter one and the line's
 * middle lies inside the row. Cutting the page into fixed bands by the top edge (as before) split one
 * row in two whenever its boxes had slightly different tops or heights, and always read left to right.
 */
internal object ReadingOrder {
    /** Shortest vertical overlap, as a share of the shorter height, for two lines to share a row. */
    const val OVERLAP = 0.5f
    private val ARABIC = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF\\uFB50-\\uFDFF\\uFE70-\\uFEFF]")

    /** Lines grouped into rows, top to bottom; each row in reading order. */
    fun rows(lines: List<OcrLine>): List<List<OcrLine>> {
        if (lines.isEmpty()) return emptyList()
        val bands = ArrayList<MutableList<OcrLine>>()
        for (line in lines.sortedBy { it.y + it.h / 2 }) {
            val band = bands.lastOrNull()
            if (band != null && sharesRow(band, line)) band += line else bands += mutableListOf(line)
        }
        val pageRtl = rtl(lines) ?: false
        return bands.map { row ->
            if (rtl(row) ?: pageRtl) row.sortedByDescending { it.x + it.w } else row.sortedBy { it.x }
        }
    }

    fun sort(lines: List<OcrLine>): List<OcrLine> = rows(lines).flatten()

    private fun sharesRow(row: List<OcrLine>, line: OcrLine): Boolean {
        // The row's own band: the mean edges, so one tall or low box does not drag the row along.
        val top = row.sumOf { it.y.toDouble() }.toFloat() / row.size
        val bottom = row.sumOf { (it.y + it.h).toDouble() }.toFloat() / row.size
        val overlap = min(bottom, line.y + line.h) - max(top, line.y)
        val shorter = min(bottom - top, line.h)
        val middle = line.y + line.h / 2
        return shorter > 0f && overlap >= OVERLAP * shorter && middle in top..bottom
    }

    /** True for mostly Arabic letters, false for mostly Latin, null when there are no letters (digits only). */
    private fun rtl(lines: List<OcrLine>): Boolean? {
        var arabic = 0
        var latin = 0
        for (l in lines) {
            arabic += ARABIC.findAll(l.text).count { it.value[0].isLetter() }
            latin += l.text.count { it in 'a'..'z' || it in 'A'..'Z' }
        }
        return if (arabic == 0 && latin == 0) null else arabic >= latin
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

    /** Only one read at a time uses the models; waiting callers are let in in turn (see [OcrGate]). */
    private val gate = OcrGate()

    /**
     * Runs one model step ([work]) in its own turn at the models. A long background read takes one
     * turn per step, not one for the whole page, so a read the person waits for gets in after the
     * step running now instead of after the whole page. Each step gives the same answer either way.
     * [stop]: checked once the turn is there; true ends the read with a CancellationException.
     */
    private fun <T> step(urgent: Boolean, times: OcrTimes?, reading: Boolean, stop: () -> Boolean, work: () -> T): T {
        val asked = System.nanoTime()
        return gate.withTurn(urgent) {
            val began = System.nanoTime()
            if (stop()) throw CancellationException("upright check no longer wanted")
            try { work() } finally {
                if (times != null) {
                    val spent = System.nanoTime() - began
                    times.waitedNs += began - asked
                    if (reading) times.readNs += spent else times.linesNs += spent
                }
            }
        }
    }

    /**
     * The text lines of [page] in reading order (see [ReadingOrder]). An [urgent] call (one the person
     * is waiting for) goes ahead of background reads still waiting. Blocks: call off the main thread.
     */
    fun recognize(page: Bitmap, urgent: Boolean = false): List<OcrLine> {
        val boxes = step(urgent, null, false, NEVER) { detect(page) }
        val lines = boxes.mapNotNull { box ->
            val text = step(urgent, null, true, NEVER) { recognizeLine(page, box) }.text.trim()
            if (text.isEmpty()) null
            else OcrLine(
                text,
                box.left / page.width, box.top / page.height,
                (box.right - box.left) / page.width, (box.bottom - box.top) / page.height,
            )
        }
        return ReadingOrder.sort(lines)
    }

    /**
     * Clockwise quarter turns (0-3) that make [page] upright, or 0 when unsure.
     *
     * No extra model: the text boxes show whether lines run across or down the page, and the
     * reader is more confident on letters the right way up than upside down (see [Upright]).
     * [urgent] as in [recognize]. [stop] is checked before each model step: true ends the check with a
     * CancellationException (the answer is no longer wanted). [times] adds up where the time went.
     */
    fun uprightTurns(page: Bitmap, urgent: Boolean = false, stop: () -> Boolean = NEVER, times: OcrTimes? = null): Int {
        // Lines are found at 960 px: four turned copies of a 4096 px page would be ~190 MB.
        val scale = min(1f, 2048f / max(page.width, page.height))
        val base = if (scale < 1f) Bitmap.createScaledBitmap(page, (page.width * scale).roundToInt(), (page.height * scale).roundToInt(), true) else page
        val turned = HashMap<Int, Bitmap>()
        fun at(t: Int): Bitmap = turned.getOrPut(t) {
            if (t == 0) base else Bitmap.createBitmap(base, 0, 0, base.width, base.height, Matrix().apply { postRotate(90f * t) }, true)
        }
        try { return Upright.turns(
            boxesAt = { t -> step(urgent, times, false, stop) { detect(at(t)) } },
            confidence = { t, boxes, flipped ->
                val img = at(if (flipped) (t + 2) % 4 else t)
                // The same lines on the page turned half round: the boxes mirror through the centre.
                val lines = if (!flipped) boxes else boxes.map {
                    Box(img.width - it.right, img.height - it.bottom, img.width - it.left, img.height - it.top)
                }
                lines.map { line -> step(urgent, times, true, stop) { recognizeLine(img, line) }.confidence }.average().toFloat()
            },
        ) } finally { turned.values.forEach { if (it !== page) it.recycle() }; if (base !== page) base.recycle() }
    }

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
        // Top to bottom only: the reading order needs the text too (see recognize and ReadingOrder).
        return boxes.sortedWith(compareBy<Box>({ it.top }, { it.left }))
    }

    private fun push(idx: Int, prob: FloatArray, labels: IntArray, label: Int, stack: IntArray, sp: Int): Int? {
        if (prob[idx] <= 0.3f || labels[idx] != 0) return null
        labels[idx] = label
        stack[sp] = idx
        return sp + 1
    }

    // ---- Recognition (CTC)

    /** A line's text and the reader's mean confidence in its letters (0 when it saw none). */
    private class Read(val text: String, val confidence: Float)

    private fun recognizeLine(page: Bitmap, box: Box): Read {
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
                var confSum = 0f
                var confCount = 0
                for (s in 0 until steps) {
                    var best = 0
                    var bestP = -1f
                    val off = s * classes
                    for (c in 0 until classes) {
                        val v = probs[off + c]
                        if (v > bestP) { bestP = v; best = c }
                    }
                    if (best != 0) { confSum += bestP; confCount++ }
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
                val confidence = if (confCount == 0) 0f else confSum / confCount
                return Read(if (ARABIC.containsMatchIn(text)) visualToLogical(text) else text, confidence)
            }
        }
    }

    companion object {
        private val NEVER: () -> Boolean = { false }
        private val ARABIC = Regex("[\\u0600-\\u06FF]")
        private val LTR_RUN = Regex("[a-zA-Z0-9\\u0660-\\u0669\\u066B\\u066C\\u06F0-\\u06F9 :*./%+-]")
        /** Brackets face the other way once the line is turned around. */
        private val MIRROR = mapOf('(' to ')', ')' to '(', '[' to ']', ']' to '[', '{' to '}', '}' to '{', '<' to '>', '>' to '<', '«' to '»', '»' to '«')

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
                    parts += (MIRROR[c] ?: c).toString()
                } else cur.append(c)
            }
            if (cur.isNotEmpty()) parts += cur.toString()
            // Spaces at either end of a kept run sit between words: they swap ends with the run.
            return parts.asReversed().joinToString("") { p ->
                if (p.length < 2 || p.isBlank()) p
                else " ".repeat(p.length - p.trimEnd().length) + p.trim() + " ".repeat(p.length - p.trimStart().length)
            }
        }

        @Volatile private var instance: OcrEngine? = null
        fun get(context: Context): OcrEngine = instance ?: synchronized(this) {
            instance ?: OcrEngine(context.applicationContext).also { instance = it }
        }
    }
}
