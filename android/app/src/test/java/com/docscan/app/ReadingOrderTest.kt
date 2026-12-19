package com.docscan.app

import com.docscan.app.ocr.OcrLine
import com.docscan.app.ocr.ReadingOrder
import org.junit.Assert.assertEquals
import org.junit.Test

/** Words on one visual row are read in the row's own direction, and a row is never split in two. */
class ReadingOrderTest {
    private fun line(text: String, x: Float, y: Float, w: Float = 0.2f, h: Float = 0.02f) = OcrLine(text, x, y, w, h)

    private fun texts(lines: List<OcrLine>) = ReadingOrder.sort(lines).map { it.text }

    @Test fun englishRowReadsLeftToRight() {
        val lines = listOf(line("world", 0.5f, 0.1f), line("Hello", 0.1f, 0.1f))
        assertEquals(listOf("Hello", "world"), texts(lines))
    }

    @Test fun arabicRowReadsRightToLeft() {
        // "الاسم:" sits on the right, the name to its left: the label comes first.
        val lines = listOf(line("محمد علي", 0.2f, 0.1f), line("الاسم:", 0.7f, 0.1f))
        assertEquals(listOf("الاسم:", "محمد علي"), texts(lines))
    }

    @Test fun boxesOfSlightlyDifferentHeightsAreOneRow() {
        // The old reader cut the page into bands of 1/60 by the top edge: 0.0995 and 0.1005 fell in two
        // bands, so "world" (just above the cut) came before "Hello".
        val lines = listOf(
            line("Hello", 0.1f, 0.1005f, h = 0.020f),
            line("world", 0.5f, 0.0995f, h = 0.026f),
            line("again", 0.8f, 0.1010f, h = 0.018f),
        )
        assertEquals(1, ReadingOrder.rows(lines).size)
        assertEquals(listOf("Hello", "world", "again"), texts(lines))
    }

    @Test fun arabicBoxesOfDifferentHeightsAreOneRowReadRightToLeft() {
        val lines = listOf(
            line("الفاتورة", 0.55f, 0.2010f, h = 0.022f),
            line("رقم", 0.80f, 0.1990f, h = 0.030f),
            line("1024", 0.25f, 0.2030f, h = 0.018f),
        )
        assertEquals(1, ReadingOrder.rows(lines).size)
        assertEquals(listOf("رقم", "الفاتورة", "1024"), texts(lines))
    }

    @Test fun rowsGoTopToBottomEachInItsOwnDirection() {
        val lines = listOf(
            line("two", 0.5f, 0.30f), line("one", 0.1f, 0.30f), // English row, lower
            line("أولا", 0.7f, 0.10f), line("ثانيا", 0.3f, 0.10f), // Arabic row, higher
        )
        assertEquals(listOf("أولا", "ثانيا", "one", "two"), texts(lines))
    }

    @Test fun aRowOfNumbersFollowsThePage() {
        val lines = listOf(
            line("الاسم", 0.7f, 0.10f), line("العنوان", 0.3f, 0.10f),
            line("200", 0.3f, 0.20f), line("100", 0.7f, 0.20f),
        )
        assertEquals(listOf("الاسم", "العنوان", "100", "200"), texts(lines))
    }

    @Test fun separateLinesAreNotMerged() {
        val lines = listOf(line("second", 0.1f, 0.13f), line("first", 0.5f, 0.10f))
        assertEquals(2, ReadingOrder.rows(lines).size)
        assertEquals(listOf("first", "second"), texts(lines))
    }

    @Test fun aTallHeadingDoesNotJoinTwoRows() {
        // A large word beside two small lines: it may join the first, but must not pull the second up.
        val lines = listOf(
            line("top", 0.1f, 0.100f, h = 0.020f),
            line("BIG", 0.6f, 0.090f, h = 0.050f),
            line("below", 0.1f, 0.130f, h = 0.020f),
        )
        val rows = ReadingOrder.rows(lines).map { r -> r.map { it.text } }
        assertEquals(listOf("below"), rows.last())
    }

    @Test fun nothingInNothingOut() {
        assertEquals(emptyList<OcrLine>(), ReadingOrder.sort(emptyList()))
    }
}
