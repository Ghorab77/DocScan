package com.docscan.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** The app's own camera on the device: every scan mode, Done, Cancel. */
@RunWith(AndroidJUnit4::class)
class CameraTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(Manifest.permission.CAMERA))
        .around(compose)

    private fun s(id: Int) = context.getString(id)
    private fun has(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun click(text: String) {
        compose.waitUntil(20_000) { has(text) }
        runCatching { compose.onAllNodesWithText(text).onFirst().performScrollTo() } // mode chips scroll sideways
        compose.onAllNodesWithText(text).onFirst().performClick()
        compose.waitForIdle()
    }

    /** The captured count as the badge shows it: this language's digits (Arabic-Indic in Arabic). */
    private fun count(n: Int): String =
        java.text.NumberFormat.getIntegerInstance(compose.activity.resources.configuration.locales[0]).format(n)

    @Before fun setUp() {
        assumeTrue("Device has no camera", context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY))
        repo.settings.autoCapture = false // exact shot counts below
    }

    /** Press the shutter and wait for the captured-count badge to show [expected]. */
    private fun shoot(expected: Int) {
        compose.waitUntil(30_000) { compose.onAllNodesWithTag("shutter").fetchSemanticsNodes().isNotEmpty() }
        val end = System.currentTimeMillis() + 60_000
        while (!has(count(expected))) {
            assertTrue("Camera did not take shot $expected within 60 s", System.currentTimeMillis() < end)
            compose.onAllNodesWithTag("shutter").onFirst().performClick()
            keepReviewedShot { has(count(expected)) }
            runCatching { compose.waitUntil(25_000) { has(count(expected)) } }
        }
    }

    /** Manual shots open the straightened page first; keep it to go on scanning.
     *  ID card and long-page shots have no review: stop waiting as soon as [counted]. */
    private fun keepReviewedShot(counted: () -> Boolean = { false }) {
        runCatching { compose.waitUntil(25_000) { counted() || compose.onAllNodesWithTag("review_keep").fetchSemanticsNodes().isNotEmpty() } }
        if (compose.onAllNodesWithTag("review_keep").fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodesWithTag("review_keep").onFirst().performClick()
            compose.waitForIdle()
        }
    }

    @Test fun reviewShowsTheShotAndRetakeDropsIt() {
        click(s(R.string.scan))
        Thread.sleep(3000)
        compose.waitUntil(30_000) { compose.onAllNodesWithTag("shutter").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithTag("shutter").onFirst().performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithTag("review").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithTag("review_retake").onFirst().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("review").fetchSemanticsNodes().isEmpty() }
        assertTrue("Retaken shot was counted", !has(count(1)))
        shoot(1)
        compose.onAllNodesWithTag("camera_done").onFirst().performClick()
        compose.waitUntil(120_000) { has(s(R.string.name_document)) }
    }

    @Test fun everyScanModeMakesPages() {
        click(s(R.string.scan))
        Thread.sleep(3000) // camera start
        shoot(1)                                  // Document: 1 page
        click(s(R.string.mode_book)); shoot(3)    // Book: 2 more pages
        click(s(R.string.mode_id)); shoot(4)      // ID card front
        click(s(R.string.mode_long)); shoot(5)    // Long page, first shot
        click(s(R.string.mode_qr))                // QR mode opens and reads (nothing to read here)
        compose.waitUntil(10_000) { has(s(R.string.hint_qr)) }
        click(s(R.string.mode_document))
        compose.onAllNodesWithTag("camera_done").onFirst().performClick()

        // 1 + 2 + ID card page + long page. Emulators flatten, clean and read five pages slowly.
        compose.waitUntil(300_000) { compose.onAllNodesWithTag("page_4").fetchSemanticsNodes().isNotEmpty() }
        val doc = TestData.document(latestId())!!
        assertEquals(5, doc.pages.size)
        assertTrue(Tags.BOOKS in doc.document.tagList && Tags.IDS in doc.document.tagList)
        for (p in doc.pages) assertTrue("Page ${p.position} not rendered", repo.store.rendered(p.id).length() > 0)
    }

    @Test fun newScanAsksForAName() {
        click(s(R.string.scan))
        Thread.sleep(3000)
        shoot(1)
        compose.onAllNodesWithTag("camera_done").onFirst().performClick()
        compose.waitUntil(120_000) { has(s(R.string.name_document)) }
        compose.onAllNodesWithTag("title_field").onFirst().performTextReplacement("Lease 2026 عقد")
        click(s(R.string.save))
        compose.waitUntil(30_000) { TestData.document(latestId())?.document?.title == "Lease 2026 عقد" }
        compose.waitUntil(10_000) { has("Lease 2026 عقد") }
        // Coming back from a page does not ask again.
        compose.onAllNodesWithTag("page_0").onFirst().performClick()
        compose.waitUntil(20_000) { has(s(R.string.rotate)) }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("page_0").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        assertTrue("Name box came back", !has(s(R.string.name_document)))
    }

    @Test fun textModeShowsTheTextRightAway() {
        repo.settings.autoOcr = false // Text mode reads anyway
        try {
            click(s(R.string.scan))
            Thread.sleep(3000)
            click(s(R.string.mode_text))
            val end = System.currentTimeMillis() + 120_000
            while (!has(s(R.string.tab_table))) {
                assertTrue("Text screen did not open", System.currentTimeMillis() < end)
                if (compose.onAllNodesWithTag("shutter").fetchSemanticsNodes().isNotEmpty()) {
                    runCatching { compose.onAllNodesWithTag("shutter").onFirst().performClick() }
                    keepReviewedShot { has(s(R.string.tab_table)) }
                }
                runCatching { compose.waitUntil(25_000) { has(s(R.string.tab_table)) } }
            }
            val id = latestId()
            assertTrue(TestData.document(id)!!.pages.isNotEmpty())
            TestData.waitForOcr(id)
        } finally {
            repo.settings.autoOcr = true
        }
    }

    @Test fun cancelDropsTheShots() {
        click(s(R.string.scan))
        Thread.sleep(3000)
        shoot(1)
        click(s(R.string.cancel))
        compose.waitUntil(10_000) { has(s(R.string.scan)) }
        assertEquals(0, compose.onAllNodesWithTag("doc_card").fetchSemanticsNodes().size)
    }

    @Test fun autoCaptureSettingCanBeTurnedOn() {
        repo.settings.autoCapture = true
        click(s(R.string.scan))
        compose.waitUntil(20_000) { has(s(R.string.auto)) }
        click(s(R.string.auto))
        compose.waitUntil(10_000) { has(s(R.string.manual)) }
        assertTrue(!repo.settings.autoCapture)
    }

    private fun latestId(): Long = kotlinx.coroutines.runBlocking {
        com.docscan.app.data.AppDatabase.get(context).dao().allDocuments().maxOf { it.document.id }
    }
}
