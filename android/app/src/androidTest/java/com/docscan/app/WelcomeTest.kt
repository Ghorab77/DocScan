package com.docscan.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.docscan.app.TestData.context
import com.docscan.app.TestData.repo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** The first start on a phone: the slides, then the made-up page through the whole scan, without a camera. */
@RunWith(AndroidJUnit4::class)
class WelcomeTest {
    // The screens' coroutines come back on the main thread, as in the real app. The rule's own dispatcher lets them
    // go on from a background thread, where Compose's records can be damaged (a crash seen once on a test phone).
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val rule = createAndroidComposeRule<MainActivity>(effectContext = kotlinx.coroutines.test.StandardTestDispatcher())
    @get:Rule val rules: RuleChain = RuleChain.outerRule(Welcome(seen = false)).around(rule)

    private fun there(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun tap(tag: String, ms: Long = 60_000, next: () -> Boolean) {
        rule.waitUntil(ms) { there(tag) }
        val end = System.currentTimeMillis() + ms
        while (!next()) {
            assertTrue("Nothing came of $tag", System.currentTimeMillis() < end)
            if (there(tag)) runCatching { rule.onAllNodesWithTag(tag).onFirst().performClick() }
            runCatching { rule.waitUntil(3_000) { next() } }
        }
    }

    @After fun forget() { repo.captureDir().listFiles()?.forEach { it.delete() } }

    @Test fun theSamplePageIsScannedAndSaved() {
        tap("welcome_next") { there("welcome_sample") }
        tap("welcome_sample") { there("edges_next") }
        tap("edges_next", 120_000) { there("review") }
        tap("review_save", 120_000) { there("doc_share") }
        val docs = kotlinx.coroutines.runBlocking { com.docscan.app.data.AppDatabase.get(context).dao().allDocuments() }
        assertEquals(1, docs.size)
        assertNotNull("The page's edges were not found", docs.single().pages.single().quad)
        assertTrue(repo.settings.welcomeSeen)
    }

    @Test fun skipGoesHomeAndTheSlidesStayAway() {
        tap("welcome_skip") { there("home_scan") }
        rule.activityRule.scenario.recreate()
        rule.waitUntil(20_000) { there("home_scan") }
        assertTrue(!there("welcome"))
    }
}
