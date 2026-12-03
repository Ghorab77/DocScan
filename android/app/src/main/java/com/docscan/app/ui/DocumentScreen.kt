package com.docscan.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.Tags
import com.docscan.app.image.PageStore

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DocumentScreen(
    doc: DocumentWithPages,
    ocrQueue: Set<String>,
    vm: AppViewModel,
    onAddPages: () -> Unit,
    onImport: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    val pages = doc.orderedPages
    val id = doc.document.id
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var reordering by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf(false) }
    var signing by remember { mutableStateOf(false) }
    val reading = pages.count { it.id in ocrQueue }

    Column(Modifier.fillMaxSize().background(Ground)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackLink(stringResource(R.string.documents)) { vm.back() }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreHoriz, stringResource(R.string.more), tint = Accent) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.import_photos)) }, onClick = { menu = false; onImport() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.read_text_again)) }, onClick = { menu = false; vm.readAgain(doc) })
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete_document), color = Color(0xFFD92D20)) },
                        onClick = { menu = false; deleting = true },
                    )
                }
            }
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(doc.document.title, style = txt(28, FontWeight.Bold), maxLines = 2,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { renaming = true })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                val meta = txt(13, color = Sub)
                Text(pluralStringResource(R.plurals.page_count, pages.size, pages.size), style = meta)
                Text("·", style = meta)
                Text(friendlyDate(doc.document.updatedAt), style = meta)
                if (reading > 0) {
                    Text("·", style = meta)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(11.dp), strokeWidth = 1.5.dp, color = Accent)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.reading_text), style = meta)
                    }
                } else if (pages.any { it.ocrJson != null }) {
                    Text("·", style = meta)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, null, Modifier.size(14.dp), tint = Green)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.text_recognized), style = txt(13, FontWeight.Medium, Green))
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in doc.document.tagList) {
                    Box(
                        Modifier.height(28.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).border(1.dp, Line, RoundedCornerShape(8.dp))
                            .clickable { tagging = true }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(tagLabel(t), style = txt(12, FontWeight.SemiBold, Muted)) }
                }
                Box(
                    Modifier.height(28.dp).clip(RoundedCornerShape(8.dp)).dashedBorder().clickable { tagging = true }.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.add_tag), style = txt(12, FontWeight.SemiBold, Muted)) }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(pages, key = { _, p -> p.id }) { i, page ->
                Column(
                    Modifier.testTag("page_$i").clip(RoundedCornerShape(8.dp)).clickable { vm.open(Screen.Page(id, i)) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box {
                        Paper(store.thumb(page.id), page.version, Modifier.fillMaxWidth().aspectRatio(0.72f))
                        if (page.id in ocrQueue) CircularProgressIndicator(
                            Modifier.align(Alignment.TopEnd).padding(6.dp).size(14.dp), strokeWidth = 2.dp, color = Accent,
                        )
                    }
                    Text("${i + 1}", style = txt(12, FontWeight.SemiBold, Muted))
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.94f))) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp)) {
                NavItem(Icons.Outlined.AddAPhoto, stringResource(R.string.add_pages), Accent, onAddPages)
                NavItem(Icons.Outlined.SwapVert, stringResource(R.string.reorder), Muted) { reordering = true }
                NavItem(Icons.AutoMirrored.Outlined.Notes, stringResource(R.string.text), Muted) { vm.open(Screen.Text(id, null)) }
                NavItem(Icons.Outlined.Draw, stringResource(R.string.sign), Muted) { signing = true }
                NavItem(Icons.Outlined.IosShare, stringResource(R.string.export), Muted) { vm.open(Screen.Export(id)) }
            }
        }
    }

    if (renaming) {
        var title by remember { mutableStateOf(doc.document.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.title)) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.rename(id, title); renaming = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_document_q)) },
            text = { Text(stringResource(R.string.delete_document_body)) },
            confirmButton = {
                TextButton(onClick = { deleting = false; vm.deleteDocument(id) }) { Text(stringResource(R.string.delete), color = Color(0xFFD92D20)) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (tagging) TagDialog(doc.document.tagList, { vm.setTags(id, it) }) { tagging = false }
    if (signing) SignaturePicker(vm, onDismiss = { signing = false }) { sig ->
        signing = false
        vm.open(Screen.Markup(id, 0, sign = true, signature = sig))
    }
    if (reordering) {
        ModalBottomSheet(onDismissRequest = { reordering = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Color.White) {
            ReorderSheet(doc, store) { ids -> vm.reorder(id, ids); reordering = false }
        }
    }
}

private fun Modifier.dashedBorder() = this.then(
    Modifier.border(1.dp, Faint, RoundedCornerShape(8.dp))
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagDialog(current: List<String>, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val selected = remember { mutableStateListOf(*current.toTypedArray()) }
    var newTag by remember { mutableStateOf("") }
    val options = (Tags.builtIn + current).distinct()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tags)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in (options + selected).distinct()) {
                        val on = t in selected
                        Box(
                            Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(if (on) Ink else Color.White)
                                .border(1.dp, if (on) Ink else Line, RoundedCornerShape(17.dp))
                                .clickable { if (on) selected.remove(t) else selected.add(t) }.padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(tagLabel(t), style = txt(13, FontWeight.SemiBold, if (on) Color.White else Muted)) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newTag, { newTag = it }, label = { Text(stringResource(R.string.new_tag)) }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(enabled = newTag.isNotBlank(), onClick = { selected.add(newTag.trim()); newTag = "" }) { Text(stringResource(R.string.add)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(selected.toList()); onDismiss() }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ReorderSheet(doc: DocumentWithPages, store: PageStore, onDone: (List<String>) -> Unit) {
    val order = remember { mutableStateListOf(*doc.orderedPages.toTypedArray()) }
    Column(Modifier.navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.reorder), style = txt(17, FontWeight.SemiBold), modifier = Modifier.weight(1f))
            LinkButton(stringResource(R.string.done), bold = true) { onDone(order.map { it.id }) }
        }
        LazyColumn(Modifier.heightIn(max = 540.dp)) {
            itemsIndexed(order, key = { _, p -> p.id }) { i, page ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Paper(store.thumb(page.id), page.version, Modifier.size(40.dp, 54.dp), radius = 3.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(stringResource(R.string.page_n, i + 1), style = txt(15), modifier = Modifier.weight(1f))
                    IconButton(enabled = i > 0, onClick = { order.add(i - 1, order.removeAt(i)) }) {
                        Icon(Icons.Outlined.ArrowUpward, stringResource(R.string.move_up), tint = if (i > 0) Ink else Line)
                    }
                    IconButton(enabled = i < order.lastIndex, onClick = { order.add(i + 1, order.removeAt(i)) }) {
                        Icon(Icons.Outlined.ArrowDownward, stringResource(R.string.move_down), tint = if (i < order.lastIndex) Ink else Line)
                    }
                }
            }
        }
    }
}
