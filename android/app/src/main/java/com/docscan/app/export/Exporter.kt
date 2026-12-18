package com.docscan.app.export

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.PageEntity
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.PageStore
import com.docscan.app.ocr.OcrLine
import com.docscan.app.ocr.ocrLinesFromJson
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.FileInputStream

enum class ExportFormat(val mime: String, val ext: String) {
    PDF("application/pdf", "pdf"),
    IMAGES("image/jpeg", "jpg"),
    TEXT("text/plain", "txt"),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
    DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx"),
}

enum class Quality(val maxSide: Int, val jpeg: Int) { SMALL(1600, 72), BALANCED(2600, 88), BEST(0, 0) }

data class ExportOptions(
    val quality: Quality = Quality.BALANCED, val password: String? = null, val watermark: String? = null, val page: PageSize = PageSize.FIT,
)

/** Size of the PDF's pages: as tall as the scan needs, or the paper it will be printed on. */
enum class PageSize { FIT, A4, LETTER }

/** Where a page picture goes in the PDF, in points from the bottom left corner. */
internal class Placement(val paper: PDRectangle, val x: Float, val y: Float, val w: Float, val h: Float)

/** Puts a picture of [width] x [height] whole and centred on the paper, which is turned for a wide picture. */
internal fun place(width: Int, height: Int, size: PageSize): Placement {
    if (size == PageSize.FIT) {
        val w = PDRectangle.A4.width
        val h = w * height / width
        return Placement(PDRectangle(w, h), 0f, 0f, w, h)
    }
    val upright = if (size == PageSize.A4) PDRectangle.A4 else PDRectangle.LETTER
    val paper = if (width > height) PDRectangle(upright.height, upright.width) else PDRectangle(upright.width, upright.height)
    val scale = minOf(paper.width / width, paper.height / height)
    val w = width * scale
    val h = height * scale
    return Placement(paper, (paper.width - w) / 2, (paper.height - h) / 2, w, h)
}

/** Writes export files into cache/exports and builds share intents for them. */
class Exporter(private val context: Context, private val store: PageStore = PageStore(context)) {
    private val dir get() = File(context.cacheDir, "exports").apply { mkdirs() }
    /**
     * A folder of its own for one export. Files handed out before (a share read later, a print) stay: only
     * folders older than an hour are removed.
     */
    private fun freshDir(): File {
        val cutoff = System.currentTimeMillis() - 3_600_000L
        dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.deleteRecursively() }
        return File(dir, System.nanoTime().toString()).apply { mkdirs() }
    }

    fun export(doc: DocumentWithPages, format: ExportFormat, options: ExportOptions, pageLabel: (Int) -> String): Intent {
        val files = exportFiles(doc, format, options, pageLabel)
        val text = if (format == ExportFormat.TEXT) files.first().readText() else null
        return share(files, format.mime, text)
    }

    /** Writes the document in [format] to [target] (a place the person picked with the system's Save dialog). */
    fun saveTo(doc: DocumentWithPages, format: ExportFormat, options: ExportOptions, target: Uri, pageLabel: (Int) -> String) {
        try {
            val file = exportFiles(doc, format, options, pageLabel).first()
            val out = runCatching { context.contentResolver.openOutputStream(target, "wt") }.getOrNull()
                ?: context.contentResolver.openOutputStream(target, "w") // some places refuse "wt"; the new file is empty anyway
                ?: throw IllegalStateException("Cannot write to the chosen place")
            out.use { o -> file.inputStream().use { it.copyTo(o) } }
        } catch (t: Throwable) {
            // The Save dialog made an empty file there already: do not leave it behind.
            runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, target) }
            throw t
        }
    }

    /**
     * Writes the document as a PDF into the phone's public Downloads folder, without the system's Save
     * dialog. Android 10+ needs no permission; Android 8-9 needs the storage permission (asked on screen).
     * A file of the same name is never overwritten: the new one gets a number.
     */
    fun savePdfToDownloads(doc: DocumentWithPages, options: ExportOptions) {
        val pdf = exportFiles(doc, ExportFormat.PDF, options) { "$it" }.first()
        val mime = ExportFormat.PDF.mime
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, pdf.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Downloads refused the file")
            try {
                (resolver.openOutputStream(uri) ?: error("Cannot write to Downloads")).use { out -> pdf.inputStream().use { it.copyTo(out) } }
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } else {
            @Suppress("DEPRECATION")
            val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            downloads.mkdirs()
            var out = File(downloads, pdf.name)
            var n = 2
            while (out.exists()) out = File(downloads, "${pdf.nameWithoutExtension} ($n).pdf").also { n++ }
            if (runCatching { pdf.copyTo(out) }.isSuccess) {
                MediaScannerConnection.scanFile(context, arrayOf(out.path), arrayOf(mime), null)
            } else {
                // The app's own view of shared storage can be read-only (see saveToGallery): the media store writes for it.
                out.delete()
                saveThroughMediaStore(pdf, out, MediaStore.Files.getContentUri("external"), mime)
            }
        }
    }

    /** The exported files themselves (one file, or one JPEG per page). */
    fun exportFiles(doc: DocumentWithPages, format: ExportFormat, options: ExportOptions, pageLabel: (Int) -> String): List<File> {
        val dir = freshDir()
        val name = safeName(doc.document.title)
        val pages = doc.orderedPages
        return when (format) {
            ExportFormat.PDF -> listOf(writePdf(doc, File(dir, "$name.pdf"), options))
            ExportFormat.IMAGES -> pages.mapIndexed { i, page -> pageJpeg(page, options.quality, File(dir, "${name}_${i + 1}.jpg"), options.watermark) }
            ExportFormat.TEXT -> {
                val text = pages.mapIndexed { i, p -> "--- ${pageLabel(i + 1)} ---\n${p.ocrText}" }.joinToString("\n\n")
                listOf(File(dir, "$name.txt").apply { writeText(text) })
            }
            ExportFormat.XLSX -> {
                val sheets = pages.mapIndexed { i, p ->
                    val lines = ocrLinesFromJson(p.ocrJson)
                    val table = TableExtractor.extract(lines)
                        ?: Table(lines.map { listOf(it.text) }, isRtl(p.ocrText))
                    pageLabel(i + 1) to table
                }
                val file = File(dir, "$name.xlsx")
                XlsxWriter.write(file, sheets)
                listOf(file)
            }
            ExportFormat.DOCX -> {
                val file = File(dir, "$name.docx")
                DocxWriter.write(file, doc.document.title, pages.mapIndexed { i, p ->
                    pageLabel(i + 1) to p.ocrText.lines().filter { it.isNotBlank() }
                })
                listOf(file)
            }
        }
    }

    /** The page as JPEG: the rendered file itself at Best, otherwise scaled and re-compressed; optionally watermarked. */
    private fun pageJpeg(page: PageEntity, quality: Quality, out: File, watermark: String? = null): File {
        val src = store.rendered(page.id)
        val mark = watermark?.trim()?.takeIf { it.isNotEmpty() }
        if (quality == Quality.BEST && mark == null) return src.copyTo(out, overwrite = true)
        // Small and Balanced decode already shrunk: a 5600 px page is ~90 MB whole.
        val bitmap = (if (quality == Quality.BEST) BitmapFactory.decodeFile(src.path) else ImageProcessor.decodeFile(src, quality.maxSide))
            ?: return src.copyTo(out, overwrite = true)
        var image = if (quality == Quality.BEST) bitmap else ImageProcessor.capSize(bitmap, quality.maxSide)
        if (mark != null) image = withWatermark(image, mark)
        ImageProcessor.save(image, out, if (quality == Quality.BEST) 95 else quality.jpeg)
        return out
    }

    /** Repeats [text] across the page, tilted and see-through, so it cannot be cropped away. */
    fun withWatermark(input: Bitmap, text: String): Bitmap {
        val out = input.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(70, 120, 120, 120)
            textSize = maxOf(out.width, out.height) / 22f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val textW = paint.measureText(text).coerceAtLeast(paint.textSize)
        val stepX = textW + paint.textSize * 2
        val stepY = paint.textSize * 4
        val diagonal = kotlin.math.hypot(out.width.toDouble(), out.height.toDouble()).toFloat()
        canvas.save()
        canvas.rotate(-30f, out.width / 2f, out.height / 2f)
        var row = 0
        var y = out.height / 2f - diagonal / 2
        while (y < out.height / 2f + diagonal / 2) {
            var x = out.width / 2f - diagonal / 2 + if (row % 2 == 0) 0f else stepX / 2
            while (x < out.width / 2f + diagonal / 2) { canvas.drawText(text, x, y, paint); x += stepX }
            y += stepY; row++
        }
        canvas.restore()
        return out
    }

    /**
     * Saves every page as a JPEG in the phone's gallery, album "DocScan" (Pictures/DocScan).
     * Android 10+ needs no permission; Android 8-9 needs WRITE_EXTERNAL_STORAGE (asked on screen) and,
     * if the album folder cannot be made, saves straight into Pictures.
     * Returns the number of pages saved.
     */
    fun saveToGallery(doc: DocumentWithPages, quality: Quality): Int = saveToGallery(doc.document.title, doc.orderedPages, quality)

    /** The same for [pages] of something called [title]; the first is number [first]. */
    fun saveToGallery(title: String, pages: List<PageEntity>, quality: Quality, first: Int = 1): Int {
        val dir = freshDir()
        val name = safeName(title)
        var saved = 0
        val written = ArrayList<Uri>()
        pages.forEachIndexed { at, page ->
            val i = at + first - 1
            // All or nothing: a page that fails takes the ones already in the gallery back out, so a retry makes no copies.
            val jpeg = try { pageJpeg(page, quality, File(dir, "${name}_${i + 1}.jpg")) } catch (t: Throwable) {
                written.forEach { runCatching { context.contentResolver.delete(it, null, null) } }
                throw t
            }
            val fileName = "${name}_${i + 1}.jpg"
            if (Build.VERSION.SDK_INT >= 29) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + GALLERY_ALBUM)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: run {
                    written.forEach { runCatching { resolver.delete(it, null, null) } }
                    error("Gallery refused the picture")
                }
                try {
                    (resolver.openOutputStream(uri) ?: error("Cannot write to the gallery")).use { out -> jpeg.inputStream().use { it.copyTo(out) } }
                    resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                    written += uri
                } catch (t: Throwable) {
                    // All or nothing, or trying again would leave the first pages in the gallery twice.
                    (written + uri).forEach { runCatching { resolver.delete(it, null, null) } }
                    throw t
                }
            } else {
                @Suppress("DEPRECATION")
                val album = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), GALLERY_ALBUM)
                var out = File(album, fileName)
                var n = 2
                while (out.exists()) out = File(album, "${name}_${i + 1} ($n).jpg").also { n++ }
                if ((album.isDirectory || album.mkdirs()) && runCatching { jpeg.copyTo(out) }.isSuccess) {
                    MediaScannerConnection.scanFile(context, arrayOf(out.path), arrayOf("image/jpeg"), null)
                } else {
                    // Android 8-9 can leave the app's own view of shared storage read-only even with the
                    // permission granted. The media store writes for it, but cannot make the album folder,
                    // so the picture goes straight into Pictures if the album is missing.
                    out.delete()
                    val pictures = album.parentFile
                    val target = if (album.isDirectory || pictures == null) out else {
                        var p = File(pictures, fileName); var m = 2
                        while (p.exists()) p = File(pictures, "${name}_${i + 1} ($m).jpg").also { m++ }
                        p
                    }
                    try {
                        saveThroughMediaStore(jpeg, target)
                    } catch (t: Throwable) {
                        // Say why, so a report from an Android 8-9 phone can be acted on.
                        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                            context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        throw IllegalStateException(
                            "Cannot save to the gallery: ${t.message}; storage ${Environment.getExternalStorageState()}, " +
                                "Pictures exists ${pictures?.exists()} writable ${pictures?.canWrite()}, permission $granted", t,
                        )
                    }
                }
            }
            saved++
        }
        return saved
    }

    /** Android 8-9: the media store creates [target] (and its album) and the app writes into it. */
    private fun saveThroughMediaStore(
        file: File, target: File, collection: Uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mime: String = "image/jpeg",
    ) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, target.name)
            put(MediaStore.Images.Media.TITLE, target.nameWithoutExtension)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            @Suppress("DEPRECATION") put(MediaStore.Images.Media.DATA, target.path)
            put(MediaStore.Images.Media.DATE_ADDED, System.currentTimeMillis() / 1000)
        }
        val uri = resolver.insert(collection, values) ?: error("Cannot create ${target.path}")
        try {
            (resolver.openOutputStream(uri) ?: error("Cannot write to ${target.path}")).use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.SIZE, file.length()) }, null, null)
        } catch (t: Throwable) {
            resolver.delete(uri, null, null); throw t
        }
    }

    /** A plain PDF of the document for printing (no password, no watermark). */
    fun printPdf(doc: DocumentWithPages): File {
        return writePdf(doc, File(freshDir(), safeName(doc.document.title) + ".pdf"), ExportOptions(Quality.BALANCED))
    }

    fun shareFile(file: File, mime: String): Intent = share(listOf(file), mime)

    private fun share(files: List<File>, mime: String, text: String? = null): Intent {
        val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
        }
        send.type = mime
        if (text != null) send.putExtra(Intent.EXTRA_TEXT, text.take(100_000)) // more would not fit through Android; the .txt file has it all
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        return Intent.createChooser(send, null)
    }

    /** Page images with an invisible, selectable text layer on top; optionally password protected (AES-256). */
    private fun writePdf(doc: DocumentWithPages, out: File, options: ExportOptions): File {
        PDFBoxResourceLoader.init(context.applicationContext)
        // Pages are kept at full quality, so a long document no longer fits in memory: the rest goes to a temporary file.
        PDDocument(MemoryUsageSetting.setupMixed(48L * 1024 * 1024).setTempDir(out.parentFile)).use { pdf ->
            val arabic = PDType0Font.load(pdf, context.assets.open("fonts/NotoSansArabic-Regular.ttf"))
            val latin = PDType0Font.load(pdf, context.assets.open("fonts/NotoSans-Regular.ttf"))
            val tmp = File(out.parentFile, "page.jpg")
            for (page in doc.orderedPages) {
                val jpeg = pageJpeg(page, options.quality, tmp, options.watermark)
                val image = FileInputStream(jpeg).use { JPEGFactory.createFromStream(pdf, it) }
                val spot = place(image.width, image.height, options.page)
                val pw = spot.w
                val ph = spot.h
                val pdPage = PDPage(spot.paper)
                pdf.addPage(pdPage)
                PDPageContentStream(pdf, pdPage).use { cs ->
                    // The picture and the text over it move together.
                    if (options.page != PageSize.FIT) cs.transform(Matrix.getTranslateInstance(spot.x, spot.y))
                    cs.drawImage(image, 0f, 0f, pw, ph)
                    for (line in ocrLinesFromJson(page.ocrJson)) {
                        runCatching { drawInvisible(cs, line, pw, ph, arabic, latin) }
                    }
                }
            }
            pdf.documentInformation.title = doc.document.title
            pdf.documentInformation.producer = "DocScan"
            val password = options.password
            if (!password.isNullOrEmpty()) {
                val policy = StandardProtectionPolicy(password, password, AccessPermission())
                policy.encryptionKeyLength = 256
                pdf.protect(policy)
            }
            pdf.save(out)
        }
        return out
    }

    private fun drawInvisible(cs: PDPageContentStream, line: OcrLine, pw: Float, ph: Float, arabic: PDFont, latin: PDFont) {
        val runs = splitByFont(line.text, arabic, latin)
        if (runs.isEmpty()) return
        val size = (line.h * ph * 0.8f).coerceIn(2f, 200f)
        val natural = runs.sumOf { (font, s) -> (font.getStringWidth(s) / 1000f * size).toDouble() }.toFloat()
        if (natural <= 0f) return
        val boxW = line.w * pw
        val x = line.x * pw
        val baseline = ph - (line.y + line.h) * ph + line.h * ph * 0.2f
        cs.beginText()
        cs.setRenderingMode(RenderingMode.NEITHER)
        cs.setTextMatrix(Matrix(boxW / natural, 0f, 0f, 1f, x, baseline))
        for ((font, s) in runs) {
            cs.setFont(font, size)
            cs.showText(s)
        }
        cs.endText()
    }

    private fun splitByFont(text: String, arabic: PDFont, latin: PDFont): List<Pair<PDFont, String>> {
        val runs = ArrayList<Pair<PDFont, String>>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val ch = String(Character.toChars(cp))
            i += Character.charCount(cp)
            val font = when {
                canEncode(arabic, ch) && (Character.UnicodeBlock.of(cp) == Character.UnicodeBlock.ARABIC || !canEncode(latin, ch)) -> arabic
                canEncode(latin, ch) -> latin
                else -> continue
            }
            if (runs.isNotEmpty() && runs.last().first === font) {
                runs[runs.size - 1] = font to (runs.last().second + ch)
            } else runs += font to ch
        }
        return runs
    }

    private fun canEncode(font: PDFont, s: String): Boolean = try {
        font.encode(s); true
    } catch (_: Exception) {
        false
    }

    fun safeName(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().trimStart('.').ifEmpty { "DocScan" }.take(80)
            .let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }
}

const val GALLERY_ALBUM = "DocScan"
