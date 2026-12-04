package com.docscan.app.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A redaction box or a placed signature, normalized to the finished page (after crop and rotation). */
data class Mark(val kind: Kind, val x: Float, val y: Float, val w: Float, val h: Float, val signature: String? = null) {
    /** REDACT black box, ERASE a round white-out dab (strokes are many dabs), SIGN a placed signature. */
    enum class Kind { REDACT, ERASE, SIGN }

    /** The same box after the page turns a quarter clockwise. */
    fun rotatedClockwise() = copy(x = 1f - y - h, y = x, w = h, h = w)

    companion object {
        fun listToJson(list: List<Mark>): String? = if (list.isEmpty()) null else JSONArray().apply {
            list.forEach {
                put(JSONObject().put("k", it.kind.name).put("x", it.x).put("y", it.y).put("w", it.w).put("h", it.h)
                    .apply { if (it.signature != null) put("s", it.signature) })
            }
        }.toString()

        fun listFromJson(s: String?): List<Mark> = runCatching {
            if (s.isNullOrEmpty()) return emptyList()
            val a = JSONArray(s)
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                Mark(Kind.valueOf(o.getString("k")), o.getDouble("x").toFloat(), o.getDouble("y").toFloat(),
                    o.getDouble("w").toFloat(), o.getDouble("h").toFloat(), o.optString("s").ifEmpty { null })
            }
        }.getOrDefault(emptyList())
    }
}

object Composer {

    /** Draws redactions (solid black) and signatures onto the page. */
    fun applyMarks(page: Bitmap, marks: List<Mark>, store: PageStore): Bitmap {
        if (marks.isEmpty()) return page
        val out = if (page.isMutable) page else page.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val black = Paint().apply { color = Color.BLACK }
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for (m in marks) {
            val r = RectF(m.x * out.width, m.y * out.height, (m.x + m.w) * out.width, (m.y + m.h) * out.height)
            when (m.kind) {
                Mark.Kind.REDACT -> canvas.drawRect(r, black)
                Mark.Kind.ERASE -> canvas.drawOval(r, white)
                Mark.Kind.SIGN -> {
                    val sig = m.signature?.let { BitmapFactory.decodeFile(store.signature(it).path) } ?: continue
                    canvas.drawBitmap(sig, null, r, paint)
                }
            }
        }
        return out
    }

    /**
     * Collage: up to 12 pages on one A4 sheet (300 dpi), in a grid, each scaled to fit its cell.
     * 1 page fills the sheet, 2 stack, 3-4 make 2x2, 5-6 make 2x3, more make 3 columns.
     */
    fun collage(pages: List<Bitmap>): Bitmap {
        val pw = 2480; val ph = 3508
        val out = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val list = pages.take(12)
        if (list.isEmpty()) return out
        val cols = when (list.size) { 1, 2 -> 1; in 3..6 -> 2; else -> 3 }
        val rows = (list.size + cols - 1) / cols
        val margin = 90f; val gap = 60f
        val cw = (pw - 2 * margin - (cols - 1) * gap) / cols
        val ch = (ph - 2 * margin - (rows - 1) * gap) / rows
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        list.forEachIndexed { i, b ->
            val cx = margin + (i % cols) * (cw + gap)
            val cy = margin + (i / cols) * (ch + gap)
            val s = min(cw / b.width, ch / b.height)
            val w = b.width * s; val h = b.height * s
            val l = cx + (cw - w) / 2; val t = cy + (ch - h) / 2
            canvas.drawBitmap(b, null, RectF(l, t, l + w, t + h), paint)
        }
        return out
    }

    /** ID card mode: front above back, real size on an A4 page at 300 dpi, ready to print as a copy. */
    fun idCardPage(front: Bitmap, back: Bitmap?): Bitmap {
        val pw = 2480; val ph = 3508
        val out = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val cardW = (85.6f / 210f * pw)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun place(card: Bitmap, centerY: Float) {
            // Keep cards landscape.
            val img = if (card.height > card.width) ImageProcessor.rotate(card, 90f) else card
            val h = cardW * img.height / img.width
            val left = (pw - cardW) / 2f
            canvas.drawBitmap(img, null, RectF(left, centerY - h / 2, left + cardW, centerY + h / 2), paint)
        }
        place(front, ph * 0.27f)
        if (back != null) place(back, ph * 0.62f)
        return out
    }

    /**
     * Long page mode: joins shots top to bottom. Where a shot overlaps the previous one,
     * the overlap is found by comparing the rows and drawn once.
     */
    fun stitch(shots: List<Bitmap>, width: Int = 1240, maxHeight: Int = 9000): Bitmap {
        val scaled = shots.map { Bitmap.createScaledBitmap(it, width, max(1, (it.height * width.toFloat() / it.width).roundToInt()), true) }
        val offsets = ArrayList<Int>() // rows of each shot to skip (overlap with the previous)
        offsets += 0
        for (i in 1 until scaled.size) offsets += overlap(scaled[i - 1], scaled[i])
        val total = min(maxHeight, scaled.indices.sumOf { scaled[it].height - offsets[it] })
        val out = Bitmap.createBitmap(width, total, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        var y = 0
        for (i in scaled.indices) {
            val b = scaled[i]
            val skip = offsets[i]
            val part = Bitmap.createBitmap(b, 0, skip, b.width, b.height - skip)
            canvas.drawBitmap(part, 0f, y.toFloat(), null)
            y += part.height
            if (y >= total) break
        }
        return out
    }

    /** Number of rows at the top of [b] that repeat the bottom of [a]; 0 when no good match. */
    private fun overlap(a: Bitmap, b: Bitmap): Int {
        val sw = 64
        fun gray(bm: Bitmap): Pair<IntArray, Int> {
            val sh = max(1, bm.height * sw / bm.width)
            val s = Bitmap.createScaledBitmap(bm, sw, sh, true)
            val px = IntArray(sw * sh).also { s.getPixels(it, 0, sw, 0, 0, sw, sh) }
            return IntArray(px.size) { (px[it] shr 16 and 0xFF) * 3 + (px[it] shr 8 and 0xFF) * 4 + (px[it] and 0xFF) shr 3 } to sh
        }
        val (ga, ha) = gray(a)
        val (gb, hb) = gray(b)
        var bestO = 0; var bestScore = Float.MAX_VALUE
        val minO = max(4, hb / 10); val maxO = min(ha, hb) * 7 / 10
        for (o in minO..maxO) {
            var sum = 0L
            for (r in 0 until o) {
                val ra = (ha - o + r) * sw; val rb = r * sw
                for (x in 0 until sw) sum += abs(ga[ra + x] - gb[rb + x])
            }
            val score = sum.toFloat() / (o * sw)
            if (score < bestScore) { bestScore = score; bestO = o }
        }
        // A mean difference above ~14 grey levels means the shots do not really overlap.
        return if (bestScore < 14f) bestO * b.height / hb else 0
    }
}
