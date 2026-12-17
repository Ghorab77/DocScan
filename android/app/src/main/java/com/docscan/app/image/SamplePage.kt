package com.docscan.app.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.docscan.app.R

/**
 * A made-up receipt, drawn by the app: the pictures of the welcome slides, and the page to try the
 * scanner on when there is no paper at hand.
 */
object SamplePage {
    const val WIDTH = 840
    const val HEIGHT = 1140

    /** Where the paper lies on [photo]. */
    val QUAD = Quad(floatArrayOf(0.215f, 0.165f, 0.835f, 0.215f, 0.785f, 0.845f, 0.125f, 0.785f))

    private class Words(
        val shop: String, val kind: String, val items: List<Pair<String, String>>, val total: String, val sum: String, val paid: String,
        val contract: String, val passport: String,
    )

    private val english = Words(
        "GREEN VALLEY", "Sample receipt",
        listOf("Notebook A5" to "6.00", "Blue pens" to "4.50", "Printer paper" to "15.75", "Desk lamp" to "22.00", "Folder, red" to "7.20"),
        "TOTAL", "55.45", "PAID", "Rental contract", "PASSPORT",
    )
    private val arabic = Words(
        "الوادي الأخضر", "إيصال نموذجي",
        listOf("دفتر A5" to "٦٫٠٠", "أقلام زرقاء" to "٤٫٥٠", "ورق طباعة" to "١٥٫٧٥", "مصباح مكتب" to "٢٢٫٠٠", "ملف أحمر" to "٧٫٢٠"),
        "الإجمالي", "٥٥٫٤٥", "مدفوع", "عقد الإيجار", "جواز سفر",
    )

    private fun isArabic(context: Context) = context.resources.configuration.locales[0].language == "ar"
    private fun words(context: Context) = if (isArabic(context)) arabic else english

    /** What the search slide looks for: a line of the receipt, highlighted on the page. */
    fun searched(context: Context): String = words(context).items[3].first

    enum class Kind { RECEIPT, CONTRACT, PASSPORT }

    /** One clean page. [marked]: the searched line is highlighted. */
    fun page(context: Context, kind: Kind = Kind.RECEIPT, marked: Boolean = false): Bitmap {
        val rtl = isArabic(context)
        val w = words(context)
        fun face(id: Int): Typeface = runCatching { ResourcesCompat.getFont(context, id) }.getOrNull() ?: Typeface.DEFAULT
        val plain = face(if (rtl) R.font.cairo_medium else R.font.inter_regular)
        val bold = face(if (rtl) R.font.cairo_bold else R.font.inter_bold)
        val out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(if (kind == Kind.PASSPORT) 0xFFE3EEE9.toInt() else Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        val edge = 66f
        val ink = 0xFF16191B.toInt()
        /** [near]: at the side where reading starts. */
        fun text(s: String, y: Float, size: Float, type: Typeface, near: Boolean = true, color: Int = ink) {
            p.typeface = type; p.textSize = size; p.color = color
            p.textAlign = if (near != rtl) Paint.Align.LEFT else Paint.Align.RIGHT
            c.drawText(s, if (near != rtl) edge else WIDTH - edge, y, p)
        }
        fun rule(y: Float) { p.color = 0xFF222222.toInt(); c.drawRect(edge, y, WIDTH - edge, y + 6f, p) }
        fun bar(y: Float, share: Float, from: Float = edge) {
            p.color = 0xFFB9C1C7.toInt()
            val length = (WIDTH - edge - from) * share
            if (rtl) c.drawRoundRect(WIDTH - from - length, y, WIDTH - from, y + 21f, 6f, 6f, p) else c.drawRoundRect(from, y, from + length, y + 21f, 6f, 6f, p)
        }
        when (kind) {
            Kind.RECEIPT -> {
                text(w.shop, 140f, 64f, bold)
                text(w.kind, 200f, 38f, plain)
                rule(236f)
                w.items.forEachIndexed { i, (name, price) ->
                    val y = 312f + i * 68f
                    if (marked && i == 3) { p.color = 0xFFFFE08A.toInt(); c.drawRoundRect(edge - 20f, y - 48f, WIDTH - edge + 20f, y + 18f, 10f, 10f, p) }
                    text(name, y, 40f, plain); text(price, y, 40f, plain, near = false)
                }
                rule(630f)
                text(w.total, 716f, 54f, bold); text(w.sum, 716f, 54f, bold, near = false)
                // The stamp, at the far side.
                val red = 0xFFB3213B.toInt()
                p.typeface = bold; p.textSize = 58f
                val wide = p.measureText(w.paid) + 88f
                val left = if (rtl) edge else WIDTH - edge - wide
                p.color = red; p.style = Paint.Style.STROKE; p.strokeWidth = 9f
                c.drawRect(left, 800f, left + wide, 912f, p)
                p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER
                c.drawText(w.paid, left + wide / 2, 877f, p)
            }
            Kind.CONTRACT -> {
                text(w.contract, 140f, 78f, bold)
                listOf(0.96f, 1f, 0.88f, 1f, 0.62f, 0f, 1f, 0.92f, 0.97f, 0.7f, 0f, 0.4f).forEachIndexed { i, s -> if (s > 0f) bar(230f + i * 56f, s) }
            }
            Kind.PASSPORT -> {
                text(w.passport, 140f, 78f, bold)
                p.color = 0xFFAEBBC4.toInt()
                if (rtl) c.drawRoundRect(WIDTH - edge - 264f, 220f, WIDTH - edge, 544f, 12f, 12f, p) else c.drawRoundRect(edge, 220f, edge + 264f, 544f, 12f, 12f, p)
                listOf(0.7f, 1f, 0.6f, 0.9f, 0.5f).forEachIndexed { i, s -> bar(250f + i * 58f, s, from = edge + 320f) }
                bar(640f, 1f); bar(696f, 1f)
            }
        }
        return out
    }

    /** The receipt lying on a desk, a little turned and unevenly lit, as a phone would photograph it. */
    fun photo(context: Context, width: Int = 1800, height: Int = 2400): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val w = width.toFloat(); val h = height.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = RadialGradient(w * 0.3f, h * 0.1f, h, intArrayOf(0xFF56636B.toInt(), 0xFF37434B.toInt(), 0xFF27323A.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        val pts = FloatArray(8) { QUAD.c[it] * if (it % 2 == 0) w else h }
        val sheet = Path().apply { moveTo(pts[0], pts[1]); lineTo(pts[2], pts[3]); lineTo(pts[4], pts[5]); lineTo(pts[6], pts[7]); close() }
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt(); maskFilter = BlurMaskFilter(w * 0.03f, BlurMaskFilter.Blur.NORMAL) }
        c.save(); c.translate(w * 0.012f, h * 0.014f); c.drawPath(sheet, shadow); c.restore()
        val page = page(context)
        val m = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, WIDTH.toFloat(), 0f, WIDTH.toFloat(), HEIGHT.toFloat(), 0f, HEIGHT.toFloat()), 0, pts, 0, 4) }
        c.drawBitmap(page, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        page.recycle()
        // Warm paper, darker away from the lamp: what the app then cleans.
        p.shader = LinearGradient(w * 0.2f, h * 0.15f, w * 0.85f, h * 0.9f, 0x14A08040, 0x5A3A3020, Shader.TileMode.CLAMP)
        c.drawPath(sheet, p)
        return out
    }
}
