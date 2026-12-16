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
     * Long page mode: joins shots top to bottom. Where a shot overlaps the previous one, the
     * overlap is found by comparing the rows and drawn once. The match also allows a small
     * sideways shift (a shot taken a little to one side), and the shot is placed with that shift
     * so the two line up.
     */
    fun stitch(shots: List<Bitmap>, width: Int = 1240): Bitmap = lay(shots, width).let { it.draw(0, it.height) }

    /**
     * [stitch], handed out in pages of at most [maxHeight] rows so a very long page still fits in memory and
     * nothing is cut off. It is divided between lines of writing, where a row near the end of a page is emptiest.
     */
    suspend fun stitchPages(shots: List<Bitmap>, width: Int = 1240, maxHeight: Int = 9000, onPage: suspend (Bitmap) -> Unit) {
        val strip = lay(shots, width)
        var from = 0
        while (from < strip.height) {
            val left = strip.height - from
            val pages = (left + maxHeight - 1) / maxHeight
            val rows = (left + pages - 1) / pages
            val page = strip.draw(from, rows)
            val cut = if (pages == 1) rows else emptiestRow(page)
            onPage(if (cut < rows) Bitmap.createBitmap(page, 0, 0, width, cut) else page)
            from += cut
        }
    }

    /** Shots placed under one another: the first [skips] rows of each repeat the one above. */
    private class Strip(val shots: List<Bitmap>, val skips: IntArray, val xs: IntArray, val ys: IntArray, val width: Int, val height: Int) {
        /** [rows] rows of the joined page, starting at row [from]. */
        fun draw(from: Int, rows: Int): Bitmap {
            val out = Bitmap.createBitmap(width, max(1, rows), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawColor(Color.WHITE)
            shots.forEachIndexed { i, b ->
                val top = ys[i] - from
                val tall = b.height - skips[i]
                if (tall <= 0 || top >= rows || top + tall <= 0) return@forEachIndexed
                canvas.drawBitmap(
                    b, android.graphics.Rect(0, skips[i], b.width, b.height),
                    android.graphics.Rect(xs[i], top, xs[i] + b.width, top + tall), null,
                )
            }
            return out
        }
    }

    private fun lay(shots: List<Bitmap>, width: Int): Strip {
        val scaled = shots.map { Bitmap.createScaledBitmap(it, width, max(1, (it.height * width.toFloat() / it.width).roundToInt()), true) }
        val skips = IntArray(scaled.size); val xs = IntArray(scaled.size); val ys = IntArray(scaled.size)
        var x = 0
        var y = 0
        for (i in scaled.indices) {
            if (i > 0) overlap(scaled[i - 1], scaled[i]).let { skips[i] = it.rows; x += it.shift }
            xs[i] = x; ys[i] = y
            y += scaled[i].height - skips[i]
        }
        return Strip(scaled, skips, xs, ys, width, y)
    }

    /** The row with the least drawn on it (and around it) in the last twelfth of [page]. */
    private fun emptiestRow(page: Bitmap): Int {
        val first = page.height - max(1, page.height / 12)
        val rows = page.height - first
        val px = IntArray(page.width)
        val ink = LongArray(rows) { r ->
            page.getPixels(px, 0, page.width, 0, first + r, page.width, 1)
            var sum = 0L
            for (i in 1 until px.size) sum += kotlin.math.abs((px[i] shr 8 and 0xFF) - (px[i - 1] shr 8 and 0xFF))
            sum
        }
        val best = (0 until rows).minByOrNull { r -> (max(0, r - 4)..min(rows - 1, r + 4)).sumOf { ink[it] } } ?: 0
        return max(1, first + best)
    }

    /** [rows] at the top of the next shot repeat the previous one, whose content sits [shift] px further right. */
    internal data class Overlap(val rows: Int, val shift: Int)

    /** Largest sideways shift searched, as a share of the width. */
    private const val MAX_SHIFT = 0.08f

    private class Gray(val px: IntArray, val w: Int, val h: Int)

    private fun gray(bm: Bitmap, sw: Int): Gray {
        val sh = max(1, bm.height * sw / bm.width)
        val s = Bitmap.createScaledBitmap(bm, sw, sh, true)
        val px = IntArray(sw * sh).also { s.getPixels(it, 0, sw, 0, 0, sw, sh) }
        return Gray(IntArray(px.size) { (px[it] shr 16 and 0xFF) * 3 + (px[it] shr 8 and 0xFF) * 4 + (px[it] and 0xFF) shr 3 }, sw, sh)
    }

    /** 3 x 3 box blur. */
    private fun blur3(g: Gray): Gray {
        val out = IntArray(g.px.size)
        for (y in 0 until g.h) for (x in 0 until g.w) {
            var s = 0; var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until g.w && yy in 0 until g.h) { s += g.px[yy * g.w + xx]; n++ }
            }
            out[y * g.w + x] = s / n
        }
        return Gray(out, g.w, g.h)
    }

    /**
     * Mean grey difference when the top [o] rows of [b] sit on the bottom of [a], with b's pixel x
     * showing a's pixel x + [dx]. Only the columns both shots cover count; [step] skips rows.
     */
    private fun diff(a: Gray, b: Gray, o: Int, dx: Int, step: Int = 1): Float {
        val x0 = max(0, -dx); val x1 = min(b.w, a.w - dx)
        if (x1 - x0 < b.w / 2) return Float.MAX_VALUE
        var sum = 0L; var n = 0L
        var r = 0
        while (r < o) {
            val ra = (a.h - o + r) * a.w + dx; val rb = r * b.w
            for (x in x0 until x1) sum += abs(a.px[ra + x] - b.px[rb + x])
            n += x1 - x0
            r += step
        }
        return if (n == 0L) Float.MAX_VALUE else sum.toFloat() / n
    }

    /** How the top of [b] repeats the bottom of [a]; no overlap when there is no good match. */
    internal fun overlap(a: Bitmap, b: Bitmap): Overlap {
        // Coarse search on small copies, over every overlap and sideways shift.
        val cw = 128
        // Slightly blurred, so rows that fall between two small pixels still compare well.
        val ca = blur3(gray(a, cw)); val cb = blur3(gray(b, cw))
        val maxDx = (cw * MAX_SHIFT).roundToInt()
        var bestO = 0; var bestDx = 0; var bestScore = Float.MAX_VALUE
        val minO = max(4, cb.h / 10); val maxO = min(ca.h, cb.h) * 7 / 10
        if (maxO < minO) return Overlap(0, 0)
        val all = ArrayList<Float>()
        for (o in minO..maxO) for (dx in -maxDx..maxDx) {
            // A shift must earn its place: a slight bias keeps straight shots straight.
            val score = diff(ca, cb, o, dx) * (1f + 0.01f * abs(dx))
            if (score < Float.MAX_VALUE) all += score
            if (score < bestScore) { bestScore = score; bestO = o; bestDx = dx }
        }
        if (bestO == 0 || all.isEmpty()) return Overlap(0, 0)
        // A real overlap matches closely (under ~14 grey levels), or at least far better than a
        // typical placement does (fine print lands between small pixels and never matches exactly).
        all.sort()
        val typical = all[all.size / 2]
        if (bestScore >= 14f && (bestScore >= 30f || bestScore >= 0.45f * typical)) return Overlap(0, 0)
        // Finer search around the coarse match.
        val fw = min(512, b.width)
        val fa = gray(a, fw); val fb = gray(b, fw)
        val k = fw.toFloat() / cw
        val o0 = (bestO * fb.h.toFloat() / cb.h).roundToInt(); val dx0 = (bestDx * k).roundToInt()
        val reach = k.toInt() + 1
        var fineO = o0; var fineDx = dx0; var fineScore = Float.MAX_VALUE
        val fineMax = (fw * MAX_SHIFT).roundToInt()
        for (o in o0 - reach..o0 + reach) {
            if (o < 1 || o > min(fa.h, fb.h)) continue
            for (dx in dx0 - reach..dx0 + reach) {
                if (abs(dx) > fineMax) continue
                val score = diff(fa, fb, o, dx, step = 2)
                if (score < fineScore) { fineScore = score; fineO = o; fineDx = dx }
            }
        }
        return Overlap(fineO * b.height / fb.h, (fineDx * b.width.toFloat() / fw).roundToInt())
    }
}
