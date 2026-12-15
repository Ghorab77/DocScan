package com.docscan.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.SaveFormat
import com.docscan.app.ui.SaveSheetContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The save sheet's content (ui/SaveSheet.kt), without a view model. A phone-sized screen, so nothing is scrolled away. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class SaveSheetTest {
    @get:Rule val rule = createComposeRule()

    private var name by mutableStateOf("Delivery note 4821")
    private var format by mutableStateOf(SaveFormat.PDF)
    private var working by mutableStateOf(false)
    private var saved by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private val calls = mutableListOf<String>()

    private fun show(pages: Int) = rule.setContent {
        DocScanTheme {
            SaveSheetContent(
                pageCount = pages, name = name, onName = { name = it }, format = format, onFormat = { format = it },
                working = working, saved = saved, error = error,
                onSave = { calls += "save" }, onShare = { calls += "share" }, onMore = { calls += "more" }, onDone = { calls += "done" },
            )
        }
    }

    private fun shown(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }

    @Test fun showsTheNameAndEveryAction() {
        show(3)
        rule.onNodeWithTag("save_sheet").assertExists()
        rule.onNodeWithText("Save 3 pages").assertExists()
        rule.onNodeWithText("Delivery note 4821").assertExists()
        rule.onNodeWithText("Save to phone").assertExists()
        click("save_go"); click("save_share"); click("save_more")
        assertEquals(listOf("save", "share", "more"), calls)
        rule.onNodeWithTag("save_name").performTextReplacement("Lease 2026")
        rule.waitForIdle()
        assertEquals("Lease 2026", name)
    }

    @Test fun onePageNeedsNoNumber() {
        show(1)
        rule.onNodeWithText("Save").assertExists()
    }

    @Test fun photosChangeTheMainButton() {
        show(1)
        click("save_photos")
        assertEquals(SaveFormat.PHOTOS, format)
        rule.onNodeWithText("Save to gallery").assertExists()
        rule.onNodeWithText("Save to phone").assertDoesNotExist()
        click("save_pdf")
        rule.onNodeWithText("Save to phone").assertExists()
    }

    @Test fun workingShowsTheSpinnerAndBlocksTaps() {
        show(2)
        working = true
        rule.waitUntil(5_000) { shown("saving") }
        rule.onNodeWithText("Saving…").assertExists()
        click("save_go"); click("save_share"); click("save_more"); click("save_photos")
        assertEquals(emptyList<String>(), calls)
        assertEquals(SaveFormat.PDF, format)
        working = false
        rule.waitUntil(5_000) { !shown("saving") }
        click("save_go")
        assertEquals(listOf("save"), calls)
    }

    @Test fun successShowsWhereItWentAndDone() {
        show(2)
        saved = true
        rule.waitUntil(5_000) { shown("save_done_state") }
        rule.onNodeWithText("Saved to Downloads").assertExists()
        rule.onNodeWithText("It is in your DocScan documents too.").assertExists()
        rule.onNodeWithTag("save_go").assertDoesNotExist()
        click("save_share"); click("save_done")
        assertEquals(listOf("share", "done"), calls)
        format = SaveFormat.PHOTOS
        rule.waitForIdle()
        rule.onNodeWithText("Saved to your gallery").assertExists()
    }

    @Test fun anErrorShowsAndTheButtonsStillWork() {
        show(2)
        error = "Could not save."
        rule.waitUntil(5_000) { shown("save_error") }
        rule.onNodeWithText("Could not save.").assertExists()
        rule.onNodeWithText("Delivery note 4821").assertExists()
        click("save_go"); click("save_share")
        assertEquals(listOf("save", "share"), calls)
    }

    @Config(qualifiers = "ar-w411dp-h891dp")
    @Test fun worksInArabic() {
        show(2)
        rule.onNodeWithText("حفظ صفحتين").assertExists()
        rule.onNodeWithText("حفظ على الهاتف").assertExists()
        click("save_photos")
        rule.onNodeWithText("حفظ في المعرض").assertExists()
        click("save_go")
        assertEquals(listOf("save"), calls)
        working = true
        rule.waitUntil(5_000) { shown("saving") }
        rule.onNodeWithText("جارٍ الحفظ…").assertExists()
        working = false
        saved = true
        rule.waitUntil(5_000) { shown("save_done_state") }
        rule.onNodeWithText("تم الحفظ في المعرض").assertExists()
        click("save_done")
        assertEquals(listOf("save", "done"), calls)
    }
}
