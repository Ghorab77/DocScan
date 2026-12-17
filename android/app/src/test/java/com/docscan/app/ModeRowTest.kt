package com.docscan.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.ModeRow
import com.docscan.app.ui.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The chosen camera mode stands above the shutter, in the middle of the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ModeRowTest {
    @get:Rule val rule = createComposeRule()

    private fun everyModeInTheMiddle() {
        var mode by mutableStateOf(ScanMode.DOCUMENT)
        rule.setContent { DocScanTheme { Box(Modifier.fillMaxWidth().testTag("row")) { ModeRow(mode) { mode = it } } } }
        fun middle(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().let { it.positionInRoot.x + it.size.width / 2f }
        for (m in listOf(ScanMode.DOCUMENT) + ScanMode.entries) {
            rule.runOnIdle { mode = m }
            rule.waitForIdle()
            assertEquals("$m", middle("row"), middle("mode_${m.name}"), 2f)
        }
    }

    @Test fun inEnglish() = everyModeInTheMiddle()

    @Config(qualifiers = "ar-ldrtl-w411dp-h891dp")
    @Test fun inArabic() = everyModeInTheMiddle()
}
