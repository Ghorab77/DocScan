package com.docscan.app.ui

import android.content.ClipData
import android.os.PersistableBundle
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.export.ExportFormat
import com.docscan.app.export.ExportOptions
import com.docscan.app.export.TableExtractor
import com.docscan.app.ocr.ocrLinesFromJson
import kotlinx.coroutines.launch

/** Recognized text of one page ([index]) or the whole document (null), with a table view. */
@Composable
fun TextScreen(doc: DocumentWithPages, index: Int?, ocrQueue: Set<String>, vm: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pages = if (index == null) doc.orderedPages else listOfNotNull(doc.orderedPages.getOrNull(index))
    var tableTab by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    val reading = pages.any { it.id in ocrQueue }
    val text = pages.mapIndexed { i, p -> if (index == null && pages.size > 1) context.getString(R.string.page_n, i + 1) + "\n" + p.ocrText else p.ocrText }
        .filter { it.isNotBlank() }.joinToString("\n\n")

    Box(Modifier.fillMaxSize().background(Night)) {
        Box(Modifier.fillMaxWidth().height(120.dp).background(DarkTile))
        Column(
            Modifier.fillMaxSize().statusBarsPadding().padding(top = 12.dp)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(Card)
        ) {
            Box(Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally).size(40.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFFC9CDD5)))
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { LinkButton(stringResource(R.string.close)) { vm.back() } }
                Text(
                    if (index == null) stringResource(R.string.all_pages) else stringResource(R.string.page_n, index + 1),
                    style = txt(15, FontWeight.SemiBold),
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    LinkButton(stringResource(R.string.copy)) {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("DocScan", text).apply {
                            // Android 13+ then shows no preview of the copied text on screen.
                            description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                        })
                        Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Segmented(
                    listOf(false to stringResource(R.string.tab_text), true to stringResource(R.string.tab_table)),
                    tableTab, Modifier.fillMaxWidth(), fill = true,
                ) { tableTab = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (reading) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Accent)
                    else Icon(Icons.Outlined.Translate, null, Modifier.size(14.dp), tint = Sub)
                    Box(Modifier.width(6.dp))
                    Text(stringResource(if (reading) R.string.reading_text else R.string.detected), style = txt(12, color = Sub))
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (!tableTab) TextBody(pages.map { it.ocrText }, index == null && pages.size > 1)
                else TableBody(pages.map { ocrLinesFromJson(it.ocrJson) }, index == null && pages.size > 1)
            }
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SecondaryButton(stringResource(R.string.scan_text_again), Modifier.weight(1f)) {
                    pages.forEach { vm.readPageAgain(it) }
                }
                Box(
                    Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(RadiusContainer)).background(Accent)
                        .clickable(enabled = !working, role = androidx.compose.ui.semantics.Role.Button) {
                            // A very long text does not fit through Android as text: it goes as a .txt file instead.
                            if (!tableTab && text.length <= 100_000) {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                                runCatching { context.startActivity(Intent.createChooser(send, null)) }
                            } else {
                                working = true
                                scope.launch {
                                    vm.export(doc, if (tableTab) ExportFormat.XLSX else ExportFormat.TEXT, ExportOptions())
                                        .onSuccess { runCatching { context.startActivity(it) } }
                                        .onFailure { Toast.makeText(context, context.getString(R.string.export_failed, whyFailed(context, it)), Toast.LENGTH_LONG).show() }
                                    working = false
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (working) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                    else Text(stringResource(if (tableTab) R.string.export_excel else R.string.share_text), style = txt(15, FontWeight.SemiBold, Color.White))
                }
            }
        }
    }
}

@Composable
private fun TextBody(texts: List<String>, headers: Boolean) {
    val lines = texts.flatMapIndexed { i, t ->
        (if (headers) listOf("\u0000" + (i + 1)) else emptyList()) + t.lines().filter { it.isNotBlank() }
    }
    if (texts.all { it.isBlank() }) {
        Text(stringResource(R.string.no_text), style = txt(15, color = Sub), modifier = Modifier.padding(20.dp))
        return
    }
    SelectionContainer {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (line in lines) {
                if (line.startsWith("\u0000")) Text(
                    stringResource(R.string.page_n, line.drop(1).toInt()), style = txt(12, FontWeight.SemiBold, Accent),
                    modifier = Modifier.padding(top = 8.dp),
                ) else Text(
                    line,
                    style = txt(16).copy(textDirection = TextDirection.Content, lineHeight = 25.sp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun TableBody(pages: List<List<com.docscan.app.ocr.OcrLine>>, headers: Boolean) {
    val tables = pages.map { TableExtractor.extract(it) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (tables.all { it == null }) {
            Text(stringResource(R.string.no_table), style = txt(15, color = Sub))
            return@Column
        }
        tables.forEachIndexed { i, table ->
            if (table == null) return@forEachIndexed
            if (headers) Text(stringResource(R.string.page_n, i + 1), style = txt(12, FontWeight.SemiBold, Accent))
            CompositionLocalProvider(LocalLayoutDirection provides if (table.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(RadiusContainer)).border(1.dp, Line, RoundedCornerShape(RadiusContainer))) {
                    table.rows.forEachIndexed { r, row ->
                        if (r > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
                        Row(Modifier.fillMaxWidth().background(if (r == 0) Ground else Color.White)) {
                            for (cell in row) Text(
                                cell, style = txt(14, if (r == 0) FontWeight.SemiBold else FontWeight.Normal).copy(textDirection = TextDirection.Content),
                                modifier = Modifier.weight(1f).padding(12.dp), textAlign = TextAlign.Start,
                            )
                        }
                    }
                }
            }
        }
        Text(stringResource(R.string.table_note), style = txt(12, color = Sub))
    }
}
