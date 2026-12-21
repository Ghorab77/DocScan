package com.docscan.app

import org.robolectric.shadows.ShadowLog
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.data.AppDatabase
import com.docscan.app.data.KeptScan
import com.docscan.app.data.NewPage
import com.docscan.app.data.Repository
import com.docscan.app.data.ScanFilter
import com.docscan.app.ocr.OcrLine
import com.docscan.app.ocr.toJson
import com.docscan.app.ui.AppViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The whole app on Robolectric with two drawn documents: opens the main screens, uses them, and keeps a
 * picture of each in build/screens (published next to the APK as DocScan-screens.zip).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class WholeScreensTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val repo get() = Repository.get(app)

    /** The repository and database are single instances: give this test its own, and leave none behind. */
    private fun forget() = listOf(Repository::class.java, AppDatabase::class.java).forEach { c ->
        c.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    }

    @Before fun fill() {
        forget()
        // No models here: no text reading, page finding or turning.
        repo.settings.apply { welcomeSeen = true; autoOcr = false; autoRotate = false; autoCrop = false; autoClean = false }
        add("Electricity bill", listOf("Electricity bill", "Account 4471", "Total 1250"))
        add("فاتورة المياه", listOf("إيصال رقم ٤٤٧١", "المجموع ١٢٥٠"))
    }

    @After fun leave() = forget()

    /** The screen being driven, so a failure can say which screens the app had open. */
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun page(lines: List<String>): Bitmap = Bitmap.createBitmap(900, 1270, Bitmap.Config.ARGB_8888).also { b ->
        val canvas = Canvas(b)
        canvas.drawColor(Color.WHITE)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 64f }
        lines.forEachIndexed { i, line -> canvas.drawText(line, 80f, 160f + i * 120f, ink) }
        ink.color = Color.LTGRAY
        for (i in 0 until 12) canvas.drawRect(80f, 560f + i * 52f, 820f - (i % 3) * 120f, 576f + i * 52f, ink)
    }

    private fun add(title: String, lines: List<String>) = runBlocking {
        val id = repo.addPages(null, listOf(NewPage(repo.saveCapture(page(lines)), null)), filter = ScanFilter.ORIGINAL, title = title)!!
        val read = lines.mapIndexed { i, l -> OcrLine(l, 0.1f, 0.1f + i * 0.1f, 0.6f, if (i == 0) 0.06f else 0.04f) }
        AppDatabase.get(app).dao().setPageText(repo.document(id)!!.pages.single().id, lines.joinToString("\n"), read.toJson())
    }

    private fun shown(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun wait(text: String) { rule.waitUntil(20_000) { shown(text) }; rule.waitForIdle() }
    private fun there(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    /** Says what was on screen, and what the app logged, when [tag] never shows. */
    private fun come(tag: String, ms: Long = 60_000) {
        runCatching { rule.waitUntil(ms) { there(tag) } }.onFailure {
            val texts = rule.onAllNodes(hasText("", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
                .flatMap { n -> n.config.getOrElse(SemanticsProperties.Text) { emptyList() } }.joinToString(" / ") { t -> t.text }
            val log = ShadowLog.getLogsForTag("DocScan").joinToString(" / ") { l -> "${l.msg} ${l.throwable ?: ""}" }
            // What the background threads are busy with: a stuck one shows here.
            val busy = Thread.getAllStackTraces().filterKeys { k -> k.name.startsWith("DefaultDispatcher") }.values
                .mapNotNull { st -> st.firstOrNull { f -> "docscan" in f.className }?.let { f -> "${st.first().methodName} < ${f.fileName}:${f.lineNumber}" } }
            // The app's own screen stack: tells a Back that was lost from a screen that was opened twice.
            val screens = runCatching {
                var said = ""
                scenario?.onActivity { a -> ViewModelProvider(a)[AppViewModel::class.java].let { vm -> said = "${vm.stack.toList()}, tab ${vm.tab}, searching ${vm.searching}" } }
                said
            }.getOrElse { e -> "unknown (${e.javaClass.simpleName})" }
            throw AssertionError("$tag did not show (${it.javaClass.simpleName}: ${it.message?.take(120)}); screens: $screens; log: $log; busy: $busy; on screen: ${texts.take(200)}")
        }
    }
    /** The one page of a document is read from its file a moment after the screen shows. */
    private fun waitPage() {
        rule.waitUntil(20_000) { rule.onAllNodesWithContentDescription(app.getString(R.string.page_n, 1)).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }
    private fun waitTag(tag: String) { come(tag); rule.waitForIdle() }
    private fun tapTag(tag: String) { waitTag(tag); rule.onAllNodesWithTag(tag).onFirst().performClick(); rule.waitForIdle() }
    private fun back(s: ActivityScenario<MainActivity>) { s.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun tap(text: String) { wait(text); rule.onAllNodesWithText(text).onFirst().performClick(); rule.waitForIdle() }

    /** Every window (the screen and a sheet over it) drawn into one picture. */
    private fun picture(scenario: ActivityScenario<MainActivity>, name: String) = scenario.onActivity { activity ->
        val screen = activity.window.decorView
        val out = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        for (view in WindowInspector.getGlobalWindowViews()) {
            val params = view.layoutParams as? WindowManager.LayoutParams
            if (params != null && view !== screen && params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) canvas.drawColor(0x66000000)
            view.draw(canvas)
        }
        File("build/screens").apply { mkdirs() }.let { dir -> File(dir, "$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private fun walk(lang: String): Unit = ActivityScenario.launch(MainActivity::class.java).use { s ->
        scenario = s
        fun text(id: Int): String { var t = ""; s.onActivity { t = it.getString(id) }; return t }
        wait("Electricity bill")
        picture(s, "$lang-1-home")

        // Typed without the hamza and with plain digits; the page has both.
        tapTag("home_search")
        waitTag("search_field")
        rule.onAllNodesWithTag("search_field").onFirst().performTextInput("ايصال رقم 4471")
        rule.waitUntil(20_000) { shown("فاتورة المياه") && !shown("Electricity bill") }
        picture(s, "$lang-2-search")
        tap("فاتورة المياه")
        waitTag("doc_share")
        waitPage()
        picture(s, "$lang-3-document")

        tapTag("doc_title")
        wait(text(R.string.rename))
        val name = s.let { var t = ""; it.onActivity { a -> t = a.getString(R.string.use_name, "إيصال رقم ٤٤٧١") }; t }
        picture(s, "$lang-4-rename")
        tap(name)
        tap(text(R.string.save))
        wait("إيصال رقم ٤٤٧١")

        tapTag("doc_share")
        waitTag("share_sheet")
        picture(s, "$lang-5-share")
        rule.onAllNodesWithTag("share_options").onFirst().performScrollTo()
        tapTag("share_options")
        wait(text(R.string.page_size))
        rule.onAllNodesWithText(text(R.string.page_size)).onFirst().performScrollTo()
        tap("A4")
        picture(s, "$lang-6-export")
        // One step at a time: Back from the options is the document again, and Back from there is Home.
        back(s)
        waitTag("doc_share")
        back(s)

        tapTag("tab_FILES")
        waitTag("files_tags")
        picture(s, "$lang-7-files")
        tapTag("tab_TOOLS")
        wait(text(R.string.to_word))
        picture(s, "$lang-8-tools")
        tapTag("tab_SETTINGS")
        wait(text(R.string.privacy_title))
        picture(s, "$lang-9-settings")
        // Back from another tab is Home, not the way out.
        back(s)
        waitTag("home_scan")
        Unit
    }

    /** First start: the four slides, then the made-up page through the whole scan without a camera. */
    private fun firstTime(lang: String): Unit {
        repo.settings.welcomeSeen = false
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            scenario = s
            waitTag("welcome")
            picture(s, "$lang-w1")
            for (n in 2..4) { tapTag("welcome_next"); rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle(); picture(s, "$lang-w$n") }
            tapTag("welcome_sample")
            come("edges_next")
            // The photo is read into the editor a moment later.
            rule.waitUntil(60_000) { rule.onAllNodesWithContentDescription(app.getString(R.string.corner_top_left)).fetchSemanticsNodes().isNotEmpty() }
            assertEquals("the sample's edges are found, also with Auto-crop off", false, shown(app.getString(R.string.no_page_found)))
            picture(s, "$lang-c1-edges")
            tapTag("edges_next")
            come("review_save")
            rule.mainClock.advanceTimeBy(1_500)
            assertEquals("a drawn page is never called blurry", false, shown(app.getString(R.string.cam_blurry_title)))
            picture(s, "$lang-c2-result")
            if (lang != "small") {
                // Straight to the gallery: a message says how it went, and the page stays to be saved.
                org.robolectric.shadows.ShadowToast.reset()
                org.robolectric.Robolectric.setupContentProvider(FakeGallery::class.java, "media")
                tapTag("review_gallery")
                // The test holds the main thread, so work waiting for that thread is let through here.
                rule.waitUntil(60_000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); org.robolectric.shadows.ShadowToast.shownToastCount() > 0 }
                rule.waitForIdle()
                val said = org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
                assertEquals("said: $said", app.resources.getQuantityString(R.plurals.saved_to_photos, 1, 1).take(6), said.take(6))
                val saved = android.graphics.BitmapFactory.decodeFile(FakeGallery.saved!!.path)
                assertEquals("a whole page came out: ${saved?.width} x ${saved?.height}", true, saved != null && saved.height > 1000)
            }
            tapTag("review_save")
            waitTag("page_0")
            waitPage()
            picture(s, "$lang-c3-saved")
        }
        assertEquals(true, repo.settings.welcomeSeen)
        assertEquals(3, runBlocking { AppDatabase.get(app).dao().allDocuments().size })
    }

    @Test fun theFirstStartInEnglish() = firstTime("en")

    @Config(qualifiers = "ar-ldrtl-w411dp-h891dp-xhdpi")
    @Test fun theFirstStartInArabic() = firstTime("ar")

    @Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 1.5f)
    @Test fun theFirstStartOnASmallPhoneWithLargeText() = firstTime("small")

    @Test fun everydayUseInEnglish() = walk("en")

    @Config(qualifiers = "ar-ldrtl-w411dp-h891dp-xhdpi")
    @Test fun everydayUseInArabic() = walk("ar")

    @Config(fontScale = 1.5f)
    @Test fun everydayUseWithLargeText() = walk("large")

    @Test fun aScanCutOffIsOfferedBack() {
        val photo = repo.saveCapture(page(listOf("Lease")))
        KeptScan.write(repo.captureDir(), KeptScan(null, listOf("DOCUMENT"), listOf(NewPage(photo, null))))
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            wait(app.getString(R.string.left_title))
            picture(s, "en-6-continue")
            tap(app.getString(R.string.cap_discard))
            rule.waitUntil(20_000) { !shown(app.getString(R.string.left_title)) }
        }
        assertEquals(false, photo.exists())
        assertNull(KeptScan.read(repo.captureDir()))
    }
}

/** Stands in for the phone's gallery: keeps the last picture written to it. */
class FakeGallery : android.content.ContentProvider() {
    companion object { var saved: File? = null }
    override fun onCreate() = true
    override fun insert(uri: android.net.Uri, values: android.content.ContentValues?): android.net.Uri = android.content.ContentUris.withAppendedId(uri, 1)
    override fun openFile(uri: android.net.Uri, mode: String): android.os.ParcelFileDescriptor {
        val file = File.createTempFile("gallery", ".jpg").also { saved = it }
        return android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_WRITE)
    }
    override fun update(uri: android.net.Uri, values: android.content.ContentValues?, selection: String?, args: Array<String>?) = 1
    override fun delete(uri: android.net.Uri, selection: String?, args: Array<String>?) = 1
    override fun getType(uri: android.net.Uri) = "image/jpeg"
    override fun query(uri: android.net.Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): android.database.Cursor? = null
}
