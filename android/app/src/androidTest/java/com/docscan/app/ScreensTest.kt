package com.docscan.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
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
    val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(Welcome()).around(rule)

    private fun s(id: Int) = context.getString(id)
    private fun text(t: String): SemanticsNodeInteraction = rule.onAllNodesWithText(t).onFirst()
    /** The app's "Working" cover takes every tap on purpose: a person waits for it, and so does the test. */
    private fun settled(ms: Long = 120_000) =
        rule.waitUntil(ms) { rule.onAllNodesWithTag("progress").fetchSemanticsNodes().isEmpty() }
    private fun click(t: String) {
        waitText(t)
        settled()
        runCatching { text(t).performScrollTo() } // rows below the screen edge, as a person would scroll
        text(t).performClick(); rule.waitForIdle()
    }
    private fun waitText(t: String, ms: Long = 20_000) =
        rule.waitUntil(ms) { rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() }
    private fun waitTag(tag: String, ms: Long = 20_000) =
        rule.waitUntil(ms) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun clickTag(tag: String) { waitTag(tag); settled(); rule.onAllNodesWithTag(tag).onFirst().performClick(); rule.waitForIdle() }
    /** One row of the open document's menu. */
    private fun menu(id: Int) {
        rule.onAllNodesWithContentDescription(s(R.string.more)).onFirst().performClick()
        click(s(id))
    }
    /** From the open document to the screen with every export choice. */
    private fun openExport() {
        clickTag("doc_share")
        waitTag("share_options")
        rule.onAllNodesWithTag("share_options").onFirst().performScrollTo()
        clickTag("share_options")
        waitText(s(R.string.page_size))
    }
    /** Every text on screen (all windows), for failure messages. */
    private fun screenText(): String = rule.onAllNodes(hasText("", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
        .flatMap { it.config.getOrElse(SemanticsProperties.Text) { emptyList() } }.joinToString(" | ") { it.text }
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
        waitTag("doc_card") // recent documents on Home
        clickTag("tab_FILES")
        waitTag("doc_card")
        clickTag("files_tags")
        click(s(R.string.tag_receipts))
        rule.waitUntil(10_000) { count("doc_card") == 1 }
        clickTag("files_tags")
        click(s(R.string.tag_ids))
        rule.waitUntil(10_000) { count("doc_card") == 0 }
        clickTag("files_tags")
        click(s(R.string.tag_all))
        clickTag("files_search")
        waitTag("search_field")
        val search = rule.onAllNodesWithTag("search_field").onFirst()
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
        click(s(R.string.edges_whole))
        click(s(R.string.apply))
        waitText(s(R.string.rotate), 60_000) // Apply waits for the photo to load: slow phones need longer than 20 s

        // Redact (under More): draw a box, done
        click(s(R.string.more_tools))
        click(s(R.string.redact))
        waitText(s(R.string.done))
        rule.waitForIdle()
        waitTag("markup_canvas", 60_000) // the page picture is drawn once it has loaded (slow phones take longer than a fixed wait)
        rule.waitForIdle()
        rule.onRoot().performTouchInput { swipe(center - Offset(150f, 150f), center + Offset(150f, 150f), 400) }
        click(s(R.string.done))
        waitFor("redaction saved", seconds = 120) { Mark.listFromJson(document(id)!!.pages.first().markup).any { it.kind == Mark.Kind.REDACT } }

        // Text of this page, table tab, close
        click(s(R.string.more_tools))
        click(s(R.string.text))
        click(s(R.string.tab_table))
        click(s(R.string.tab_text))
        click(s(R.string.close))

        // Delete the page (under More; confirm in the sheet)
        click(s(R.string.more_tools))
        click(s(R.string.delete))
        waitText(s(R.string.delete_page_q))
        rule.onAllNodesWithText(s(R.string.delete)).onLast().performClick()
        waitFor("page deleted") { document(id)?.pages.isNullOrEmpty() }
    }

    @Test fun signDrawsSavesAndPlacesASignature() {
        val id = openNewDocument()
        menu(R.string.sign)
        // Draw on the pad; if a phone took the swipe as a dismiss, open the pad again and redraw.
        for (attempt in 1..3) {
            waitText(s(R.string.sign_here))
            waitTag("signature_pad")
            rule.onAllNodesWithTag("signature_pad").onFirst().performTouchInput {
                swipe(centerLeft + Offset(width * 0.15f, 0f), centerRight - Offset(width * 0.15f, height * 0.2f), 500)
            }
            rule.waitForIdle()
            val inked = runCatching {
                rule.waitUntil(5_000) {
                    rule.onAllNodesWithText(s(R.string.sign_here)).fetchSemanticsNodes().isEmpty() &&
                        rule.onAllNodesWithTag("signature_pad").fetchSemanticsNodes().isNotEmpty()
                }
            }.isSuccess
            if (inked) break
            if (rule.onAllNodesWithTag("signature_pad").fetchSemanticsNodes().isEmpty()) menu(R.string.sign)
        }
        runCatching { click(s(R.string.save)) }.onFailure { throw AssertionError("Save not on screen; visible text: ${screenText()}", it) }
        runCatching { click(s(R.string.done)) }.onFailure { throw AssertionError("Done not on screen after Save; visible text: ${screenText()}", it) }
        waitFor("signature placed") { Mark.listFromJson(document(id)!!.pages.first().markup).any { it.kind == Mark.Kind.SIGN } }
    }

    @Test fun documentTextAndTableView() {
        openNewDocument()
        menu(R.string.text)
        waitText(s(R.string.tab_table))
        click(s(R.string.tab_table))
        click(s(R.string.close))
        waitTag("page_0")
    }

    @Test fun reorderSheetOpensAndCloses() {
        val id = openNewDocument()
        kotlinx.coroutines.runBlocking {
            TestData.repo.addPages(id, listOf(com.docscan.app.data.NewPage(TestData.repo.saveCapture(TestData.photo()), null)))
        }
        waitTag("page_1")
        menu(R.string.reorder)
        click(s(R.string.done))
        waitTag("page_0")
    }

    @Test fun exportScreenSharesEveryFormat() {
        Intents.init()
        try {
            intending(anyIntent()).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
            openNewDocument()
            openExport()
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

    @Test fun shareSheetSendsPdfAndWord() {
        Intents.init()
        try {
            intending(anyIntent()).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
            openNewDocument()
            for (row in listOf("share_pdf", "share_word")) {
                clickTag("doc_share")
                waitTag(row)
                rule.onAllNodesWithTag(row).onFirst().performScrollTo()
                val before = Intents.getIntents().size
                clickTag(row)
                rule.waitUntil(120_000) { Intents.getIntents().size > before }
                rule.waitUntil(10_000) { count("share_sheet") == 0 }
            }
        } finally {
            Intents.release()
        }
    }

    @Test fun aToolAsksForTheDocumentItWorksOn() {
        addDocument()
        waitTag("doc_card")
        clickTag("tab_TOOLS")
        click(s(R.string.merge)) // needs a document: choose the only one
        clickTag("pick_doc")
        click(s(R.string.w_next))
        waitText(s(R.string.merge_with))
    }

    @Test fun saveToPhoneOpensTheSaveDialogAndWritesThePdf() {
        // Stands in for the place the person picks in the system Save dialog.
        val target = java.io.File(context.filesDir, "save-to-phone-${System.currentTimeMillis()}.pdf").apply { delete() }
        Intents.init()
        try {
            intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(target)))
            )
            openNewDocument()
            openExport()
            waitTag("save_to_phone")
            rule.onAllNodesWithTag("save_to_phone").onFirst().performClick()
            rule.waitUntil(20_000) { Intents.getIntents().any { it.action == Intent.ACTION_CREATE_DOCUMENT } }
            val asked = Intents.getIntents().last { it.action == Intent.ACTION_CREATE_DOCUMENT }
            assertEquals("application/pdf", asked.type)
            assertTrue("file name: ${asked.getStringExtra(Intent.EXTRA_TITLE)}", asked.getStringExtra(Intent.EXTRA_TITLE).orEmpty().endsWith(".pdf"))
            waitFor("PDF written to the chosen place", 60, { "size ${target.length()}" }) { target.length() > 4 }
            assertEquals("%PDF", String(target.readBytes().copyOf(4), Charsets.US_ASCII))
        } finally {
            Intents.release()
            target.delete()
        }
    }

    @Test fun settingsScreenShowsEverySection() {
        clickTag("tab_SETTINGS")
        for (section in listOf(R.string.section_scanning, R.string.section_text, R.string.section_privacy, R.string.section_backup)) {
            waitText(s(section))
        }
        click(s(R.string.default_look))
        rule.onAllNodesWithText(s(R.string.filter_gray)).onLast().performClick()
        waitFor("default look saved") { TestData.repo.settings.defaultFilter == com.docscan.app.data.ScanFilter.GRAY }
        clickTag("tab_HOME")
        waitTag("home_scan")
    }

    @Test fun languageSwitchInSettingsTurnsTheAppArabicRightToLeft() {
        try {
            clickTag("tab_SETTINGS")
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

    @Test fun adjustSheetChangesBrightnessAndContrast() {
        val id = openNewDocument()
        rule.onAllNodesWithTag("page_0").onFirst().performClick()
        click(s(R.string.adjust))
        waitTag("brightness")
        rule.onAllNodesWithTag("brightness").onFirst().performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
        rule.onAllNodesWithTag("contrast").onFirst().performSemanticsAction(SemanticsActions.SetProgress) { it(-20f) }
        rule.waitForIdle()
        rule.onAllNodesWithTag("adjust_done").onFirst().performClick()
        waitFor("adjustments saved") {
            val p = document(id)!!.pages.first()
            p.brightness == 40 && p.contrast == -20
        }
    }

    @Test fun exportWithWatermark() {
        Intents.init()
        try {
            intending(anyIntent()).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
            openNewDocument()
            openExport()
            waitTag("watermark_switch")
            rule.onAllNodesWithTag("watermark_switch").onFirst().performScrollTo().performClick()
            waitTag("watermark_field")
            rule.onAllNodesWithTag("watermark_field").onFirst().performTextInput("DRAFT مسودة")
            val before = Intents.getIntents().size
            click(s(R.string.share_pdf))
            rule.waitUntil(60_000) { Intents.getIntents().size > before }
        } finally {
            Intents.release()
        }
    }

    @Test fun documentMenuHasPrint() {
        openNewDocument()
        rule.onAllNodesWithContentDescription(s(R.string.more)).onFirst().performClick()
        waitText(s(R.string.print))
        rule.onAllNodesWithText(s(R.string.save_to_photos)).onFirst().assertExists()
    }

    @Test fun importMenuOffersPhotosAndPdf() {
        waitText(s(R.string.home_photos))
        waitText(s(R.string.home_pdf))
        clickTag("tab_FILES")
        waitText(s(R.string.files_import))
        waitText(s(R.string.import_photos))
    }

    @Test fun foldersCreateOpenAndHoldADocument() {
        val id = addDocument()
        clickTag("tab_FILES")
        waitTag("doc_card")
        click(s(R.string.new_folder))
        waitTag("folder_name")
        rule.onAllNodesWithTag("folder_name").onFirst().performTextInput("Work")
        // The keyboard is still rising and lifts the sheet (imePadding) while the test goes on:
        // a tap by position can miss the moving button or land on the scrim. Use the button's own click.
        waitText(s(R.string.save))
        settled()
        rule.onAllNodesWithText(s(R.string.save)).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        runCatching { waitText(s(R.string.folder_empty)) } // the new folder is open and empty
            .onFailure { throw AssertionError("New folder not opened after Save; visible text: ${screenText()}", it) }
        clickTag("folder_back")                       // back to the main list
        rule.onAllNodesWithTag("doc_card").onFirst().performClick()
        waitTag("page_0")
        rule.onAllNodesWithContentDescription(s(R.string.more)).onFirst().performClick()
        click(s(R.string.move_to_folder))
        click("Work")
        waitFor("document in the folder") { document(id)!!.document.folder == "Work" }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitTag("folder_tile")
        rule.waitUntil(10_000) { count("doc_card") == 0 } // not in the main list any more
        rule.onAllNodesWithTag("folder_tile").onFirst().performClick()
        waitTag("doc_card")
        assertEquals(1, count("doc_card"))
    }

    @Test fun selectedPagesBecomeANewDocument() {
        val id = openNewDocument()
        kotlinx.coroutines.runBlocking {
            TestData.repo.addPages(id, listOf(com.docscan.app.data.NewPage(TestData.repo.saveCapture(TestData.photo()), null)))
        }
        waitTag("page_1")
        rule.onAllNodesWithContentDescription(s(R.string.more)).onFirst().performClick()
        click(s(R.string.select_pages))
        rule.onAllNodesWithTag("page_1").onFirst().performClick()
        waitText(context.getString(R.string.n_selected, 1))
        click(s(R.string.new_document))
        waitFor("new document with one page") {
            val all = kotlinx.coroutines.runBlocking { com.docscan.app.data.AppDatabase.get(context).dao().allDocuments() }
            all.size == 2 && all.any { it.document.id != id && it.pages.size == 1 }
        }
        assertEquals(2, document(id)!!.pages.size)
    }

    @Test fun collageFromSelectedPages() {
        val id = openNewDocument()
        kotlinx.coroutines.runBlocking {
            TestData.repo.addPages(id, listOf(com.docscan.app.data.NewPage(TestData.repo.saveCapture(TestData.photo()), null)))
        }
        waitTag("page_1")
        rule.onAllNodesWithContentDescription(s(R.string.more)).onFirst().performClick()
        click(s(R.string.select_pages))
        click(s(R.string.select_all))
        click(s(R.string.collage))
        waitFor("collage page added", 60) { document(id)!!.pages.size == 3 }
    }

    @Test fun mergeTwoDocumentsFromTheMenu() {
        val other = addDocument()
        val id = openNewDocument()
        rule.onAllNodesWithContentDescription(s(R.string.more)).onFirst().performClick()
        click(s(R.string.merge_with))
        waitTag("pick_doc")
        rule.onAllNodesWithTag("pick_doc").onFirst().performClick()
        click(s(R.string.merge))
        waitFor("merged") { document(id)!!.pages.size == 2 && document(other) == null }
    }

    @Test fun whiteOutBrushPaintsOnThePage() {
        val id = openNewDocument()
        rule.onAllNodesWithTag("page_0").onFirst().performClick()
        click(s(R.string.more_tools))
        click(s(R.string.redact))
        waitTag("tool_whiteout")
        rule.onAllNodesWithTag("tool_whiteout").onFirst().performClick()
        rule.waitForIdle()
        waitTag("markup_canvas", 60_000) // the page picture is drawn once it has loaded (slow phones take longer than a fixed wait)
        rule.waitForIdle()
        rule.onRoot().performTouchInput { swipe(center - Offset(120f, 0f), center + Offset(120f, 60f), 500) }
        click(s(R.string.undo))
        rule.onRoot().performTouchInput { swipe(center - Offset(120f, 0f), center + Offset(120f, 60f), 500) }
        click(s(R.string.done))
        waitFor("white-out saved", seconds = 120) { Mark.listFromJson(document(id)!!.pages.first().markup).any { it.kind == Mark.Kind.ERASE } }
    }

    @Test fun documentMenuSavesToPhotos() {
        TestData.allowGalleryWrites()
        val prefix = "MenuSave" + System.currentTimeMillis()
        val id = openNewDocument()
        kotlinx.coroutines.runBlocking { TestData.repo.rename(id, prefix) }
        try {
            rule.onAllNodesWithContentDescription(s(R.string.more)).onFirst().performClick()
            click(s(R.string.save_to_photos))
            waitFor("page in the gallery", 30, { TestData.galleryDump(prefix) }) { TestData.galleryCount(prefix) == 1 }
        } finally {
            TestData.galleryDelete(prefix)
        }
    }
}
