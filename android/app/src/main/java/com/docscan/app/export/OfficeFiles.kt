package com.docscan.app.export

import com.docscan.app.ocr.OcrLine
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max

private val ARABIC = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\uFB50-\\uFDFF\\uFE70-\\uFEFF]")
fun isRtl(text: String): Boolean {
    val ar = ARABIC.findAll(text).count()
    val latin = text.count { it in 'a'..'z' || it in 'A'..'Z' }
    return ar > 0 && ar >= latin
}

/** A table read from the text lines of one page. Cells are in reading order (right to left on Arabic pages). */
data class Table(val rows: List<List<String>>, val rtl: Boolean)

object TableExtractor {
    /**
     * Groups recognized lines into rows (lines sharing a vertical band) and columns
     * (clusters of horizontal positions). Rows with a single cell are kept as full-width rows.
     */
    fun extract(lines: List<OcrLine>): Table? {
        if (lines.isEmpty()) return null
        val rtl = isRtl(lines.joinToString(" ") { it.text })
        val sorted = lines.sortedBy { it.y + it.h / 2 }
        val rows = ArrayList<MutableList<OcrLine>>()
        for (l in sorted) {
            val cy = l.y + l.h / 2
            val row = rows.lastOrNull()
            val ref = row?.let { r -> r.sumOf { (it.y + it.h / 2).toDouble() }.toFloat() / r.size }
            val refH = row?.let { r -> r.maxOf { it.h } } ?: 0f
            if (row != null && ref != null && kotlin.math.abs(cy - ref) < max(refH, l.h) * 0.6f) row += l else rows += mutableListOf(l)
        }
        val multi = rows.filter { it.size >= 2 }
        if (multi.size < 2) return null

        // Column anchors from cell centres in multi-cell rows.
        val centres = multi.flatten().map { it.x + it.w / 2 }.sorted()
        val gap = 0.06f
        val anchors = ArrayList<MutableList<Float>>()
        for (c in centres) {
            val last = anchors.lastOrNull()
            if (last != null && c - last.last() < gap) last += c else anchors += mutableListOf(c)
        }
        var cols = anchors.map { it.average().toFloat() }
        if (rtl) cols = cols.reversed()
        val table = rows.map { row ->
            val cells = Array(cols.size) { StringBuilder() }
            for (l in row.sortedBy { if (rtl) -center(it) else center(it) }) {
                val cx = l.x + l.w / 2
                val k = cols.indices.minBy { kotlin.math.abs(cols[it] - cx) }
                if (cells[k].isNotEmpty()) cells[k].append(' ')
                cells[k].append(l.text)
            }
            cells.map { it.toString() }
        }
        return Table(table, rtl)
    }

    private fun center(line: OcrLine) = line.x + line.w / 2
}

private fun xml(s: String): String = buildString {
    for (ch in s) when (ch) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> append("&quot;")
        else -> if (ch.code >= 0x20 || ch == '\t' || ch == '\n') append(ch)
    }
}

private fun zip(out: File, files: Map<String, String>) {
    ZipOutputStream(FileOutputStream(out)).use { z ->
        for ((name, body) in files) {
            z.putNextEntry(ZipEntry(name))
            z.write(body.toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
    }
}

/** Minimal .xlsx writer: one sheet per page, inline strings, right-to-left sheets for Arabic tables. */
object XlsxWriter {
    fun write(out: File, sheets: List<Pair<String, Table>>) {
        val files = LinkedHashMap<String, String>()
        files["[Content_Types].xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
            sheets.indices.joinToString("") { """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" } +
            "</Types>"
        files["_rels/.rels"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""
        files["xl/workbook.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""" +
            sheets.mapIndexed { i, (name, _) -> """<sheet name="${xml(name.take(31))}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("") +
            "</sheets></workbook>"
        files["xl/_rels/workbook.xml.rels"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            sheets.indices.joinToString("") { """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""" } +
            "</Relationships>"
        sheets.forEachIndexed { i, (_, table) ->
            val sb = StringBuilder("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetViews><sheetView workbookViewId="0"""")
            if (table.rtl) sb.append(""" rightToLeft="1"""")
            sb.append("/></sheetViews><sheetData>")
            table.rows.forEachIndexed { r, row ->
                sb.append("""<row r="${r + 1}">""")
                row.forEachIndexed { c, v ->
                    if (v.isNotEmpty()) sb.append("""<c r="${col(c)}${r + 1}" t="inlineStr"><is><t xml:space="preserve">${xml(v)}</t></is></c>""")
                }
                sb.append("</row>")
            }
            sb.append("</sheetData></worksheet>")
            files["xl/worksheets/sheet${i + 1}.xml"] = sb.toString()
        }
        zip(out, files)
    }

    private fun col(i: Int): String {
        var n = i + 1
        val sb = StringBuilder()
        while (n > 0) { val m = (n - 1) % 26; sb.insert(0, ('A' + m)); n = (n - 1) / 26 }
        return sb.toString()
    }
}

/** Minimal .docx writer: a heading per page, one paragraph per line, Arabic paragraphs right-to-left. */
object DocxWriter {
    fun write(out: File, title: String, pages: List<Pair<String, List<String>>>) {
        val body = StringBuilder()
        body.append(para(title, size = 36, bold = true))
        for ((heading, lines) in pages) {
            body.append(para(heading, size = 28, bold = true))
            for (line in lines) body.append(para(line))
        }
        val files = LinkedHashMap<String, String>()
        files["[Content_Types].xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>"""
        files["_rels/.rels"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>"""
        files["word/document.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440" w:header="708" w:footer="708" w:gutter="0"/></w:sectPr></w:body></w:document>"""
        zip(out, files)
    }

    private fun para(text: String, size: Int = 22, bold: Boolean = false): String {
        val rtl = isRtl(text)
        val pPr = if (rtl) "<w:pPr><w:bidi/><w:jc w:val=\"right\"/></w:pPr>" else ""
        val rPr = buildString {
            append("<w:rPr><w:rFonts w:ascii=\"Arial\" w:hAnsi=\"Arial\" w:cs=\"Arial\"/>")
            if (bold) append("<w:b/><w:bCs/>")
            if (rtl) append("<w:rtl/>")
            append("<w:sz w:val=\"$size\"/><w:szCs w:val=\"$size\"/></w:rPr>")
        }
        return "<w:p>$pPr<w:r>$rPr<w:t xml:space=\"preserve\">${xml(text)}</w:t></w:r></w:p>"
    }
}
