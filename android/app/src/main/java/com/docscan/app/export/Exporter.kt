package com.docscan.app.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.image.PageStore
import com.docscan.app.ocr.OcrLine
import com.docscan.app.ocr.ocrLinesFromJson
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.FileInputStream

enum class ExportFormat { PDF, IMAGES, TEXT }

/** Writes export files into cache/exports and builds share intents for them. */
class Exporter(private val context: Context) {
    private val store = PageStore(context)
    private val dir get() = File(context.cacheDir, "exports").apply { mkdirs() }

    fun export(doc: DocumentWithPages, format: ExportFormat): Intent {
        dir.listFiles()?.forEach { it.deleteRecursively() }
        val name = safeName(doc.document.title)
        return when (format) {
            ExportFormat.PDF -> share(listOf(writePdf(doc, File(dir, "$name.pdf"))), "application/pdf")
            ExportFormat.IMAGES -> share(
                doc.orderedPages.mapIndexed { i, page ->
                    File(dir, "${name}_${i + 1}.jpg").also { store.rendered(page.id).copyTo(it, overwrite = true) }
                },
                "image/jpeg",
            )
            ExportFormat.TEXT -> {
                val text = doc.orderedPages.mapIndexed { i, p -> "— ${i + 1} —\n${p.ocrText}" }.joinToString("\n\n")
                val file = File(dir, "$name.txt").apply { writeText(text) }
                share(listOf(file), "text/plain").putExtra(Intent.EXTRA_TEXT, text)
            }
        }
    }

    private fun share(files: List<File>, mime: String): Intent {
        val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
        }
        send.type = mime
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        return Intent.createChooser(send, null)
    }

    /** Page images as-is (JPEG pass-through) with an invisible, selectable text layer on top. */
    private fun writePdf(doc: DocumentWithPages, out: File): File {
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { pdf ->
            val arabic = PDType0Font.load(pdf, context.assets.open("fonts/NotoSansArabic-Regular.ttf"))
            val latin = PDType0Font.load(pdf, context.assets.open("fonts/NotoSans-Regular.ttf"))
            for (page in doc.orderedPages) {
                val image = FileInputStream(store.rendered(page.id)).use { JPEGFactory.createFromStream(pdf, it) }
                // A4 width; height follows the page's own aspect ratio.
                val pw = PDRectangle.A4.width
                val ph = pw * image.height / image.width
                val pdPage = PDPage(PDRectangle(pw, ph))
                pdf.addPage(pdPage)
                PDPageContentStream(pdf, pdPage).use { cs ->
                    cs.drawImage(image, 0f, 0f, pw, ph)
                    for (line in ocrLinesFromJson(page.ocrJson)) {
                        runCatching { drawInvisible(cs, line, pw, ph, arabic, latin) }
                    }
                }
            }
            pdf.documentInformation.title = doc.document.title
            pdf.documentInformation.producer = "DocScan"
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

    /** Splits text into runs drawable with one font each; characters neither font has are dropped. */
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

    private fun safeName(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().ifEmpty { "DocScan" }.take(80)
}
