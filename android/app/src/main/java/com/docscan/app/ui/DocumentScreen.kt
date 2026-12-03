package com.docscan.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.export.ExportFormat
import com.docscan.app.image.PageStore
import kotlinx.coroutines.launch

private enum class Sheet { NONE, REORDER, TEXT, EXPORT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScreen(
    doc: DocumentWithPages,
    ocrQueue: Set<String>,
    vm: AppViewModel,
    onAddPages: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    val pages = doc.orderedPages
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    val reading = pages.count { it.id in ocrQueue }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
                },
                title = {
                    Column {
                        Text(doc.document.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val count = pluralStringResource(R.plurals.page_count, pages.size, pages.size)
                            if (reading > 0) {
                                CircularProgressIndicator(Modifier.size(10.dp), strokeWidth = 1.5.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("$count · " + stringResource(R.string.reading_text), style = MaterialTheme.typography.labelMedium)
                            } else {
                                val hasText = pages.any { it.ocrJson != null }
                                if (hasText) {
                                    Icon(Icons.Outlined.CheckCircle, null, Modifier.size(12.dp), tint = Color(0xFF16A34A))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    if (hasText) "$count · " + stringResource(R.string.text_recognized) else count,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { menu = false; renaming = true })
                            DropdownMenuItem(text = { Text(stringResource(R.string.read_text_again)) }, onClick = { menu = false; vm.readAgain(doc) })
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete_document), color = MaterialTheme.colorScheme.error) },
                                onClick = { menu = false; deleting = true },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            BottomAppBar(containerColor = MaterialTheme.colorScheme.surface) {
                BarAction(Icons.Outlined.AddAPhoto, stringResource(R.string.add_pages), onClick = onAddPages)
                BarAction(Icons.Outlined.SwapVert, stringResource(R.string.reorder)) { sheet = Sheet.REORDER }
                BarAction(Icons.AutoMirrored.Outlined.Notes, stringResource(R.string.text)) { sheet = Sheet.TEXT }
                BarAction(Icons.Outlined.IosShare, stringResource(R.string.export), primary = true) { sheet = Sheet.EXPORT }
            }
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(pages, key = { _, p -> p.id }) { i, page ->
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.open(Screen.Page(doc.document.id, i)) }) {
                    Surface(shape = RoundedCornerShape(6.dp), shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth().aspectRatio(0.72f)) {
                        Box {
                            FileImage(store.thumb(page.id), page.version, Modifier.fillMaxSize())
                            if (page.id in ocrQueue) {
                                CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(6.dp).size(14.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                    Spacer(Modifier.size(6.dp))
                    Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (renaming) {
        var title by remember { mutableStateOf(doc.document.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.title)) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.rename(doc.document.id, title); renaming = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_document_q)) },
            text = { Text(stringResource(R.string.delete_document_body)) },
            confirmButton = {
                TextButton(onClick = { deleting = false; vm.deleteDocument(doc.document.id) }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (sheet != Sheet.NONE) {
        ModalBottomSheet(onDismissRequest = { sheet = Sheet.NONE }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            when (sheet) {
                Sheet.REORDER -> ReorderSheet(doc, store) { ids -> vm.reorder(doc.document.id, ids); sheet = Sheet.NONE }
                Sheet.TEXT -> TextSheet(
                    lines = pages.flatMapIndexed { i, p ->
                        listOf("§" + context.getString(R.string.page_n, i + 1)) + p.ocrText.lines().filter { it.isNotBlank() }
                    }.takeIf { pages.any { it.ocrText.isNotBlank() } } ?: emptyList(),
                    copyText = doc.allText,
                )
                Sheet.EXPORT -> ExportSheet(doc, vm)
                Sheet.NONE -> Unit
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BarAction(icon: ImageVector, label: String, primary: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val tint = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        Icon(icon, null, tint = tint)
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
    }
}

@Composable
private fun ReorderSheet(doc: DocumentWithPages, store: PageStore, onDone: (List<String>) -> Unit) {
    val order = remember { mutableStateListOf(*doc.orderedPages.toTypedArray()) }
    Column(Modifier.navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.reorder), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { onDone(order.map { it.id }) }) { Text(stringResource(R.string.done)) }
        }
        LazyColumn(Modifier.heightIn(max = 520.dp)) {
            itemsIndexed(order, key = { _, p -> p.id }) { i, page ->
                ListItem(
                    leadingContent = {
                        Surface(shape = RoundedCornerShape(4.dp), shadowElevation = 1.dp, modifier = Modifier.size(40.dp, 54.dp)) {
                            FileImage(store.thumb(page.id), page.version, Modifier.fillMaxSize())
                        }
                    },
                    headlineContent = { Text(stringResource(R.string.page_n, i + 1)) },
                    trailingContent = {
                        Row {
                            IconButton(enabled = i > 0, onClick = { order.add(i - 1, order.removeAt(i)) }) {
                                Icon(Icons.Outlined.ArrowUpward, stringResource(R.string.move_up))
                            }
                            IconButton(enabled = i < order.lastIndex, onClick = { order.add(i + 1, order.removeAt(i)) }) {
                                Icon(Icons.Outlined.ArrowDownward, stringResource(R.string.move_down))
                            }
                        }
                    },
                )
            }
        }
    }
}

/** Lines starting with § are section headers. Each line picks its own direction (Arabic RTL, English LTR). */
@Composable
fun TextSheet(lines: List<String>, copyText: String) {
    val context = LocalContext.current
    Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.text), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(enabled = copyText.isNotBlank(), onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("DocScan", copyText))
                Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
            }) {
                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.copy))
            }
        }
        if (lines.isEmpty()) {
            Text(stringResource(R.string.no_text), Modifier.padding(vertical = 32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else SelectionContainer {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                for (line in lines) {
                    if (line.startsWith("§")) Text(
                        line.drop(1), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                    ) else Text(
                        line, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ExportSheet(doc: DocumentWithPages, vm: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf<ExportFormat?>(null) }
    val pages = pluralStringResource(R.plurals.page_count, doc.pages.size, doc.pages.size)
    Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
        Text(stringResource(R.string.export), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp))
        Text(stringResource(R.string.no_watermark, pages), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        val options = listOf(
            Triple(ExportFormat.PDF, Icons.Outlined.PictureAsPdf, R.string.format_pdf to R.string.format_pdf_desc),
            Triple(ExportFormat.IMAGES, Icons.Outlined.Image, R.string.format_images to R.string.format_images_desc),
            Triple(ExportFormat.TEXT, Icons.Outlined.TextSnippet, R.string.format_text to R.string.format_text_desc),
        )
        for ((format, icon, labels) in options) {
            ListItem(
                modifier = Modifier.clickable(enabled = working == null) {
                    working = format
                    scope.launch {
                        vm.export(doc, format)
                            .onSuccess { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            .onFailure {
                                Toast.makeText(context, context.getString(R.string.export_failed, it.message ?: ""), Toast.LENGTH_LONG).show()
                            }
                        working = null
                    }
                },
                leadingContent = {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)) {
                        Icon(icon, null, Modifier.padding(10.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                },
                headlineContent = { Text(stringResource(labels.first), fontWeight = FontWeight.Medium) },
                supportingContent = { Text(stringResource(labels.second)) },
                trailingContent = {
                    if (working == format) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text(stringResource(R.string.share), color = MaterialTheme.colorScheme.primary)
                },
            )
        }
    }
}
