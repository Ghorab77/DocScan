package com.docscan.app

import android.app.Activity
import android.app.Instrumentation
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.anyIntent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.docscan.app.TestData.addDocument
import com.docscan.app.TestData.context
import com.docscan.app.TestData.document
import com.docscan.app.TestData.waitFor
import com.docscan.app.data.Tags
import com.docscan.app.image.Mark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Every screen, driven like a person would, in the device language (English or Arabic). */
@RunWith(AndroidJUnit4::class)
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun s(id: Int) = context.getString(id)
    private fun text(t: String): SemanticsNodeInteraction = rule.onAllNodesWithText(t).onFirst()
    private fun click(t: String) {
        waitText(t)
        runCatching { text(t).performScrollTo() } // rows below the screen edge, as a person would scroll
        text(t).performClick(); rule.waitForIdle()
    }
    private fun waitText(t: String, ms: Long = 20_000) =
        rule.waitUntil(ms) { rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() }
    private fun waitTag(tag: String, ms: Long = 20_000) =
        rule.waitUntil(ms) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun count(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().size

    /** Seeds a one-page document and opens it from the library. */
    private fun openNewDocument(tags: List<String> = emptyList()): Long {
        val id = addDocument(tags)
        waitTag("doc_card")
        rule.onAllNodesWithTag("doc_card").onFirst().performClick()
        waitTag("page_0")
        return id
    }

    @Test fun libraryShowsSearchesAndFiltersByTag() {
        addDocument(listOf(Tags.RECEIPTS))
        waitTag("doc_card")
        click(s(R.string.tag_receipts))
        assertEquals(1, count("doc_card"))
        click(s(R.string.tag_all))
        val search = rule.onAllNodes(hasSetTextAction()).onFirst()
        search.performTextInput("zzzz-no-such-document")
        rule.waitUntil(10_000) { count("doc_card") == 0 }
        search.performTextClearance()
        waitTag("doc_card")
    }

    @Test fun pageViewerRotateCropRedactTextDelete() {
        val id = openNewDocument()
        rule.onAllNodesWithTag("page_0").onFirst().performClick()

        // Rotate
        click(s(R.string.rotate))
        waitFor("page rotated") { document(id)!!.pages.first().rotation == 1 }

        // Crop: full page, apply
        click(s(R.string.crop))
        click(s(R.string.full_page))
        click(s(R.string.apply))
        waitText(s(R.string.rotate))

        // Redact: draw a box, done
        click(s(R.string.redact))
        waitText(s(R.string.done))
        rule.waitForIdle()
        Thread.sleep(1500) // page picture loads
        rule.onRoot().performTouchInput { swipe(center - Offset(150f, 150f), center + Offset(150f, 150f), 400) }
        click(s(R.string.done))
        waitFor("redaction saved") { Mark.listFromJson(document(id)!!.pages.first().markup).any { it.kind == Mark.Kind.REDACT } }

        // Text of this page, table tab, close
        waitText(s(R.string.text))
        click(s(R.string.text))
        click(s(R.string.tab_table))
        click(s(R.string.tab_text))
        click(s(R.string.close))

        // Delete the page (confirm in the dialog)
        click(s(R.string.delete))
        waitText(s(R.string.delete_page_q))
        rule.onAllNodesWithText(s(R.string.delete)).onLast().performClick()
        waitFor("page deleted") { document(id)?.pages.isNullOrEmpty() }
    }

    @Test fun signDrawsSavesAndPlacesASignature() {
        val id = openNewDocument()
        click(s(R.string.sign))
        waitText(s(R.string.sign_here))
        text(s(R.string.sign_here)).performTouchInput {
            swipe(centerLeft + Offset(-150f, 0f), centerRight + Offset(150f, 0f), 300)
        }
        click(s(R.string.save))
        click(s(R.string.done))
        waitFor("signature placed") { Mark.listFromJson(document(id)!!.pages.first().markup).any { it.kind == Mark.Kind.SIGN } }
    }

    @Test fun documentTextAndTableView() {
        openNewDocument()
        click(s(R.string.text))
        waitText(s(R.string.tab_table))
        click(s(R.string.tab_table))
        click(s(R.string.close))
        waitTag("page_0")
    }

    @Test fun reorderSheetOpensAndCloses() {
        openNewDocument()
        click(s(R.string.reorder))
        click(s(R.string.done))
        waitTag("page_0")
    }

    @Test fun exportScreenSharesEveryFormat() {
        Intents.init()
        try {
            intending(anyIntent()).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
            openNewDocument()
            click(s(R.string.export))
            val formats = listOf(
                R.string.format_pdf to R.string.share_pdf,
                R.string.format_images to R.string.share_images,
                R.string.format_text to R.string.share_text,
                R.string.format_excel to R.string.share_excel,
                R.string.format_word to R.string.share_word,
            )
            for ((label, share) in formats) {
                click(s(label))
                val before = Intents.getIntents().size
                click(s(share))
                rule.waitUntil(60_000) { Intents.getIntents().size > before }
            }
            assertTrue(Intents.getIntents().size >= formats.size)
        } finally {
            Intents.release()
        }
    }

    @Test fun settingsScreenShowsEverySection() {
        waitText(s(R.string.scan))
        rule.onAllNodesWithContentDescription(s(R.string.settings)).onFirst().performClick()
        for (section in listOf(R.string.section_scanning, R.string.section_text, R.string.section_privacy, R.string.section_backup)) {
            waitText(s(section).uppercase())
        }
        click(s(R.string.default_look))
        rule.onAllNodesWithText(s(R.string.filter_gray)).onLast().performClick()
        waitFor("default look saved") { TestData.repo.settings.defaultFilter == com.docscan.app.data.ScanFilter.GRAY }
        click(s(R.string.done))
        waitText(s(R.string.scan))
    }

    @Test fun languageSwitchInSettingsTurnsTheAppArabicRightToLeft() {
        try {
            waitText(s(R.string.scan))
            rule.onAllNodesWithContentDescription(s(R.string.settings)).onFirst().performClick()
            click(s(R.string.language))
            click("العربية")
            waitText("الإعدادات", 30_000) // Settings title in Arabic
            rule.waitForIdle()
            assertEquals(android.view.View.LAYOUT_DIRECTION_RTL, rule.activity.resources.configuration.layoutDirection)
            assertEquals("ar", AppLanguage.current(rule.activity))

            click("اللغة")
            click("English")
            waitText("Settings", 30_000)
            rule.waitForIdle()
            assertEquals(android.view.View.LAYOUT_DIRECTION_LTR, rule.activity.resources.configuration.layoutDirection)
        } finally {
            rule.runOnUiThread { AppLanguage.set(rule.activity, "") }
        }
    }
}
