package com.docscan.app

import com.docscan.app.camera.AutoShutter
import com.docscan.app.image.Quad
import com.docscan.app.ui.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** When auto-capture presses the shutter, frame by frame (four a second here). */
@RunWith(RobolectricTestRunner::class)
class AutoShutterTest {
    private val here = Quad(floatArrayOf(0.15f, 0.1f, 0.85f, 0.1f, 0.85f, 0.9f, 0.15f, 0.9f))
    private val moved = Quad(FloatArray(8) { here.c[it] + if (it % 2 == 0) 0.14f else 0f })

    /** Small pictures of two different pages. */
    private val first = IntArray(432) { if (it % 2 == 0) 40 else -40 }
    private val second = IntArray(432) { if ((it / 24) % 2 == 0) 40 else -40 }

    private var time = 0L

    private fun shutter(mode: ScanMode = ScanMode.DOCUMENT) = AutoShutter(waitSharp = true, bookTurn = true).apply {
        modeChanged(mode)
        autoChanged(true)
    }

    private fun AutoShutter.see(
        page: IntArray?, quad: Quad = here, motion: Double = 0.0, mode: ScanMode = ScanMode.DOCUMENT, focused: Boolean = true,
    ): AutoShutter.Out {
        time += 250
        val q = if (page == null) null else quad
        return frame(AutoShutter.Seen(q, false, 100.0, motion, page?.let { p -> List(4) { p } }, mode, time, focused))
    }

    /** Did it fire on any of [frames] looks at a page lying still? */
    private fun AutoShutter.fires(page: IntArray, quad: Quad = here, frames: Int = 8, mode: ScanMode = ScanMode.DOCUMENT) =
        (1..frames).count { see(page, quad, mode = mode).fire } > 0

    private fun AutoShutter.shoot(page: IntArray = first, mode: ScanMode = ScanMode.DOCUMENT) {
        assertTrue("never fired", fires(page, mode = mode))
        shotTaken()
    }

    @Test fun aStillPageIsShotOnceItSettles() {
        val s = shutter()
        repeat(4) { assertFalse(s.see(first).fire) }
        assertTrue(s.see(first).fire)
    }

    /** B1: nudged, or the outline lost for a moment, it is still the same page. */
    @Test fun theSamePageIsNotShotTwice() {
        val s = shutter()
        s.shoot()
        assertFalse("shot again after moving", s.fires(first, moved))
        repeat(4) { s.see(null) }
        assertFalse("shot again after the outline was lost", s.fires(first))
        assertEquals(AutoShutter.Hint.NEXT_PAGE, s.see(first).hint)
    }

    /** B2: another sheet put where the last one lay, once the hand is gone. */
    @Test fun aSheetSwappedInPlaceIsShot() {
        val s = shutter()
        s.shoot()
        repeat(8) { assertFalse("shot while moving", s.see(second, motion = 12.0).fire) }
        assertTrue(s.fires(second))
    }

    /** B3: after Retake, Discard, a camera error or a cancelled focus. */
    @Test fun aDroppedShotCanBeTakenAgain() {
        val s = shutter()
        s.shoot()
        s.shotDropped()
        assertTrue(s.fires(first))
    }

    @Test fun aDroppedShotLeavesTheOneBeforeItRemembered() {
        val s = shutter()
        s.shoot(first)
        s.shotKept()
        s.shoot(second)
        s.shotDropped()
        assertFalse("the kept page was shot again", s.fires(first))
    }

    @Test fun retakeThenAutoShootsThePageAgain() {
        val s = shutter()
        s.autoChanged(false)
        assertFalse(s.fires(first))
        s.shotTaken() // by hand
        s.shotDropped() // Retake
        s.autoChanged(true)
        assertTrue(s.fires(first))
    }

    @Test fun aPageTakenByHandIsNotShotAgainByAuto() {
        val s = shutter()
        s.autoChanged(false)
        s.fires(first)
        s.shotTaken()
        s.autoChanged(true)
        assertFalse(s.fires(first))
    }

    /** B4: the count made in Manual, or in another mode, does not fire at the switch. */
    @Test fun everySwitchCountsFromTheStart() {
        val s = shutter()
        s.autoChanged(false)
        repeat(12) { assertFalse(s.see(first).fire) }
        s.autoChanged(true)
        repeat(3) { assertFalse(s.see(first).fire) }
        assertTrue(s.fires(first))
        s.modeChanged(ScanMode.BATCH)
        repeat(3) { assertFalse(s.see(first, mode = ScanMode.BATCH).fire) }
        assertTrue(s.fires(first, mode = ScanMode.BATCH))
        s.resumed()
        repeat(3) { assertFalse(s.see(first, mode = ScanMode.BATCH).fire) }
    }

    /** B5: a frame that was under way when Auto or the mode changed. */
    @Test fun aLateFrameDoesNotFire() {
        val s = shutter()
        repeat(4) { s.see(first) }
        s.modeChanged(ScanMode.BATCH)
        assertFalse(s.see(first, mode = ScanMode.DOCUMENT).fire)
        repeat(8) { s.see(first, mode = ScanMode.BATCH) }
        s.autoChanged(false)
        assertFalse(s.see(first, mode = ScanMode.BATCH).fire)
    }

    /** B7 */
    @Test fun itWaitsForTheFocus() {
        val s = shutter()
        repeat(8) { assertFalse(s.see(first, focused = false).fire) }
        assertTrue(s.see(first).fire)
    }

    @Test fun thePageAwayForAMomentIsTheSamePage() {
        val s = shutter()
        s.shoot()
        s.see(null)
        time += 750
        s.see(null) // 1 s without a page
        assertFalse(s.fires(first))
    }

    @Test fun thePageAwayLongerIsANewOne() {
        val s = shutter()
        s.shoot()
        s.see(null)
        time += 1500
        s.see(null)
        assertTrue(s.fires(first))
    }

    /** The outline may start at another corner: the same page all the same. */
    @Test fun anotherCornerOrderIsTheSamePage() {
        val w = 240
        val h = 320
        // Dark upper left quarter, bright elsewhere, a band near the bottom: different seen from each corner.
        val luma = IntArray(w * h) { val x = it % w; val y = it / w; if (x < 120 && y < 160) 40 else if (y > 250) 120 else 220 }
        val shot = AutoShutter.signatures(luma, w, h, here)
        val s = shutter()
        fun look(signs: List<IntArray>): AutoShutter.Out {
            time += 250
            return s.frame(AutoShutter.Seen(here, false, 100.0, 0.0, signs, ScanMode.DOCUMENT, time, true))
        }
        repeat(5) { look(shot) }
        s.shotTaken()
        for (from in 1..3) {
            val turned = Quad(FloatArray(8) { here.c[(it + from * 2) % 8] })
            val signs = AutoShutter.signatures(luma, w, h, turned)
            repeat(8) { assertFalse("corner order $from taken for another page", look(signs).fire) }
        }
    }

    @Test fun aBookWaitsForTheTurn() {
        val s = shutter(ScanMode.BOOK)
        s.shoot(first, ScanMode.BOOK)
        assertTrue(s.waitingForTurn)
        assertFalse("no turn seen", s.fires(second, mode = ScanMode.BOOK))
        s.see(first, motion = 30.0, mode = ScanMode.BOOK)
        assertFalse("the same spread", s.fires(first, mode = ScanMode.BOOK))
        assertTrue(s.fires(second, mode = ScanMode.BOOK))
    }
}
