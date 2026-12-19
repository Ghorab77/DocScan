package com.docscan.app.export

import com.docscan.app.ocr.OcrLine
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import java.text.Bidi

/**
 * The order letters are drawn in the PDF's hidden text layer.
 *
 * A PDF holds glyphs where they sit on the page, from left to right. Readers (Acrobat, pdf.js,
 * PDFBox, Chrome) copy text by taking the glyphs in that visual order and running the Unicode bidi
 * algorithm over them, which turns Arabic runs back round. The recognized text is stored in logical
 * (reading) order, so drawing it as it is put the first Arabic letter at the left and copying gave
 * every Arabic word backwards. Lines with Arabic are therefore drawn in visual order: the line is a
 * right-to-left paragraph, runs are laid out right to left, letters in right-to-left runs are
 * reversed (brackets mirrored), and Latin words and numbers keep their own order.
 */
internal object PdfTextOrder {
    private val RTL = Regex("[\\u0590-\\u08FF\\uFB1D-\\uFDFF\\uFE70-\\uFEFF]")
    /** Brackets face the other way when a right-to-left run is turned round. */
    private val MIRROR = mapOf(
        '(' to ')', ')' to '(', '[' to ']', ']' to '[', '{' to '}', '}' to '{',
        '<' to '>', '>' to '<', '«' to '»', '»' to '«',
    )

    fun isRtl(text: String): Boolean = RTL.containsMatchIn(text)

    /** [text] (logical order) as it lies on the page from left to right. Text without Arabic is unchanged. */
    fun visual(text: String): String {
        if (text.isEmpty() || !isRtl(text)) return text
        // The OCR reads a line with Arabic as a right-to-left line (see OcrEngine.visualToLogical): same here.
        val bidi = Bidi(text, Bidi.DIRECTION_RIGHT_TO_LEFT)
        val count = bidi.getRunCount()
        val levels = ByteArray(count) { bidi.getRunLevel(it).toByte() }
        val order = Array<Any>(count) { it }
        Bidi.reorderVisually(levels, 0, order, 0, count)
        val out = StringBuilder(text.length)
        for (o in order) {
            val i = o as Int
            val run = text.substring(bidi.getRunStart(i), bidi.getRunLimit(i))
            if (bidi.getRunLevel(i) % 2 == 1) out.append(reversed(run)) else out.append(run)
        }
        return out.toString()
    }

    /** [run] backwards by whole characters (a surrogate pair stays a pair), brackets mirrored. */
    private fun reversed(run: String): String {
        val out = StringBuilder(run.length)
        var i = run.length
        while (i > 0) {
            val cp = run.codePointBefore(i)
            i -= Character.charCount(cp)
            if (cp < 0x10000) out.append(MIRROR[cp.toChar()] ?: cp.toChar()) else out.appendCodePoint(cp)
        }
        return out.toString()
    }
}

/**
 * Draws [line] as invisible, selectable text over its place on a page picture of [pw] x [ph] points,
 * stretched to the width of its box. Arabic letters use [arabic], the rest [latin].
 */
internal fun drawTextLayer(cs: PDPageContentStream, line: OcrLine, pw: Float, ph: Float, arabic: PDFont, latin: PDFont) {
    val runs = splitByFont(PdfTextOrder.visual(line.text), arabic, latin)
    if (runs.isEmpty()) return
    val size = (line.h * ph * 0.8f).coerceIn(2f, 200f)
    val natural = runs.sumOf { (font, s) -> (font.getStringWidth(s) / 1000f * size).toDouble() }.toFloat()
    if (natural <= 0f) return
    val boxW = line.w * pw
    val x = line.x * pw
    val baseline = ph - (line.y + line.h) * ph + line.h * ph * 0.2f
    cs.beginText()
    cs.setRenderingMode(RenderingMode.NEITHER)
    cs.setTextMatrix(Matrix(boxW / natural, 0f, 0f, 1f, x, baseline))
    for ((font, s) in runs) {
        cs.setFont(font, size)
        cs.showText(s)
    }
    cs.endText()
}

/** [text] cut into runs that one font can draw, in the same order; letters neither font has are left out. */
internal fun splitByFont(text: String, arabic: PDFont, latin: PDFont): List<Pair<PDFont, String>> {
    val runs = ArrayList<Pair<PDFont, String>>()
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val ch = String(Character.toChars(cp))
        i += Character.charCount(cp)
        val font = when {
            canEncode(arabic, ch) && (Character.UnicodeBlock.of(cp) == Character.UnicodeBlock.ARABIC || !canEncode(latin, ch)) -> arabic
            canEncode(latin, ch) -> latin
            else -> continue
        }
        if (runs.isNotEmpty() && runs.last().first === font) {
            runs[runs.size - 1] = font to (runs.last().second + ch)
        } else runs += font to ch
    }
    return runs
}

private fun canEncode(font: PDFont, s: String): Boolean = try {
    font.encode(s); true
} catch (_: Exception) {
    false
}
