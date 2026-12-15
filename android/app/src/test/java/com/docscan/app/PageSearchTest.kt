package com.docscan.app

import com.docscan.app.image.PageSearch
import com.docscan.app.image.Quad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Test

/** Mapping corners found on a turned copy of a camera frame back onto the frame. */
class PageSearchTest {
    @Test fun cornersAreNamedByWhereTheyAreOnTheScreen() {
        val tl = floatArrayOf(0.2f, 0.1f); val tr = floatArrayOf(0.8f, 0.15f)
        val br = floatArrayOf(0.85f, 0.9f); val bl = floatArrayOf(0.15f, 0.85f)
        val shuffled = br + tl + bl + tr
        assertArrayEquals(tl + tr + br + bl, PageSearch.order(shuffled, 480, 640), 1e-6f)
    }

    @Test fun aQuarterTurnIsUndone() {
        // A 480 x 640 frame turned clockwise is 640 x 480: the frame's top-left lands at the copy's top-right.
        val onCopy = floatArrayOf(1f, 0f, 1f, 1f, 0f, 1f, 0f, 0f)
        val back = PageSearch.unturn(onCopy, 90, 640, 480, 480, 640)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f), back, 1e-4f)
    }

    @Test fun aTiltIsUndone() {
        // The centre stays the centre whatever the turn.
        val back = PageSearch.unturn(FloatArray(8) { 0.5f }, 30, 736, 794, 480, 640)
        assertArrayEquals(FloatArray(8) { 0.5f }, back, 1e-4f)
    }

    @Test fun theSameOutlineIsNotMovedWhateverCornerComesFirst() {
        val a = Quad(floatArrayOf(0.5f, 0.1f, 0.9f, 0.5f, 0.5f, 0.9f, 0.1f, 0.5f))
        // Same diamond, listed starting from the left corner, and a hair off.
        val b = Quad(floatArrayOf(0.1f, 0.51f, 0.5f, 0.1f, 0.9f, 0.5f, 0.5f, 0.9f))
        assertEquals(0.01f, PageSearch.drift(a, b), 1e-4f)
        assertEquals(0f, PageSearch.drift(a, a), 0f)
    }

    @Test fun aRealMoveIsStillSeen() {
        val a = Quad(floatArrayOf(0.1f, 0.1f, 0.9f, 0.1f, 0.9f, 0.9f, 0.1f, 0.9f))
        val b = Quad(floatArrayOf(0.2f, 0.1f, 0.9f, 0.1f, 0.9f, 0.9f, 0.1f, 0.9f))
        assertTrue(PageSearch.drift(a, b) >= 0.1f - 1e-4f)
    }
}
