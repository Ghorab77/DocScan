package com.docscan.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.ProgressOverlay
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

    @Test fun aQuickActionShowsNothing() {
        var busy by mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        show { busy }
        rule.mainClock.advanceTimeBy(100)
        busy = false
        rule.mainClock.advanceTimeBy(1000)
        rule.onNodeWithTag("progress").assertDoesNotExist()
    }

    @Test fun aSlowActionShowsTheCardThenHidesIt() {
        var busy by mutableStateOf(false)
        rule.mainClock.autoAdvance = false
        show { busy }
        busy = true
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithTag("progress").assertIsDisplayed()
        rule.onNodeWithText("Working…").assertIsDisplayed()
        busy = false
        rule.mainClock.advanceTimeBy(1000)
        rule.onNodeWithTag("progress").assertDoesNotExist()
    }
}
