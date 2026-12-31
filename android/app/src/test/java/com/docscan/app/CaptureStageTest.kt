package com.docscan.app

import com.docscan.app.ui.turnedClockwise
import com.docscan.app.ui.Edges
import com.docscan.app.ui.CornerEditor
import com.docscan.app.ui.sameEdges
import com.docscan.app.ui.untouched
import androidx.compose.runtime.key
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.docscan.app.data.ScanFilter
import com.docscan.app.image.Quad
import com.docscan.app.ui.CaptureStage
import com.docscan.app.ui.CutPage
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.FinishedPage
import com.docscan.app.ui.ResultActions
import com.docscan.app.ui.ResultControls
import com.docscan.app.ui.ResultInfo
import com.docscan.app.ui.ShotProblem
import com.docscan.app.ui.StagePicture
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The shot in front of the person: the scanning animation (ui/CaptureStage.kt) and its result (ui/CaptureResult.kt). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class CaptureStageTest {
    @get:Rule val rule = createComposeRule()

    private fun bitmap(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

    private class Cut(override val page: Bitmap) : CutPage {
        override val quad = Quad.FULL
        override val photoAspect = 0.75f
    }

    private class Done(override val turns: Int, override val raw: Bitmap, override val shown: Bitmap) : FinishedPage

    private var ended by mutableStateOf<Boolean?>(null)

    private fun play(stage: CaptureStage, cut: CompletableDeferred<CutPage?>, done: CompletableDeferred<FinishedPage?>) = rule.setContent {
        LaunchedEffect(Unit) { ended = stage.play(cut, done) }
        StagePicture(stage, Rect(20f, 80f, 380f, 600f), null, Modifier.fillMaxSize())
    }

    @Test fun theLightKeepsPassingUntilThePageIsReady() {
        rule.mainClock.autoAdvance = false
        val stage = CaptureStage(still = false)
        val cut = CompletableDeferred<CutPage?>()
        val done = CompletableDeferred<FinishedPage?>()
        play(stage, cut, done)
        rule.mainClock.advanceTimeBy(6_000)
        assertEquals(R.string.cap_reading, stage.status)
        assertNull(stage.page)
        cut.complete(Cut(bitmap(60, 80)))
        rule.mainClock.advanceTimeBy(3_000)
        assertEquals(R.string.cap_cleaning, stage.status)
        assertNull(ended)
        // Lying on its side: it is turned, and the page shown is the finished one.
        val shown = bitmap(80, 60)
        done.complete(Done(1, bitmap(80, 60), shown))
        rule.mainClock.advanceTimeBy(4_000)
        assertEquals(true, ended)
        assertSame(shown, stage.page)
        assertNull(stage.status)
    }

    private var readOver by mutableStateOf(false)

    private fun read(stage: CaptureStage, work: CompletableDeferred<Unit>, quick: Boolean) = rule.setContent {
        LaunchedEffect(Unit) { stage.read(work, R.string.edges_finding, quick); readOver = true }
        StagePicture(stage, Rect(20f, 80f, 380f, 600f), null, Modifier.fillMaxSize())
    }

    /** The edges editor covers the screen, so it opens as soon as the edges are known, not when the light's sweep ends. */
    @Test fun theEdgesEditorDoesNotWaitForTheLightToFinishItsSweep() {
        rule.mainClock.autoAdvance = false
        val stage = CaptureStage(still = false)
        val work = CompletableDeferred<Unit>()
        read(stage, work, quick = true)
        // The flash and the first sweep (200 + 730 ms) always play; then the light keeps passing while the work goes on.
        rule.mainClock.advanceTimeBy(1_300)
        assertFalse(readOver)
        work.complete(Unit)
        // Halfway through a 975 ms sweep: before, the editor waited for the rest of it.
        rule.mainClock.advanceTimeBy(100)
        assertTrue(readOver)
    }

    @Test fun elsewhereTheLightStillFinishesItsSweep() {
        rule.mainClock.autoAdvance = false
        val stage = CaptureStage(still = false)
        val work = CompletableDeferred<Unit>()
        read(stage, work, quick = false)
        rule.mainClock.advanceTimeBy(1_300)
        work.complete(Unit)
        rule.mainClock.advanceTimeBy(100)
        assertFalse(readOver)
        rule.mainClock.advanceTimeBy(2_000)
        assertTrue(readOver)
    }

    @Test fun aPhotoThatCannotBeReadEndsTheAnimation() {
        rule.mainClock.autoAdvance = false
        val stage = CaptureStage(still = false)
        // CompletableDeferred(null) would mean "no parent job" and never finish.
        val cut = CompletableDeferred<CutPage?>().apply { complete(null) }
        val done = CompletableDeferred<FinishedPage?>().apply { complete(null) }
        play(stage, cut, done)
        rule.mainClock.advanceTimeBy(3_000)
        assertEquals(false, ended)
    }

    @Test fun withAnimationsOffItStillFinishes() {
        rule.mainClock.autoAdvance = false
        val stage = CaptureStage(still = true)
        val shown = bitmap(60, 80)
        play(stage, CompletableDeferred<CutPage?>(Cut(bitmap(60, 80))), CompletableDeferred<FinishedPage?>(Done(0, bitmap(60, 80), shown)))
        rule.mainClock.advanceTimeBy(2_000)
        assertEquals(true, ended)
        assertSame(shown, stage.page)
    }

    @Test fun theFlatPageFitsItsPlaceInEveryTurn() {
        val area = Rect(20f, 80f, 380f, 600f)
        for (aspect in listOf(0.3f, 0.7f, 1.6f)) for (turn in listOf(0f, 45f, 90f, -90f, 180f)) {
            val c = CaptureStage.flatCorners(area, aspect, turn)
            for (i in 0 until 4) {
                assertTrue("$aspect $turn", c[i * 2] in 19.9f..380.1f && c[i * 2 + 1] in 79.9f..600.1f)
            }
        }
        // A quarter turn clockwise: the page's top left corner is now at the top right.
        val c = CaptureStage.flatCorners(area, 0.7f, 90f)
        assertTrue(c[0] > c[4] && c[1] < c[5])
    }

    @Test fun cornersFollowThePreviewThatFillsTheScreen() {
        // A 3:4 picture on a tall screen is cut at the sides, the same on both.
        val c = CaptureStage.corners(Quad.FULL, 0.75f, Size(400f, 800f))
        assertEquals(-100f, c[0], 0.1f); assertEquals(0f, c[1], 0.1f)
        assertEquals(500f, c[4], 0.1f); assertEquals(800f, c[5], 0.1f)
    }

    @Test fun theEdgesThePersonSetAreWhereTheLightGoesOn() {
        rule.mainClock.autoAdvance = false
        val stage = CaptureStage(still = false)
        val shown = bitmap(60, 80)
        val set = Edges(Quad.FULL, 0, Quad.FULL, bitmap(60, 80), Rect(40f, 100f, 360f, 520f))
        rule.setContent {
            LaunchedEffect(Unit) {
                ended = stage.play(CompletableDeferred<CutPage?>(Cut(bitmap(60, 80))), CompletableDeferred<FinishedPage?>(Done(0, bitmap(60, 80), shown)), set)
            }
            StagePicture(stage, Rect(20f, 80f, 380f, 600f), null, Modifier.fillMaxSize())
        }
        rule.mainClock.advanceTimeBy(4_000)
        assertEquals(true, ended)
        assertSame(shown, stage.page)
        assertEquals(listOf(40f, 100f, 360f, 520f), CaptureStage.within(Quad.FULL, set.place).let { listOf(it[0], it[1], it[4], it[5]) })
    }

    @Test fun cornersTurnWithThePhoto() {
        val q = Quad(floatArrayOf(0.1f, 0.2f, 0.9f, 0.25f, 0.8f, 0.7f, 0.15f, 0.75f))
        val start = q.c + q.straightMids()
        val once = turnedClockwise(start)
        // The bottom left corner is the top left one now.
        assertEquals(1f - 0.75f, once[0], 0.0001f); assertEquals(0.15f, once[1], 0.0001f)
        // The middles still lie between their corners.
        val mids = Quad(once.copyOfRange(0, 8)).straightMids()
        for (i in 0 until 8) assertEquals(mids[i], once[8 + i], 0.0001f)
        var p = start
        repeat(4) { p = turnedClockwise(p) }
        for (i in 0 until 16) assertEquals(start[i], p[i], 0.0001f)
    }

    // ---- Work done while the edges editor is open (CameraScreen.shoot): kept only for the edges it was made for

    @Test fun sameEdgesComparesNumberForNumber() {
        val q = Quad(floatArrayOf(0.1f, 0.2f, 0.9f, 0.25f, 0.8f, 0.7f, 0.15f, 0.75f))
        val mids = floatArrayOf(0.5f, 0.18f, 0.88f, 0.5f, 0.5f, 0.76f, 0.1f, 0.5f)
        assertTrue(sameEdges(null, null))
        assertTrue(sameEdges(q, Quad(q.c.copyOf())))
        assertTrue(sameEdges(Quad(q.c, mids), Quad(q.c.copyOf(), mids.copyOf())))
        assertFalse(sameEdges(q, null))
        assertFalse(sameEdges(null, Quad.FULL))
        assertFalse(sameEdges(q, Quad(q.c, mids)))
        assertFalse(sameEdges(Quad(q.c, mids), q))
        assertFalse(sameEdges(q, Quad(q.c.copyOf().also { it[5] += 0.001f })))
        assertFalse(sameEdges(Quad(q.c, mids), Quad(q.c, mids.copyOf().also { it[0] += 0.001f })))
        // The whole photo is no corners at all, as the editor gives it back.
        assertNull(untouched(null))
        assertNull(untouched(Quad.FULL))
        assertTrue(sameEdges(q, untouched(q)))
    }

    @Test fun nextWithNothingChangedGivesBackTheUntouchedEdges() {
        val straight = Quad(floatArrayOf(0.1f, 0.2f, 0.9f, 0.25f, 0.8f, 0.7f, 0.15f, 0.75f))
        val curved = Quad(straight.c.copyOf(), floatArrayOf(0.5f, 0.18f, 0.88f, 0.5f, 0.5f, 0.76f, 0.1f, 0.5f))
        val cases = listOf(straight, curved, null, Quad.FULL)
        val got = mutableListOf<Edges>()
        var case by mutableStateOf(0)
        rule.setContent {
            DocScanTheme {
                val i = case
                key(i) {
                    CornerEditor(i, cases[i], 0, load = { bitmap(300, 400) }, first = true, onCancel = {}, onApply = { got += it })
                }
            }
        }
        for (i in cases.indices) {
            if (i > 0) { case = i; rule.waitForIdle() }
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("edges_next").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("edges_next").performClick()
            rule.waitUntil(10_000) { got.size == i + 1 }
            assertEquals(0, got[i].turns)
            assertTrue("case $i", sameEdges(got[i].quad, untouched(cases[i])))
        }
    }

    // ---- The result screen

    private val calls = mutableListOf<String>()

    private fun result(problem: ShotProblem, textMode: Boolean = false, editable: Boolean = true, batch: Boolean = false,
        held: Boolean = false, pager: Pair<Int, Int>? = null,
    ) = rule.setContent {
        DocScanTheme {
            ResultControls(
                ResultInfo("Lease", "Straightened", true, problem, ScanFilter.MAGIC, emptyList(), editable, textMode, "Save", batch = batch, held = held, pager = pager),
                ResultActions(
                    { calls += "close" }, { calls += "retake" }, { calls += "crop" }, { calls += "rotate" },
                    { calls += "text" }, { calls += "sign" }, { calls += "add" }, { calls += "save" }, { calls += it.name },
                    { calls += "rename" }, { calls += "compare" }, { calls += "gallery" },
                    { calls += "previous" }, { calls += "next" }, { calls += "remove" },
                ),
            ) {}
        }
    }

    private fun has(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }

    @Test fun saveIsThereWithTheOtherOptions() {
        result(ShotProblem.NONE)
        for (t in listOf("review_name", "review_compare", "review_rotate", "review_crop", "review_text", "review_sign", "review_gallery", "review_keep", "review_save")) click(t)
        assertEquals(listOf("rename", "compare", "rotate", "crop", "text", "sign", "gallery", "add", "save"), calls)
    }

    @Test fun aGoodBatchPageCanBeTakenAgain() {
        result(ShotProblem.NONE, batch = true)
        click("review_retake"); click("review_keep"); click("review_save")
        assertEquals(listOf("retake", "add", "save"), calls)
    }

    @Test fun theCapturedShotsArePagedThrough() {
        result(ShotProblem.NONE, batch = true, pager = 2 to 3)
        click("review_previous"); click("review_next"); click("review_remove"); click("review_retake")
        assertEquals(listOf("previous", "next", "remove", "retake"), calls)
    }

    @Test fun aCardSideCanOnlyBeTakenAgainOrRemoved() {
        result(ShotProblem.NONE, editable = false, held = true, pager = 1 to 1)
        assertFalse(has("review_crop") || has("review_text") || has("review_sign") || has("review_gallery") || has("review_compare"))
        click("review_retake"); click("review_remove"); click("review_keep"); click("review_save")
        assertEquals(listOf("retake", "remove", "add", "save"), calls)
    }

    @Test fun aBlurryShotCanStillBeSaved() {
        result(ShotProblem.BLURRY)
        assertTrue(has("review_blurry"))
        click("review_retake"); click("review_keep"); click("review_save")
        assertEquals(listOf("retake", "add", "save"), calls)
    }

    @Test fun withoutEdgesTheCornersCanBeSet() {
        result(ShotProblem.NO_EDGES)
        assertTrue(has("review_no_edges"))
        click("review_corners"); click("review_keep"); click("review_save")
        assertEquals(listOf("crop", "add", "save"), calls)
    }

    @Test fun textModeGoesStraightToTheText() {
        result(ShotProblem.NONE, textMode = true)
        assertFalse(has("review_save") || has("review_sign"))
        click("review_keep")
        assertEquals(listOf("text"), calls)
    }

    @Test fun aBookSpreadCannotBeCroppedOrTurned() {
        result(ShotProblem.NONE, editable = false)
        assertFalse(has("review_crop") || has("review_rotate"))
    }
}
