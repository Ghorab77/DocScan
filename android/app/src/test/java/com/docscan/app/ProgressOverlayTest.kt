package com.docscan.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.ProgressOverlay
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The centred "Working..." card that every slow action shows (ui/Progress.kt). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProgressOverlayTest {
    @get:Rule val rule = createComposeRule()

    private fun show(busy: () -> Boolean) = rule.setContent { DocScanTheme { ProgressOverlay(busy()) } }

    @Test fun nothingShowsWhileIdle() {
        show { false }
        rule.onNodeWithTag("progress").assertDoesNotExist()
    }

    private fun cardShown() = rule.onAllNodesWithTag("progress").fetchSemanticsNodes().isNotEmpty()

    @Test fun aQuickActionShowsNothing() {
        var busy by mutableStateOf(true)
        show { busy }
        busy = false
        rule.waitForIdle()
        Thread.sleep(600)
        rule.waitForIdle()
        assertFalse(cardShown())
    }

    @Test fun aSlowActionShowsTheCardThenHidesIt() {
        var busy by mutableStateOf(false)
        show { busy }
        busy = true
        rule.waitUntil(5_000) { cardShown() }
        rule.onNodeWithText("Working…").assertExists()
        busy = false
        rule.waitUntil(5_000) { !cardShown() }
    }
}
