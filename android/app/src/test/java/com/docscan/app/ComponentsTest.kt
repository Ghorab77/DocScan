package com.docscan.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSoundEffect
import androidx.compose.ui.platform.SoundEffect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.material3.Text
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.PickerSheet
import com.docscan.app.ui.PrimaryButton
import com.docscan.app.ui.Segmented
import com.docscan.app.ui.SheetButton
import com.docscan.app.ui.SheetDialog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Shared controls from DESIGN.md, driven like a person would, on GitHub's machine (Robolectric). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComponentsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun segmentedSelectsTheTappedOption() {
        var picked = ""
        rule.setContent {
            DocScanTheme {
                var q by remember { mutableStateOf("Balanced") }
                Segmented(listOf("Small" to "Small", "Balanced" to "Balanced", "Best" to "Best"), q) { q = it; picked = it }
            }
        }
        rule.onNodeWithText("Best").performClick()
        rule.waitForIdle()
        assertEquals("Best", picked)
    }

    @Test fun disabledPrimaryButtonIgnoresTaps() {
        var taps = 0
        rule.setContent { DocScanTheme { PrimaryButton("Save", enabled = false) { taps++ } } }
        rule.onNodeWithText("Save").performClick()
        assertEquals(0, taps)
    }

    @Test fun pickerSheetShowsTitleContentAndButtons() {
        var saved = 0
        var cancelled = 0
        rule.setContent {
            DocScanTheme {
                PickerSheet(
                    title = "Name this document", onDismiss = {},
                    buttons = {
                        SheetButton("Cancel") { cancelled++ }
                        SheetButton("Save", primary = true) { saved++ }
                    },
                ) { Text("Scan 2026-12-09") }
            }
        }
        rule.onNodeWithText("Name this document").assertIsDisplayed()
        rule.onNodeWithText("Scan 2026-12-09").assertIsDisplayed()
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(1, saved)
        assertEquals(1, cancelled)
    }

    @Test fun disabledSheetButtonIgnoresTaps() {
        var taps = 0
        rule.setContent { DocScanTheme { Row { SheetButton("Save", primary = true, enabled = false) { taps++ } } } }
        rule.onNodeWithText("Save").performClick()
        assertEquals(0, taps)
    }

    /** A sheet is its own window: the theme's silence has to reach it as well as the screen. */
    @Test fun tapsMakeNoClickSoundOnScreenOrInASheet() {
        var sounds = 0
        var taps = 0
        val counter = object : SoundEffect { override fun playClickSound() { sounds++ } }
        rule.setContent {
            CompositionLocalProvider(LocalSoundEffect provides counter) {
                Column {
                    PrimaryButton("Outside the theme") { taps++ }
                    DocScanTheme {
                        PrimaryButton("On screen") { taps++ }
                        SheetDialog(onDismissRequest = {}, confirmButton = { PrimaryButton("In a sheet") { taps++ } })
                    }
                }
            }
        }
        // The first tap proves that the counter hears a click that nothing silences.
        rule.onNodeWithText("Outside the theme").performClick()
        rule.runOnIdle { assertEquals(1, taps); assertEquals(1, sounds) }
        rule.onNodeWithText("On screen").performClick()
        rule.onNodeWithText("In a sheet").performClick()
        rule.runOnIdle { assertEquals(3, taps); assertEquals(1, sounds) }
    }
}
