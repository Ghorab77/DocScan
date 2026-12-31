package com.docscan.app

import com.docscan.app.ui.ScanMode
import com.docscan.app.ui.planShot
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which shots show the edges and the result, settled when the shutter is pressed. */
@RunWith(RobolectricTestRunner::class)
class ShotPlanTest {
    private val pages = listOf(ScanMode.DOCUMENT, ScanMode.TEXT)

    @Test fun aSingleOrTextPageShowsEdgesAndResultByHandAndByAuto() {
        for (mode in pages) for (auto in listOf(false, true)) {
            val plan = planShot(mode, autoOn = auto, sample = false)
            assertEquals("$mode edges, auto $auto", true, plan.edges)
            assertEquals("$mode result, auto $auto", true, plan.result)
            assertEquals(mode, plan.mode)
        }
    }

    @Test fun aBatchPageWaitsOnTheResultWithoutAnEdgesStep() {
        for (auto in listOf(false, true)) {
            val plan = planShot(ScanMode.BATCH, autoOn = auto, sample = false)
            assertEquals(false, plan.edges)
            assertEquals(true, plan.result)
        }
    }

    @Test fun aBookWaitsOnTheResultOnlyWhenTakenByHand() {
        assertEquals(true, planShot(ScanMode.BOOK, autoOn = false, sample = false).result)
        assertEquals(false, planShot(ScanMode.BOOK, autoOn = true, sample = false).result)
        assertEquals(false, planShot(ScanMode.BOOK, autoOn = false, sample = false).edges)
    }

    @Test fun cardsAndLongPagesGoOnByThemselves() {
        for (mode in listOf(ScanMode.ID, ScanMode.LONG)) for (auto in listOf(false, true)) {
            val plan = planShot(mode, autoOn = auto, sample = false)
            assertEquals(false, plan.edges)
            assertEquals(false, plan.result)
            assertEquals(if (auto) 650L else 250L, plan.landMs)
        }
    }

    @Test fun theSampleAlwaysShowsEdgesAndResult() {
        val plan = planShot(ScanMode.DOCUMENT, autoOn = true, sample = true)
        assertEquals(true, plan.edges)
        assertEquals(true, plan.result)
    }
}
