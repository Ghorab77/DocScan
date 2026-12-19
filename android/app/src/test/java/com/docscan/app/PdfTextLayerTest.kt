package com.docscan.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.export.PdfTextOrder
import com.docscan.app.export.drawTextLayer
import com.docscan.app.ocr.OcrLine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.text.Bidi

/**
 * The hidden text layer of an exported PDF: copying Arabic out of it must give the words in reading
 * order. Readers take the glyphs left to right and run the bidi algorithm over them, so the layer is
 * drawn in visual order.
 */
@RunWith(RobolectricTestRunner::class)
class PdfTextLayerTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val arabic = "مرحبا بالعالم"
    private val invoice = "رقم الفاتورة INV-2024 بتاريخ 12/03/2024"
    private val amount = "المبلغ (500) جنيه"
    private val indic = "المجموع ١٢٣٤"
    private val english = "Invoice 2024 total: 1,250.00"

    /** What a PDF reader does with glyphs taken left to right (as PDFBox's text stripper does). */
    private fun readBack(visual: String): String {
        val bidi = Bidi(visual, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
        if (!bidi.isMixed && bidi.baseLevel == 0) return visual
        val count = bidi.runCount
        val levels = ByteArray(count) { bidi.getRunLevel(it).toByte() }
        val order = Array<Any>(count) { it }
        Bidi.reorderVisually(levels, 0, order, 0, count)
        val mirror = mapOf('(' to ')', ')' to '(', '[' to ']', ']' to '[')
        return buildString {
            for (o in order) {
                val i = o as Int
                val run = visual.substring(bidi.getRunStart(i), bidi.getRunLimit(i))
                if (bidi.getRunLevel(i) % 2 == 1) run.reversed().forEach { append(mirror[it] ?: it) } else append(run)
            }
        }
    }

    @Test fun textWithoutArabicIsLeftAlone() {
        assertEquals(english, PdfTextOrder.visual(english))
        assertEquals("", PdfTextOrder.visual(""))
    }

    @Test fun anArabicLineIsDrawnBackwards() {
        assertEquals(arabic.reversed(), PdfTextOrder.visual(arabic))
    }

    @Test fun latinWordsAndNumbersKeepTheirOrderInsideAnArabicLine() {
        val expected = "12/03/2024 " + "بتاريخ".reversed() + " INV-2024 " + "الفاتورة".reversed() + " " + "رقم".reversed()
        assertEquals(expected, PdfTextOrder.visual(invoice))
        assertEquals("١٢٣٤ " + "المجموع".reversed(), PdfTextOrder.visual(indic))
    }

    @Test fun bracketsStillFaceTheRightWay() {
        assertEquals("جنيه".reversed() + " (500) " + "المبلغ".reversed(), PdfTextOrder.visual(amount))
    }

    @Test fun aReaderGetsTheWordsBackInReadingOrder() {
        for (line in listOf(arabic, invoice, amount, indic, english)) {
            assertEquals(line, readBack(PdfTextOrder.visual(line)))
        }
        // As drawn before (logical order), a reader turned every Arabic word round.
        assertNotEquals(arabic, readBack(arabic))
    }

    @Test fun copyingFromTheExportedPdfGivesArabicInReadingOrder() {
        PDFBoxResourceLoader.init(context)
        val lines = listOf(arabic, invoice, amount, english)
        val bytes = ByteArrayOutputStream()
        PDDocument().use { pdf ->
            val ar = PDType0Font.load(pdf, context.assets.open("fonts/NotoSansArabic-Regular.ttf"))
            val latin = PDType0Font.load(pdf, context.assets.open("fonts/NotoSans-Regular.ttf"))
            val page = PDPage(PDRectangle.A4)
            pdf.addPage(page)
            val pw = PDRectangle.A4.width
            val ph = PDRectangle.A4.height
            PDPageContentStream(pdf, page).use { cs ->
                lines.forEachIndexed { i, text ->
                    drawTextLayer(cs, OcrLine(text, 0.1f, 0.1f + i * 0.1f, 0.8f, 0.03f), pw, ph, ar, latin)
                }
            }
            pdf.save(bytes)
        }
        val copied = PDDocument.load(bytes.toByteArray()).use { PDFTextStripper().getText(it) }
        val got = copied.lines().map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
        for (line in lines) assertTrue("\"$line\" not in $got", line in got)
    }
}
