package com.docscan.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.docscan.app.TestData.ARABIC
import com.docscan.app.TestData.ENGLISH
import com.docscan.app.TestData.PAPER
import com.docscan.app.TestData.addDocument
import com.docscan.app.TestData.bestMatch
import com.docscan.app.TestData.context
import com.docscan.app.TestData.document
import com.docscan.app.TestData.repo
import com.docscan.app.TestData.waitFor
import com.docscan.app.TestData.waitForOcr
import com.docscan.app.data.ScanFilter
import com.docscan.app.data.Tags
import com.docscan.app.data.WrongPasswordException
import com.docscan.app.export.DocxWriter
import com.docscan.app.export.ExportFormat
import com.docscan.app.export.ExportOptions
import com.docscan.app.export.Exporter
import com.docscan.app.export.Quality
import com.docscan.app.export.Table
import com.docscan.app.export.TableExtractor
import com.docscan.app.export.XlsxWriter
import com.docscan.app.image.Composer
import com.docscan.app.image.Geometry
import com.docscan.app.image.Mark
import com.docscan.app.image.Quad
import com.docscan.app.ocr.OcrEngine
import com.docscan.app.ocr.OcrLine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.abs

/** Every feature, checked through the app's own code with pictures made in the test. */
@RunWith(AndroidJUnit4::class)
class FunctionsTest {

    private fun rendered(id: Long): Bitmap {
        val page = document(id)!!.orderedPages.first()
        return BitmapFactory.decodeFile(repo.store.rendered(page.id).path)!!
    }

    private fun exportFile(ext: String): File =
        // Each export has its own folder: the newest one is this export's.
        File(context.cacheDir, "exports").walk().filter { it.isFile && it.name.endsWith(".$ext") }.maxBy { it.parentFile!!.name.toLong() }

    // ---- Page finding, crop, book split

    @Test fun findsThePageInAPhoto() {
        val quad = Geometry.detect(TestData.photo())
        assertNotNull("No page found in the test photo", quad)
        for (i in 0 until 8) {
            assertTrue("Corner value $i: found ${quad!!.c[i]}, expected ${PAPER[i]}", abs(quad.c[i] - PAPER[i]) < 0.04f)
        }
    }

    @Test fun findsNothingInAnEmptyPhoto() {
        val empty = Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(60, 60, 60)) }
        assertNull(Geometry.detect(empty))
    }

    @Test fun cropStraightensThePage() {
        val page = Geometry.warp(TestData.photo(), Quad(PAPER.copyOf()), 1600)
        assertTrue("Page should be portrait: ${page.width}x${page.height}", page.height > page.width)
        // Corners of the result are paper (light), not table (dark).
        for ((x, y) in listOf(8 to 8, page.width - 8 to 8, 8 to page.height - 8, page.width - 8 to page.height - 8)) {
            val c = page.getPixel(x, y)
            assertTrue("Pixel at $x,$y is dark: ${Integer.toHexString(c)}", Color.red(c) > 180)
        }
    }

    @Test fun flattenWithCurvedEdgesWorks() {
        val q = Quad(PAPER.copyOf())
        val mids = q.straightMids().also { it[1] -= 0.02f; it[5] += 0.02f } // bowed top and bottom
        val page = Geometry.warp(TestData.photo(), Quad(PAPER.copyOf(), mids), 1600)
        assertTrue(page.width > 100 && page.height > 100)
    }

    @Test fun bookModeSplitsInTwoPages() {
        val (left, right) = Quad(PAPER.copyOf()).splitVertical()
        assertEquals(PAPER[0], left.c[0], 0.001f)
        assertEquals(PAPER[2], right.c[2], 0.001f)
        assertEquals(left.c[2], right.c[0], 0.001f) // they meet in the middle
        assertTrue(left.c[2] > PAPER[0] && left.c[2] < PAPER[2])
    }

    @Test fun cropCornersAreSavedAndRead() {
        val q = Quad(PAPER.copyOf(), Quad(PAPER.copyOf()).straightMids())
        val back = Quad.fromJson(q.toJson())!!
        assertTrue(back.c.contentEquals(q.c))
        assertTrue(back.m!!.contentEquals(q.m!!))
    }

    // ---- ID card and Long page

    @Test fun idCardFrontAndBackOnOneA4Page() {
        val card = Bitmap.createBitmap(856, 540, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val page = Composer.idCardPage(card, card)
        assertEquals(1.414f, page.height.toFloat() / page.width, 0.02f)
        val one = Composer.idCardPage(card, null)
        assertEquals(page.width, one.width)
    }

    @Test fun longPageStitchesOverlappingShots() {
        val tall = TestData.tallPattern()
        val a = Bitmap.createBitmap(tall, 0, 0, tall.width, 1800)
        val b = Bitmap.createBitmap(tall, 0, 1200, tall.width, 1800)
        val joined = Composer.stitch(listOf(a, b))
        assertTrue("Stitched height ${joined.height}, expected about 3000", abs(joined.height - 3000) < 200)
    }

    // ---- Text recognition (Arabic + English)

    @Test fun readsEnglishText() {
        val lines = OcrEngine.get(context).recognize(TestData.textPage(ENGLISH))
        val text = lines.joinToString("\n") { it.text }
        assertTrue("Nothing read", lines.isNotEmpty())
        for (word in listOf("INVOICE", "TOTAL", "1250")) {
            assertTrue("'$word' not found in:\n$text", bestMatch(text.uppercase(), word) >= 0.75f)
        }
    }

    @Test fun readsArabicText() {
        val lines = OcrEngine.get(context).recognize(TestData.textPage(ARABIC, rtl = true))
        val text = lines.joinToString("\n") { it.text }
        assertTrue("Nothing read", lines.isNotEmpty())
        for (word in listOf("فاتورة", "المجموع", "ضريبة")) {
            assertTrue("'$word' not found in:\n$text", bestMatch(text, word) >= 0.6f)
        }
    }

    @Test fun scannedPageIsReadAndTaggedAsReceipt() {
        val id = addDocument()
        val doc = waitForOcr(id)
        val text = doc.allText
        assertTrue("No text on the scanned page", text.isNotBlank())
        waitFor("receipt tag (text was:\n$text)", 20) { Tags.RECEIPTS in document(id)!!.document.tagList }
    }

    // ---- Tables, Excel, Word

    private fun grid(cells: List<List<String>>): List<OcrLine> = cells.flatMapIndexed { r, row ->
        row.mapIndexed { c, t -> OcrLine(t, 0.1f + c * 0.3f, 0.1f + r * 0.08f, 0.15f, 0.04f) }
    }

    @Test fun findsATable() {
        val table = TableExtractor.extract(grid(listOf(listOf("Item", "Qty", "Price"), listOf("Pens", "2", "10"), listOf("Paper", "5", "40"))))
        assertNotNull(table)
        assertEquals(3, table!!.rows.size)
        assertEquals(listOf("Item", "Qty", "Price"), table.rows[0])
        assertEquals(false, table.rtl)
    }

    @Test fun arabicTableKeepsRightToLeftOrder() {
        // Read on paper from right to left: الصنف | الكمية | السعر
        val table = TableExtractor.extract(grid(listOf(listOf("السعر", "الكمية", "الصنف"), listOf("١٠", "٢", "أقلام"))))
        assertNotNull(table)
        assertTrue(table!!.rtl)
        assertEquals("الصنف", table.rows[0][0])
    }

    @Test fun writesExcelFile() {
        val out = File(context.cacheDir, "t.xlsx")
        XlsxWriter.write(out, listOf("Page 1" to Table(listOf(listOf("A", "ب"), listOf("1", "٢")), true)))
        ZipFile(out).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertTrue(names.toString(), "[Content_Types].xml" in names && names.any { it.startsWith("xl/worksheets/") })
            val sheet = zip.getInputStream(zip.getEntry(names.first { it.startsWith("xl/worksheets/") })).reader().readText()
            assertTrue(sheet.contains("ب") && sheet.contains("rightToLeft=\"1\""))
        }
    }

    @Test fun writesWordFile() {
        val out = File(context.cacheDir, "t.docx")
        DocxWriter.write(out, "Test", listOf("Page 1" to listOf("Hello", "مرحبا بكم")))
        ZipFile(out).use { zip ->
            val body = zip.getInputStream(zip.getEntry("word/document.xml")).reader().readText()
            assertTrue(body.contains("Hello") && body.contains("مرحبا بكم") && body.contains("w:bidi"))
        }
    }

    // ---- Editing a page: filters, rotate, crop, redact, sign

    @Test fun filtersChangeThePage() = runBlocking {
        val id = addDocument()
        val page = document(id)!!.orderedPages.first()
        repo.setFilter(page, ScanFilter.GRAY)
        val gray = rendered(id)
        val c = gray.getPixel(gray.width / 2, gray.height / 3)
        assertTrue("Gray page has colour", abs(Color.red(c) - Color.blue(c)) < 6)
        assertEquals(ScanFilter.GRAY, document(id)!!.orderedPages.first().scanFilter)
        for (f in ScanFilter.entries) {
            repo.setFilter(document(id)!!.orderedPages.first(), f)
            assertEquals(f, document(id)!!.orderedPages.first().scanFilter)
        }
    }

    private fun meanLuma(b: Bitmap): Double {
        var sum = 0L; var n = 0
        for (y in 0 until b.height step 8) for (x in 0 until b.width step 8) {
            val c = b.getPixel(x, y); sum += (Color.red(c) + Color.green(c) + Color.blue(c)) / 3; n++
        }
        return sum.toDouble() / n
    }

    @Test fun brightnessAndContrastChangeThePage() = runBlocking {
        val id = addDocument()
        repo.setFilter(document(id)!!.orderedPages.first(), ScanFilter.ORIGINAL)
        val base = meanLuma(rendered(id))
        repo.setAdjust(document(id)!!.orderedPages.first(), -50, 0)
        val darker = meanLuma(rendered(id))
        assertTrue("Brightness -50 should darken ($base -> $darker)", darker < base - 20)
        repo.setAdjust(document(id)!!.orderedPages.first(), 0, -80)
        val flat = rendered(id)
        val c = flat.getPixel(flat.width / 2, flat.height / 2)
        assertTrue("Low contrast keeps pixels near the middle", Color.red(c) in 80..180)
        repo.setAdjust(document(id)!!.orderedPages.first(), 30, 40)
        val page = document(id)!!.orderedPages.first()
        assertEquals(30, page.brightness)
        assertEquals(40, page.contrast)
        repo.setAdjust(page, 0, 0)
        assertEquals(base, meanLuma(rendered(id)), 2.0)
    }

    @Test fun rotateTurnsThePage() = runBlocking {
        val id = addDocument()
        val before = rendered(id)
        repo.rotate(document(id)!!.orderedPages.first())
        val after = rendered(id)
        assertEquals(before.width.toFloat(), after.height.toFloat(), 4f)
        assertEquals(1, document(id)!!.orderedPages.first().rotation)
    }

    @Test fun changingCornersRecropsThePage() = runBlocking {
        val id = addDocument(withQuad = false)
        val whole = rendered(id)
        repo.setQuad(document(id)!!.orderedPages.first(), Quad(PAPER.copyOf()))
        val cropped = rendered(id)
        assertTrue(document(id)!!.orderedPages.first().quad != null)
        assertTrue("Cropped page should differ in shape", abs(whole.width.toFloat() / whole.height - cropped.width.toFloat() / cropped.height) > 0.01f)
    }

    @Test fun redactionBlacksOutAndHidesText() = runBlocking {
        val id = addDocument()
        waitForOcr(id)
        repo.setMarks(document(id)!!.orderedPages.first(), listOf(Mark(Mark.Kind.REDACT, 0f, 0f, 1f, 1f)))
        val page = rendered(id)
        val c = page.getPixel(page.width / 2, page.height / 2)
        assertTrue("Redacted area not black: ${Integer.toHexString(c)}", Color.red(c) < 40)
        val doc = waitForOcr(id)
        assertTrue("Text under the redaction still saved: ${doc.allText}", doc.allText.isBlank())
    }

    @Test fun signatureIsPlacedOnThePage() = runBlocking {
        val sig = Bitmap.createBitmap(400, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(10, 20, 120)) }
        val sigId = repo.saveSignature(sig)
        assertTrue(sigId in repo.store.signatureIds())
        val id = addDocument()
        repo.setMarks(document(id)!!.orderedPages.first(), listOf(Mark(Mark.Kind.SIGN, 0.5f, 0.85f, 0.4f, 0.1f, sigId)))
        val page = rendered(id)
        val c = page.getPixel((page.width * 0.7f).toInt(), (page.height * 0.9f).toInt())
        assertTrue("Signature not drawn: ${Integer.toHexString(c)}", Color.blue(c) > Color.red(c) + 40)
        repo.deleteSignature(sigId)
        assertTrue(sigId !in repo.store.signatureIds())
    }

    @Test fun marksSurviveRotation() {
        val m = Mark(Mark.Kind.REDACT, 0.1f, 0.2f, 0.3f, 0.1f)
        val four = m.rotatedClockwise().rotatedClockwise().rotatedClockwise().rotatedClockwise()
        assertEquals(m.x, four.x, 0.0001f); assertEquals(m.y, four.y, 0.0001f)
        val list = Mark.listFromJson(Mark.listToJson(listOf(m, m.copy(kind = Mark.Kind.SIGN, signature = "x"))))
        assertEquals(2, list.size); assertEquals("x", list[1].signature)
    }

    // ---- Document management: tags, rename, reorder, delete, import

    @Test fun documentTagsRenameReorderDelete() = runBlocking {
        val id = addDocument(tags = listOf(Tags.BOOKS))
        assertEquals(listOf(Tags.BOOKS), document(id)!!.document.tagList)
        repo.setTags(id, listOf(Tags.IDS, "work"))
        assertEquals(listOf(Tags.IDS, "work"), document(id)!!.document.tagList)

        repo.rename(id, "عقد إيجار")
        assertEquals("عقد إيجار", document(id)!!.document.title)

        repo.addPages(id, listOf(com.docscan.app.data.NewPage(repo.saveCapture(TestData.photo()), null)))
        val ids = document(id)!!.orderedPages.map { it.id }
        assertEquals(2, ids.size)
        repo.reorder(id, ids.reversed())
        assertEquals(ids.reversed(), document(id)!!.orderedPages.map { it.id })

        repo.deletePage(document(id)!!.orderedPages.first())
        assertEquals(1, document(id)!!.pages.size)
        repo.deleteDocument(id)
        assertNull(document(id))
    }

    @Test fun importedPhotoIsCroppedAutomatically() = runBlocking {
        val file = File(context.cacheDir, "import.jpg")
        file.outputStream().use { TestData.photo().compress(Bitmap.CompressFormat.JPEG, 90, it) }
        repo.settings.autoCrop = true
        val id = repo.importPhotos(null, listOf(Uri.fromFile(file)))!!
        assertNotNull("Auto-crop found no page", document(id)!!.orderedPages.first().quad)
    }

    // ---- Export: PDF (with password), images, text, Excel, Word

    @Test fun exportsEveryFormat() {
        val id = addDocument()
        val doc = waitForOcr(id)
        val exporter = Exporter(context)
        for (format in ExportFormat.entries) {
            val intent = exporter.export(doc, format, ExportOptions(Quality.SMALL)) { "Page $it" }
            assertTrue("$format: no share intent", intent.action == Intent.ACTION_CHOOSER || intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE)
            val file = exportFile(format.ext)
            assertTrue("$format file is empty", file.length() > 0)
        }
    }

    @Test fun pdfIsSearchable() {
        val id = addDocument()
        val doc = waitForOcr(id)
        Exporter(context).export(doc, ExportFormat.PDF, ExportOptions()) { "Page $it" }
        PDFBoxResourceLoader.init(context)
        PDDocument.load(exportFile("pdf")).use { pdf ->
            assertEquals(1, pdf.numberOfPages)
            val text = PDFTextStripper().getText(pdf)
            assertTrue("PDF has no text layer", text.isNotBlank())
        }
    }

    @Test fun pdfPasswordProtects() {
        val id = addDocument()
        Exporter(context).export(document(id)!!, ExportFormat.PDF, ExportOptions(password = "secret12")) { "Page $it" }
        PDFBoxResourceLoader.init(context)
        val file = exportFile("pdf")
        try {
            PDDocument.load(file).close()
            fail("PDF opened without the password")
        } catch (_: InvalidPasswordException) { }
        PDDocument.load(file, "secret12").use { assertEquals(1, it.numberOfPages) }
    }

    @Test fun smallerQualityGivesSmallerFiles() {
        val id = addDocument()
        val exporter = Exporter(context)
        exporter.export(document(id)!!, ExportFormat.PDF, ExportOptions(Quality.SMALL)) { "Page $it" }
        val small = exportFile("pdf").length()
        exporter.export(document(id)!!, ExportFormat.PDF, ExportOptions(Quality.BEST)) { "Page $it" }
        val best = exportFile("pdf").length()
        assertTrue("Small $small should be under Best $best", small < best)
    }

    @Test fun watermarkIsDrawnOnExportedPages() {
        val id = addDocument()
        val exporter = Exporter(context)
        exporter.export(document(id)!!, ExportFormat.IMAGES, ExportOptions(Quality.BEST)) { "Page $it" }
        val plain = BitmapFactory.decodeFile(exportFile("jpg").path)!!
        exporter.export(document(id)!!, ExportFormat.IMAGES, ExportOptions(Quality.BEST, watermark = "سري CONFIDENTIAL")) { "Page $it" }
        val marked = BitmapFactory.decodeFile(exportFile("jpg").path)!!
        assertEquals(plain.width, marked.width)
        var changed = 0; var total = 0
        for (y in 0 until plain.height step 6) for (x in 0 until plain.width step 6) {
            total++
            if (abs(Color.red(plain.getPixel(x, y)) - Color.red(marked.getPixel(x, y))) > 12) changed++
        }
        assertTrue("Watermark covers too little ($changed of $total)", changed > total / 100)
        assertTrue("Watermark hides the page ($changed of $total)", changed < total / 2)

        exporter.export(document(id)!!, ExportFormat.PDF, ExportOptions(watermark = "DRAFT")) { "Page $it" }
        PDFBoxResourceLoader.init(context)
        PDDocument.load(exportFile("pdf")).use { assertEquals(1, it.numberOfPages) }
    }

    @Test fun printMakesAPlainPdf() = runBlocking {
        val id = addDocument()
        repo.addPages(id, listOf(com.docscan.app.data.NewPage(repo.saveCapture(TestData.photo()), null)))
        val file = Exporter(context).printPdf(document(id)!!)
        PDFBoxResourceLoader.init(context)
        PDDocument.load(file).use { assertEquals(2, it.numberOfPages) } // no password
    }

    // ---- Save to gallery (album DocScan)

    @Test fun savesPagesToThePhoneGallery() = runBlocking {
        TestData.allowGalleryWrites()
        val prefix = "GalleryTest" + System.currentTimeMillis()
        val id = addDocument()
        repo.addPages(id, listOf(com.docscan.app.data.NewPage(repo.saveCapture(TestData.photo()), null)))
        repo.rename(id, prefix)
        try {
            val saved = Exporter(context).saveToGallery(document(id)!!, Quality.SMALL)
            assertEquals(2, saved)
            waitFor("2 pictures in the gallery", 30, { TestData.galleryDump(prefix) }) { TestData.galleryCount(prefix) == 2 }
        } finally {
            TestData.galleryDelete(prefix)
        }
    }

    // ---- Organising: merge, move, copy, collage, PDF import, folders, white-out

    private fun addPage(id: Long) = runBlocking {
        repo.addPages(id, listOf(com.docscan.app.data.NewPage(repo.saveCapture(TestData.photo()), Quad(PAPER.copyOf()))))
    }

    @Test fun mergeMovesEveryPage() = runBlocking {
        val a = addDocument(); val b = addDocument(tags = listOf(Tags.RECEIPTS)); addPage(b)
        repo.merge(a, listOf(b))
        val doc = document(a)!!
        assertEquals(3, doc.pages.size)
        assertEquals(listOf(0, 1, 2), doc.orderedPages.map { it.position })
        assertNull(document(b))
        assertTrue(Tags.RECEIPTS in doc.document.tagList)
        for (p in doc.pages) assertTrue(repo.store.rendered(p.id).length() > 0)
    }

    @Test fun movePagesToAnotherDocument() = runBlocking {
        val a = addDocument(); addPage(a)
        val b = addDocument()
        val first = document(a)!!.orderedPages.first().id
        repo.movePages(listOf(first), b)
        assertEquals(1, document(a)!!.pages.size)
        assertEquals(0, document(a)!!.pages.first().position)
        assertEquals(listOf(0, 1), document(b)!!.orderedPages.map { it.position })
        assertEquals(first, document(b)!!.orderedPages.last().id)
        repo.movePages(listOf(document(a)!!.pages.first().id), b)
        assertNull("Emptied document should be gone", document(a))
        assertEquals(3, document(b)!!.pages.size)
    }

    @Test fun selectedPagesBecomeANewDocument() = runBlocking {
        val a = addDocument(); addPage(a)
        val page = document(a)!!.orderedPages.last()
        val copy = repo.copyPages(listOf(page.id), null, "Extract test")!!
        assertEquals("Extract test", document(copy)!!.document.title)
        val p = document(copy)!!.pages.single()
        assertTrue(p.id != page.id)
        assertTrue(repo.store.rendered(p.id).length() > 0)
        assertEquals(2, document(a)!!.pages.size) // original kept
    }

    @Test fun collagePutsPagesOnOneA4Sheet() = runBlocking {
        val a = addDocument(); addPage(a); addPage(a)
        repo.collage(a, document(a)!!.orderedPages.map { it.id })
        val doc = document(a)!!
        assertEquals(4, doc.pages.size)
        val sheet = BitmapFactory.decodeFile(repo.store.rendered(doc.orderedPages.last().id).path)!!
        assertEquals(210f / 297f, sheet.width.toFloat() / sheet.height, 0.01f)
    }

    @Test fun importsAPdfFile() = runBlocking {
        val file = File(context.cacheDir, "Contract 2026.pdf")
        val pdf = android.graphics.pdf.PdfDocument()
        repeat(2) { n ->
            val page = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, n + 1).create())
            page.canvas.drawColor(Color.WHITE)
            page.canvas.drawText("Page ${n + 1} of the contract", 60f, 100f, android.graphics.Paint().apply { textSize = 28f })
            pdf.finishPage(page)
        }
        file.outputStream().use { pdf.writeTo(it) }
        pdf.close()
        val id = repo.importPdf(null, Uri.fromFile(file))!!
        val doc = document(id)!!
        assertEquals("Contract 2026", doc.document.title)
        assertEquals(2, doc.pages.size)
        val first = BitmapFactory.decodeFile(repo.store.rendered(doc.orderedPages.first().id).path)!!
        assertEquals(595f / 842f, first.width.toFloat() / first.height, 0.02f)
        // Added to an existing document too.
        repo.importPdf(id, Uri.fromFile(file))
        assertEquals(4, document(id)!!.pages.size)
    }

    @Test fun foldersHoldDocuments() = runBlocking {
        val a = addDocument(); val b = addDocument()
        repo.createFolder("Empty one")
        repo.setFolder(a, "Work")
        assertEquals("Work", document(a)!!.document.folder)
        assertEquals("", document(b)!!.document.folder)
        val all = com.docscan.app.data.AppDatabase.get(context).dao().allDocuments()
        assertEquals(listOf("Empty one", "Work"), repo.folderNames(all))
        repo.renameFolder("Work", "Office")
        assertEquals("Office", document(a)!!.document.folder)
        repo.deleteFolder("Office")
        assertEquals("", document(a)!!.document.folder)
        assertNotNull("Deleting a folder keeps its documents", document(a))
    }

    @Test fun whiteOutPaintsThePageWhite() = runBlocking {
        val id = addDocument()
        repo.setFilter(document(id)!!.orderedPages.first(), ScanFilter.ORIGINAL)
        // Cover the text in the middle of the page.
        repo.setMarks(document(id)!!.orderedPages.first(), listOf(Mark(Mark.Kind.ERASE, 0.2f, 0.2f, 0.6f, 0.6f)))
        val page = rendered(id)
        val c = page.getPixel(page.width / 2, page.height / 2)
        assertTrue("White-out should be white", Color.red(c) > 245 && Color.green(c) > 245 && Color.blue(c) > 245)
        assertEquals(Mark.Kind.ERASE, Mark.listFromJson(document(id)!!.pages.first().markup).single().kind)
    }

    // ---- Encrypted backup

    @Test fun backupAndRestore() = runBlocking {
        val id = addDocument(tags = listOf(Tags.CONTRACTS))
        repo.rename(id, "Backup test")
        repo.setAdjust(document(id)!!.orderedPages.first(), 20, -10)
        repo.setFolder(id, "Archive")
        val file = File(context.cacheDir, "test.docscan")
        val saved = repo.exportBackup("good-password", Uri.fromFile(file))
        assertTrue(saved >= 1)
        val bytes = file.readBytes()
        assertEquals("DSBK2", String(bytes, 0, 5))
        assertTrue("Backup contains readable title", !String(bytes, Charsets.ISO_8859_1).contains("Backup test"))

        try {
            repo.restoreBackup("wrong-password", Uri.fromFile(file))
            fail("Restored with a wrong password")
        } catch (_: WrongPasswordException) { }

        val restored = repo.restoreBackup("good-password", Uri.fromFile(file))
        assertEquals(saved, restored)
        val all = com.docscan.app.data.AppDatabase.get(context).dao().allDocuments()
        val copies = all.filter { it.document.title == "Backup test" }
        assertEquals(2, copies.size)
        val copy = copies.first { it.document.id != id }
        // Reading the restored page may add a tag of its own (the test photo looks like a receipt).
        assertTrue("Restored tags ${copy.document.tagList}", Tags.CONTRACTS in copy.document.tagList)
        assertTrue(repo.store.rendered(copy.orderedPages.first().id).length() > 0)
        assertEquals(20, copy.orderedPages.first().brightness)
        assertEquals(-10, copy.orderedPages.first().contrast)
        assertEquals("Archive", copy.document.folder)
    }
}
