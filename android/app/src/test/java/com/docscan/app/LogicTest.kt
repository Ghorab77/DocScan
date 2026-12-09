package com.docscan.app

import com.docscan.app.data.PageEntity
import com.docscan.app.data.ScanFilter
import com.docscan.app.data.Tags
import com.docscan.app.image.Geometry
import com.docscan.app.image.Mark
import com.docscan.app.image.Quad
import com.docscan.app.ui.typeStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs

/** Plain logic: tags, markup and crop JSON, page edge finding, type scale. Runs on GitHub, no device. */
@RunWith(RobolectricTestRunner::class) // org.json and Bitmap come from Android
class LogicTest {

    @Test fun tagsAreTrimmedDeduplicatedAndJoined() {
        assertEquals(listOf("receipts", "ids"), Tags.parse(" receipts\n\nids\nreceipts "))
        assertEquals("receipts\nids", Tags.join(listOf("receipts", " ", "ids", "receipts")))
        assertEquals(emptyList<String>(), Tags.parse(""))
    }

    @Test fun marksSurviveJsonAndRotation() {
        val marks = listOf(
            Mark(Mark.Kind.REDACT, 0.1f, 0.2f, 0.3f, 0.1f),
            Mark(Mark.Kind.SIGN, 0.5f, 0.6f, 0.2f, 0.1f, signature = "sig-1"),
        )
        assertEquals(marks, Mark.listFromJson(Mark.listToJson(marks)))
        assertNull(Mark.listToJson(emptyList()))
        assertEquals(emptyList<Mark>(), Mark.listFromJson("not json"))
        // Four quarter turns bring a box back where it was.
        var m = marks[0]
        repeat(4) { m = m.rotatedClockwise() }
        assertEquals(marks[0].x, m.x, 1e-5f); assertEquals(marks[0].y, m.y, 1e-5f)
        assertEquals(marks[0].w, m.w, 1e-5f); assertEquals(marks[0].h, m.h, 1e-5f)
    }

    @Test fun quadSurvivesJsonAndSplitsInTwo() {
        val q = Quad(floatArrayOf(10f, 10f, 90f, 12f, 88f, 95f, 8f, 92f))
        val back = Quad.fromJson(q.toJson())!!
        assertTrue(q.c.contentEquals(back.c))
        assertNull(back.m)
        assertNull(Quad.fromJson(null)); assertNull(Quad.fromJson("[1,2"))
        val (left, right) = Quad.FULL.splitVertical()
        assertEquals(0.5f, left.c[2], 1e-5f)   // left half ends at the middle
        assertEquals(0.5f, right.c[0], 1e-5f)  // right half starts there
    }

    @Test fun findsTheEdgesOfAWhitePageOnADarkDesk() {
        val w = 200; val h = 260
        val luma = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            if (x in 40..160 && y in 30..230) 230 else 40
        }
        val quad = Geometry.detectLuma(luma, w, h)
        assertNotNull("No page found", quad)
        // Corners TL, TR, BR, BL (0..1 of the image) within a few pixels of the page.
        val want = floatArrayOf(40f, 30f, 160f, 30f, 160f, 230f, 40f, 230f)
        for (i in 0 until 8) {
            val got = quad!!.c[i] * (if (i % 2 == 0) w else h)
            assertTrue("corner value $i: got $got, want ${want[i]}", abs(got - want[i]) < 8f)
        }
    }

    @Test fun unknownFilterFallsBackToOriginal() {
        assertEquals(ScanFilter.BW, PageEntity("p", 1, 0, filter = "BW").scanFilter)
        assertEquals(ScanFilter.ORIGINAL, PageEntity("p", 1, 0, filter = "SEPIA").scanFilter)
    }

    @Test fun textSizesSnapToTheTypeScale() {
        assertEquals(12, typeStep(11)); assertEquals(14, typeStep(13)); assertEquals(16, typeStep(15))
        assertEquals(19, typeStep(18)); assertEquals(22, typeStep(22)); assertEquals(42, typeStep(60))
        assertEquals(8, typeStep(8)) // tiny captions are left alone
    }
}
