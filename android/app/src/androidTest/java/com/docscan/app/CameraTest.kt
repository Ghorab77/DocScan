package com.docscan.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.docscan.app.TestData.context
import com.docscan.app.TestData.repo
import com.docscan.app.data.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** Android 8-9 also asks for storage when a file is saved to the phone. */
private fun permissions(): Array<String> = if (android.os.Build.VERSION.SDK_INT >= 29) arrayOf(Manifest.permission.CAMERA)
else arrayOf(Manifest.permission.CAMERA, Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

/** The app's own camera on the device: every scan mode, Done, Cancel. */
@RunWith(AndroidJUnit4::class)
class CameraTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(*permissions()))
        .around(Welcome())
        .around(compose)

    private fun s(id: Int) = context.getString(id)
    private fun has(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    /** What is on the screen, for a failure message: its texts and test tags. */
    private fun screen(): String {
        val texts = compose.onAllNodes(hasText("", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { it.config.getOrElse(SemanticsProperties.Text) { emptyList() } }.joinToString(" | ") { it.text }
        val tags = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.TestTag), useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.TestTag] }.distinct().joinToString(",")
        return "texts: ${texts.take(700)}; tags: ${tags.take(500)}"
    }
    private fun click(text: String) {
        compose.waitUntil(20_000) { has(text) }
        runCatching { compose.onAllNodesWithText(text).onFirst().performScrollTo() } // mode chips scroll sideways
        compose.onAllNodesWithText(text).onFirst().performClick()
        compose.waitForIdle()
    }
    private fun clickTag(tag: String) {
        compose.waitUntil(20_000) { tagged(tag) }
        compose.onAllNodesWithTag(tag).onFirst().performClick()
        compose.waitForIdle()
    }
    /** The camera button in the middle of the bar; the camera then needs a moment. */
    private fun openCamera() { clickTag("scan"); Thread.sleep(3000); compose.waitUntil(30_000) { tagged("shutter") } }

    /** The captured count as the badge shows it: this language's digits (Arabic-Indic in Arabic). */
    private fun count(n: Int): String =
        java.text.NumberFormat.getIntegerInstance(compose.activity.resources.configuration.locales[0]).format(n)

    @Before fun setUp() {
        assumeTrue("Device has no camera", context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY))
        repo.settings.autoCapture = false // exact shot counts below
    }

    /** Shots a test leaves behind would be offered back ("Continue your last scan?") when the next one starts. */
    @After fun forgetShots() { repo.captureDir().listFiles()?.forEach { it.delete() } }

    /** Press the shutter and wait for the captured-count badge to show [expected]. */
    private fun shoot(expected: Int) {
        compose.waitUntil(30_000) { compose.onAllNodesWithTag("shutter").fetchSemanticsNodes().isNotEmpty() }
        val end = System.currentTimeMillis() + 120_000
        while (!has(count(expected))) {
            assertTrue("Camera did not take shot $expected within 120 s", System.currentTimeMillis() < end)
            // While a slow phone still works on the last shot, the shutter is covered: wait instead.
            if (tagged("shutter")) runCatching { compose.onAllNodesWithTag("shutter").onFirst().performClick() }
            keepReviewedShot { has(count(expected)) }
            runCatching { compose.waitUntil(25_000) { has(count(expected)) } }
        }
    }

    /** A page taken by hand: its edges are shown first; goes on with them as they are. Not for a book, card or long page. */
    private fun setEdges(over: () -> Boolean = { false }) {
        runCatching { compose.waitUntil(60_000) { over() || edgesOpen() || tagged("review") } }
        val end = System.currentTimeMillis() + 60_000
        // Not taken while the photo is still being read into the editor.
        while (edgesOpen() && System.currentTimeMillis() < end) {
            tapNext()
            runCatching { compose.waitUntil(2_000) { !tagged("edges_next") } }
        }
    }

    /** For failure messages: when the edges editor was first seen in this test, and the taps on its Next. */
    private var edgesSeenAt = 0L
    private var nextTaps = 0
    private var lastNextTap = 0L
    private fun edgesOpen() = tagged("edges_next").also { if (it && edgesSeenAt == 0L) edgesSeenAt = System.currentTimeMillis() }
    private fun tapNext() {
        nextTaps++
        lastNextTap = System.currentTimeMillis()
        runCatching { compose.onAllNodesWithTag("edges_next").onFirst().performClick() }
    }
    /** The editor's times, counted from [start]: tells an editor that came late from a Next that did nothing. */
    private fun edgesSaid(start: Long): String {
        fun at(t: Long) = if (t == 0L) "never" else "${(t - start) / 1000} s"
        return "edges first seen at ${at(edgesSeenAt)}, Next tapped $nextTaps times, last at ${at(lastNextTap)}"
    }

    /** Manual shots open the straightened page first; keep it to go on scanning.
     *  ID card and long-page shots have no review: stop waiting as soon as [counted]. */
    private fun keepReviewedShot(counted: () -> Boolean = { false }) {
        runCatching { compose.waitUntil(25_000) { counted() || tagged("edges_next") || tagged("review_keep") } }
        setEdges(over = { counted() || tagged("review_keep") })
        runCatching { compose.waitUntil(25_000) { counted() || tagged("review_keep") } }
        if (compose.onAllNodesWithTag("review_keep").fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodesWithTag("review_keep").onFirst().performClick()
            compose.waitForIdle()
        }
    }

    @Test fun retakeFromTheEdgesDropsTheShot() {
        openCamera()
        clickTag("shutter")
        compose.waitUntil(60_000) { tagged("edges_back") }
        clickTag("edges_back")
        compose.waitUntil(10_000) { !tagged("edges") }
        assertTrue("Retaken shot was counted", !has(count(1)))
        shoot(1)
        assertEquals(0, documents())
    }

    /** The result screen, in the order a person uses it: look, rotate, name, then Save, which opens the document. */
    @Test fun savesStraightFromTheResult() {
        openCamera()
        clickTag("shutter")
        setEdges()
        compose.waitUntil(60_000) { tagged("review") }
        clickTag("review_rotate")
        // Looks are there unless the shot has a problem; then the warning is.
        if (!tagged("review_blurry") && !tagged("review_no_edges")) {
            compose.waitUntil(30_000) { tagged("look_GRAY") }
            compose.onAllNodesWithTag("look_GRAY").onFirst().performClick()
        }
        // Taps are ignored until the page has turned, and that shows nothing for its first moment: tap until it opens.
        // The turn is done when the Working cover has gone: the name then opens on the first tap.
        runCatching { compose.waitUntil(60_000) { !tagged("progress") } }
        tapUntil("review_name") { tagged("doc_name") }
        compose.onAllNodesWithTag("doc_name").onFirst().performTextReplacement("Lease 2026 عقد")
        click(s(R.string.save))
        tapUntil("review_save") { tagged("doc_share") }
        val doc = TestData.document(latestId())!!
        assertEquals("Lease 2026 عقد", doc.document.title)
        assertEquals(1, doc.pages.size)
        compose.waitUntil(20_000) { tagged("page_0") }
    }

    /** The HD button lists the phone's sizes, the largest is used by itself, and the kept photo really has that size. */
    @Test fun theLargestPhotoSizeIsUsed() {
        val sizes = com.docscan.app.camera.PhotoSizes.of(context)
        assumeTrue("The camera lists no sizes", sizes.isNotEmpty())
        openCamera()
        clickTag("camera_hd")
        compose.waitUntil(10_000) { tagged("photo_size_0") }
        clickTag("photo_size_0")
        compose.waitUntil(10_000) { !tagged("photo_size_0") }
        clickTag("shutter")
        setEdges()
        compose.waitUntil(90_000) { tagged("review_gallery") }
        tapUntil("review_save") { tagged("doc_share") }
        val page = TestData.document(latestId())!!.pages.single()
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(repo.store.source(page.id).path, bounds)
        val got = bounds.outWidth.toLong() * bounds.outHeight
        android.util.Log.i("DocScan", "photo kept: ${bounds.outWidth} x ${bounds.outHeight}; offered: $sizes; full sensor failures: ${repo.settings.fullSensorFails}")
        // Where the full sensor mode does not work out, the usual largest photo stands in.
        val least = (if (repo.settings.fullSensorFails == 0) sizes.first() else sizes.first { !it.full }).pixels
        // The failure says which of Android's two lists each size is in: only this message reaches the build page.
        val manager = context.getSystemService(android.hardware.camera2.CameraManager::class.java)
        val map = manager.getCameraCharacteristics(com.docscan.app.camera.PhotoSizes.backCamera(manager)!!)
            .get(android.hardware.camera2.CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!
        val quick = map.getOutputSizes(android.graphics.ImageFormat.JPEG).orEmpty().take(3).joinToString()
        val slow = map.getHighResolutionOutputSizes(android.graphics.ImageFormat.JPEG).orEmpty().take(3).joinToString()
        assertTrue("Kept ${bounds.outWidth}x${bounds.outHeight}; quick: $quick; slow: $slow; fails: ${repo.settings.fullSensorFails}; offered $sizes", got >= least * 0.95)
    }

    /** The phone's own camera app, played by the test: its photo goes through the same steps, every pixel kept. */
    @Test fun thePhonesCameraTakesThePhoto() {
        androidx.test.espresso.intent.Intents.init()
        try {
            androidx.test.espresso.intent.Intents.intending(androidx.test.espresso.intent.matcher.IntentMatchers.hasAction(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)).respondWithFunction { asked ->
                @Suppress("DEPRECATION") val to = asked.getParcelableExtra<android.net.Uri>(android.provider.MediaStore.EXTRA_OUTPUT)!!
                context.contentResolver.openOutputStream(to)!!.use { TestData.photo().compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
                android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_OK, null)
            }
            openCamera()
            clickTag("camera_hd")
            clickTag("photo_phone")
            compose.waitUntil(10_000) { !tagged("photo_phone") }
            assertTrue("Auto-capture cannot press another app's shutter", !tagged("camera_auto"))
            clickTag("shutter")
            compose.waitUntil(60_000) { tagged("edges_next") }
            setEdges()
            compose.waitUntil(90_000) { tagged("review_save") }
            tapUntil("review_save") { tagged("doc_share") }
            val page = TestData.document(latestId())!!.pages.single()
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(repo.store.source(page.id).path, bounds)
            assertEquals(TestData.photo().width, bounds.outWidth)
        } finally { repo.settings.phoneCamera = false; repo.settings.photoSize = null; androidx.test.espresso.intent.Intents.release() }
    }

    /** Straight from the result to the gallery; the page stays and can still be saved. */
    @Test fun theResultGoesToTheGallery() {
        openCamera()
        val start = System.currentTimeMillis()
        clickTag("shutter")
        setEdges()
        val edgesLeft = System.currentTimeMillis()
        // setEdges stops waiting after 60 s: an editor that opens later is gone on with here, as in text mode.
        // A Next that does nothing still fails, and the message says which of the two it was.
        val end = edgesLeft + 90_000
        while (!tagged("review_gallery")) {
            // Said in full when it fails: whether the photo, the edges or the result is what never came.
            if (System.currentTimeMillis() >= end) org.junit.Assert.fail(
                "No result: edges waited for until ${(edgesLeft - start) / 1000} s, failed at ${(System.currentTimeMillis() - start) / 1000} s; " +
                    "${edgesSaid(start)}; edges still open: ${tagged("edges_next")}; ${screen()}"
            )
            if (edgesOpen()) tapNext()
            runCatching { compose.waitUntil(3_000) { tagged("review_gallery") } }
        }
        android.util.Log.i("DocScan", "edges: gallery test result at ${(System.currentTimeMillis() - start) / 1000} s; ${edgesSaid(start)}")
        val before = inGallery()
        tapUntil("review_gallery", 120) { inGallery() > before }
        compose.waitUntil(30_000) { tagged("review_save") }
        assertEquals(0, documents())
    }

    private fun inGallery(): Int = context.contentResolver.query(
        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(android.provider.MediaStore.Images.Media._ID), null, null, null,
    )?.use { it.count } ?: 0

    private fun tapUntil(tag: String, seconds: Int = 300, done: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (!done()) {
            if (System.currentTimeMillis() >= end) org.junit.Assert.fail("Nothing came of $tag; ${screen()}")
            if (tagged(tag)) runCatching { compose.onAllNodesWithTag(tag).onFirst().performClick() }
            runCatching { compose.waitUntil(3_000) { done() } }
        }
    }

    private fun tagged(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    @Test fun everyScanModeMakesPages() {
        openCamera()
        shoot(1)                                  // Document: 1 page
        click(s(R.string.mode_book)); shoot(3)    // Book: 2 more pages
        click(s(R.string.mode_id)); shoot(4)      // ID card front
        click(s(R.string.mode_long)); shoot(5)    // Long page, first shot
        click(s(R.string.mode_qr))                // QR mode opens and reads (nothing to read here)
        compose.waitUntil(10_000) { has(s(R.string.hint_qr)) }
        click(s(R.string.mode_single))
        tapUntil("camera_done") { tagged("doc_share") }

        // 1 + 2 + ID card page + long page. Emulators flatten, clean and read five pages slowly.
        compose.waitUntil(300_000) { TestData.document(latestId())?.pages?.size == 5 }
        val doc = TestData.document(latestId())!!
        assertEquals(5, doc.pages.size)
        assertTrue(Tags.BOOKS in doc.document.tagList && Tags.IDS in doc.document.tagList)
        for (p in doc.pages) assertTrue("Page ${p.position} not rendered", repo.store.rendered(p.id).length() > 0)
    }

    /** Batch has no edges step, and every page waits on the result until Add page. Done opens the document. */
    @Test fun batchTakesPageAfterPage() {
        openCamera()
        click(s(R.string.mode_batch))
        clickTag("shutter")
        compose.waitUntil(90_000) { tagged("review_keep") }
        assertTrue("Batch stopped for the edges", !tagged("edges"))
        Thread.sleep(3000)
        assertTrue("The page left the result by itself; ${screen()}", tagged("review_keep"))
        // Retake drops this page only and goes back to the camera.
        clickTag("review_retake")
        compose.waitUntil(30_000) { tagged("shutter") }
        assertTrue("Retaken page was counted", !has(count(1)))
        shoot(1); shoot(2)
        tapUntil("camera_done") { tagged("doc_share") }
        assertEquals(2, TestData.document(latestId())!!.pages.size)
    }

    @Test fun textModeShowsTheTextRightAway() {
        repo.settings.autoOcr = false // Text mode reads anyway
        try {
            openCamera()
            // By its tag, and checked: a missed tap would stay in Single mode, whose "Add page" is also review_keep.
            clickTag("mode_TEXT")
            runCatching { compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("mode_TEXT") and isSelected()).fetchSemanticsNodes().isNotEmpty() } }
                .onFailure { org.junit.Assert.fail("Text mode not selected; ${screen()}") }
            // Photo, edges, upright check and save: the other result tests allow the same steps 90 to 300 s.
            val start = System.currentTimeMillis()
            val end = start + 300_000
            fun secs(at: Long) = if (at == 0L) "never" else "${(at - start) / 1000} s"
            var shutters = 0; var shows = 0; var firstResult = 0L
            while (!has(s(R.string.tab_table))) {
                if (System.currentTimeMillis() >= end) org.junit.Assert.fail(
                    "Text screen did not open; shutter pressed $shutters times, Show text tapped $shows times, result first seen at ${secs(firstResult)}; ${screen()}"
                )
                if (compose.onAllNodesWithTag("shutter").fetchSemanticsNodes().isNotEmpty()) {
                    shutters++
                    runCatching { compose.onAllNodesWithTag("shutter").onFirst().performClick() }
                    keepReviewedShot { has(s(R.string.tab_table)) }
                } else {
                    // With a shot on screen the camera's controls are hidden, so no shutter is found here. A result that
                    // came after keepReviewedShot stopped waiting is gone on with here, or the loop waits it out.
                    if (tagged("edges_next")) runCatching { compose.onAllNodesWithTag("edges_next").onFirst().performClick() }
                    if (tagged("review_keep")) {
                        if (firstResult == 0L) firstResult = System.currentTimeMillis()
                        shows++
                        runCatching { compose.onAllNodesWithTag("review_keep").onFirst().performClick() }
                    }
                }
                runCatching { compose.waitUntil(25_000) { has(s(R.string.tab_table)) } }
            }
            android.util.Log.i("DocScan", "text mode: text shown after ${secs(System.currentTimeMillis())}; shutter $shutters, Show text $shows, result first seen ${secs(firstResult)}")
            val id = latestId()
            assertTrue(TestData.document(id)!!.pages.isNotEmpty())
            TestData.waitForOcr(id)
        } finally {
            repo.settings.autoOcr = true
        }
    }

    /** The thumbnail shows the captured pages; nothing is saved by it. */
    @Test fun theThumbnailShowsThePagesAndSavesNothing() {
        openCamera()
        click(s(R.string.mode_batch))
        shoot(1); shoot(2)
        clickTag("camera_review")
        waitFor("the last page, 2/2", 60_000) { has(place(2, 2)) }
        assertEquals(0, documents())
        clickTag("review_previous")
        // The page before it is worked out first, and taps are ignored meanwhile. The Working cover shows nothing
        // for its first moment, so its absence says nothing: the number changes when the other page is there.
        waitFor("the page before it, 1/2", 60_000) { has(place(1, 2)) && tagged("review_keep") }
        assertEquals(0, documents())
        clickTag("review_keep")
        waitFor("the camera with both pages", 30_000) { tagged("shutter") && has(count(2)) }
        assertEquals(0, documents())
    }

    /** The pager's text on the result screen, "1/2" in this language's digits. */
    private fun place(n: Int, of: Int) = "${count(n)}/${count(of)}"

    /** Waits for [done]; the failure says what was waited for and what was on the screen instead. */
    private fun waitFor(what: String, millis: Long, done: () -> Boolean) {
        runCatching { compose.waitUntil(millis) { done() } }
            .onFailure { throw AssertionError("Did not come within ${millis / 1000} s: $what; ${screen()}", it) }
    }

    @Test fun cancelDropsTheShots() {
        openCamera()
        shoot(1)
        // Asked first: keeping goes on scanning with the page still there.
        clickTag("camera_close")
        click(s(R.string.cap_keep))
        compose.waitUntil(10_000) { !has(s(R.string.cap_discard)) }
        assertTrue("The page was lost", has(count(1)))
        clickTag("camera_close")
        click(s(R.string.cap_discard))
        compose.waitUntil(10_000) { tagged("home_scan") }
        assertEquals(0, compose.onAllNodesWithTag("doc_card").fetchSemanticsNodes().size)
    }

    /** With Auto on, a Single page still stops at its edges and then at the result. */
    @Test fun aSinglePageWithAutoOnShowsEdgesAndResult() {
        repo.settings.autoCapture = true
        clickTag("scan")
        // Auto may have pressed the shutter itself by the time the camera is up.
        compose.waitUntil(30_000) { tagged("shutter") || tagged("edges_next") }
        if (tagged("shutter")) runCatching { compose.onAllNodesWithTag("shutter").onFirst().performClick() }
        compose.waitUntil(60_000) { tagged("edges_next") }
        setEdges()
        compose.waitUntil(90_000) { tagged("review_keep") }
        assertEquals(0, documents())
    }

    @Test fun autoCaptureSettingCanBeTurnedOn() {
        repo.settings.autoCapture = true
        openCamera()
        // The pill is read out as an on/off switch, so it is found by its tag, not by its word.
        compose.waitUntil(20_000) { tagged("camera_auto") }
        clickTag("camera_auto")
        compose.waitUntil(10_000) { !repo.settings.autoCapture }
    }

    private fun documents(): Int = kotlinx.coroutines.runBlocking {
        com.docscan.app.data.AppDatabase.get(context).dao().allDocuments().size
    }

    private fun latestId(): Long = kotlinx.coroutines.runBlocking {
        com.docscan.app.data.AppDatabase.get(context).dao().allDocuments().maxOf { it.document.id }
    }
}
