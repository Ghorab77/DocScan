package com.docscan.app.ui

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.selection.toggleable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import com.docscan.app.image.ImageProcessor
import com.docscan.app.export.ExportFormat
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.draw.shadow
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.foundation.Image
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.SwapVert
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.SmartTitle
import com.docscan.app.data.Tags
import com.docscan.app.ocr.ocrLinesFromJson
import com.docscan.app.image.PageStore

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DocumentScreen(
    doc: DocumentWithPages,
    ocrQueue: Set<String>,
    vm: AppViewModel,
    onAddPages: () -> Unit,
    onImport: () -> Unit,
    onImportPdf: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    val pages = doc.orderedPages
    val id = doc.document.id
    var menu by remember { mutableStateOf(false) }
    val saveToPhotos = rememberSaveToPhotos(vm)
    val print = rememberPrint(vm)
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    // What a tool or the camera opened this document for.
    val (asked, askedPage) = remember { vm.takeDocStart() }
    var reordering by remember { mutableStateOf(asked == DocStart.REORDER) }
    var tagging by remember { mutableStateOf(false) }
    var signing by remember { mutableStateOf(asked == DocStart.SIGN) }
    var signPage by remember { mutableIntStateOf(askedPage) }
    var merging by remember { mutableStateOf(asked == DocStart.MERGE) }
    var filing by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(asked == DocStart.SELECT) }
    val chosen = remember { mutableStateListOf<String>() }
    var movingPages by remember { mutableStateOf(false) }
    var deletingPages by remember { mutableStateOf(false) }
    fun endSelection() { selecting = false; chosen.clear() }
    val chosenInOrder = { pages.map { it.id }.filter { it in chosen } }
    val edit = { vm.open(Screen.Page(id, 0)) }
    // The scan just arrived: said once, for a moment.
    LaunchedEffect(vm.justSaved) { if (vm.justSaved) { delay(2600); vm.justSaved = false } }
    BackHandler(selecting) { endSelection() }
    val reading = pages.count { it.id in ocrQueue }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(Ground)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selecting) {
                LinkButton(stringResource(R.string.cancel)) { endSelection() }
                Text(
                    stringResource(R.string.n_selected, chosen.size), style = txt(16, FontWeight.SemiBold),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f),
                )
                LinkButton(stringResource(R.string.select_all)) { chosen.clear(); chosen.addAll(pages.map { it.id }) }
            } else {
            IconButton({ vm.back() }, Modifier.testTag("doc_back")) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = Ink) }
            val rename = stringResource(R.string.rename)
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(RadiusElement)).clickable(role = Role.Button, onClickLabel = rename) { renaming = true }
                    .padding(horizontal = 4.dp).testTag("doc_title"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(doc.document.title, style = txt(19, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp), tint = Sub)
            }
            IconButton({ tagging = true }) { Icon(Icons.AutoMirrored.Outlined.Label, stringResource(R.string.doc_tags), tint = Ink) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreHoriz, stringResource(R.string.more), tint = Ink) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.text)) }, onClick = { menu = false; vm.open(Screen.Text(id, null)) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.sign)) }, onClick = { menu = false; signPage = 0; signing = true })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(stringResource(R.string.reorder)) }, enabled = pages.size > 1, onClick = { menu = false; reordering = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.select_pages)) }, onClick = { menu = false; selecting = true })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(stringResource(R.string.import_photos)) }, onClick = { menu = false; onImport() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.import_pdf)) }, onClick = { menu = false; onImportPdf() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.merge_with)) }, onClick = { menu = false; merging = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.move_to_folder)) }, onClick = { menu = false; filing = true })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(stringResource(R.string.save_to_photos)) }, enabled = !saveToPhotos.working(), onClick = { menu = false; saveToPhotos.run(doc, com.docscan.app.export.Quality.BEST) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.print)) }, onClick = { menu = false; print(doc) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.read_text_again)) }, onClick = { menu = false; vm.readAgain(doc) })
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete_document), color = ErrorText) },
                        onClick = { menu = false; deleting = true },
                    )
                }
            }
            }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                val meta = txt(14, color = Sub)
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
                        Text(stringResource(R.string.text_recognized), style = txt(14, FontWeight.Medium, Green))
                    }
                }
            }
            if (doc.document.tagList.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in doc.document.tagList) {
                    Box(
                        Modifier.minimumInteractiveComponentSize().height(28.dp).clip(RoundedCornerShape(RadiusElement)).background(Card).border(1.dp, Line, RoundedCornerShape(RadiusElement))
                            .clickable { tagging = true }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(tagLabel(t), style = txt(12, FontWeight.SemiBold, Muted)) }
                }
            }
        }
        // One page is shown large, as on paper; several as a grid.
        if (pages.size == 1 && !selecting) Box(
            Modifier.weight(1f).fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 20.dp).testTag("page_0")
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.doc_edit), onClick = edit),
            contentAlignment = Alignment.Center,
        ) { LargePage(store, pages[0].id, pages[0].version, stringResource(R.string.page_n, 1)) }
        else LazyVerticalGrid(
            columns = GridCells.Adaptive(140.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(pages, key = { _, p -> p.id }) { i, page ->
                val on = page.id in chosen
                Column(
                    Modifier.testTag("page_$i").clip(RoundedCornerShape(RadiusElement)).then(
                        if (selecting) Modifier.toggleable(on, role = androidx.compose.ui.semantics.Role.Checkbox) { if (it) chosen.add(page.id) else chosen.remove(page.id) }
                        else Modifier.clickable { vm.open(Screen.Page(id, i)) }
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box {
                        Paper(store.thumb(page.id), page.version, Modifier.fillMaxWidth().aspectRatio(0.72f))
                        if (selecting) Box(
                            Modifier.align(Alignment.TopStart).padding(6.dp).size(24.dp).clip(CircleShape)
                                .background(if (on) Accent else Color.White.copy(alpha = 0.9f))
                                .border(2.dp, if (on) Accent else Control, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { if (on) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = Color.White) }
                        if (page.id in ocrQueue) CircularProgressIndicator(
                            Modifier.align(Alignment.TopEnd).padding(6.dp).size(14.dp), strokeWidth = 2.dp, color = Accent,
                        )
                    }
                    Text(localNumber(i + 1), style = txt(14, FontWeight.SemiBold, Muted))
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Card)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            if (selecting) Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp)) {
                val some = chosen.isNotEmpty()
                val tint = if (some) Muted else TextDisabled
                NavItem(Icons.AutoMirrored.Outlined.NoteAdd, stringResource(R.string.new_document), tint, enabled = some) {
                    if (some) { vm.extractPages(chosenInOrder(), context.getString(R.string.extract_title, doc.document.title)); endSelection() }
                }
                NavItem(Icons.AutoMirrored.Outlined.DriveFileMove, stringResource(R.string.move_to), tint, enabled = some) { movingPages = true }
                NavItem(Icons.Outlined.Dashboard, stringResource(R.string.collage), tint, enabled = some) {
                    if (some) { vm.collage(id, chosenInOrder()); endSelection() }
                }
                NavItem(Icons.Outlined.DeleteOutline, stringResource(R.string.delete), if (some) ErrorText else TextDisabled, enabled = some) { deletingPages = true }
            } else {
                // Large text: Share moves under the four, so their words have room and do not break.
                val scale = LocalDensity.current.fontScale
                val actions: @Composable RowScope.() -> Unit = {
                    NavItem(Icons.Outlined.AddAPhoto, stringResource(R.string.doc_add), Ink, onClick = onAddPages)
                    NavItem(Icons.Outlined.Edit, stringResource(R.string.doc_edit), Ink, onClick = edit)
                    NavItem(Icons.Outlined.Description, stringResource(R.string.to_word), Ink) { vm.shareAs(id, ExportFormat.DOCX) }
                    NavItem(Icons.Outlined.TableChart, stringResource(R.string.recognize_table), Ink) { vm.shareAs(id, ExportFormat.XLSX) }
                }
                val share: @Composable (Modifier) -> Unit = { m ->
                    PrimaryButton(stringResource(R.string.share), m.testTag("doc_share"), icon = if (scale <= 1.15f || scale > 1.3f) Icons.Outlined.IosShare else null) { vm.sharing = id }
                }
                val around = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)
                if (scale > 1.3f) Column(around) {
                    Row(Modifier.fillMaxWidth(), content = actions)
                    share(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp))
                } else Row(around, verticalAlignment = Alignment.CenterVertically) {
                    actions()
                    Spacer(Modifier.width(4.dp))
                    share(Modifier.weight(1.9f))
                }
            }
        }
    }
        AnimatedVisibility(
            vm.justSaved, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 96.dp),
            enter = fadeIn(tween(Motion.FAST)), exit = fadeOut(tween(Motion.FAST)),
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(RadiusContainer)).background(Ink).padding(horizontal = 18.dp, vertical = 14.dp)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag("doc_saved"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Outlined.Check, null, Modifier.size(20.dp), tint = LiveEdge)
                Text(stringResource(R.string.saved_in_app), style = txt(16, FontWeight.SemiBold, Color.White))
            }
        }
    }

    if (renaming) {
        var title by remember { mutableStateOf(TextFieldValue(doc.document.title, TextRange(0, doc.document.title.length))) }
        val focus = remember { FocusRequester() }
        fun close() { renaming = false }
        PickerSheet(
            title = stringResource(R.string.rename), onDismiss = { close() },
            buttons = {
                SheetButton(stringResource(R.string.cancel)) { close() }
                SheetButton(stringResource(R.string.save), primary = true, enabled = title.text.isNotBlank()) { vm.rename(id, title.text); close() }
            },
        ) {
            OutlinedTextField(
                title, { title = it }, label = { Text(stringResource(R.string.title)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("title_field"),
            )
            // The page's own heading, one tap away.
            val heading = remember(doc) { SmartTitle.from(ocrLinesFromJson(doc.orderedPages.firstOrNull()?.ocrJson)) }
            if (heading != null && heading != title.text) Box(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(RadiusElement))
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { title = TextFieldValue(heading, TextRange(heading.length)) }
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text(stringResource(R.string.use_name, heading), style = txt(15, FontWeight.Medium, Accent)) }
            // The sheet composes its content in its own window: ask for focus once the field is there.
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        }
    }
    if (deleting) {
        SheetDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_document_q)) },
            text = { Text(stringResource(R.string.delete_document_body)) },
            confirmButton = {
                TextButton(onClick = { deleting = false; vm.deleteDocument(id) }) { Text(stringResource(R.string.delete), color = ErrorText) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (merging) DocumentPicker(
        title = stringResource(R.string.merge_with), others = vm.documents.value.orEmpty().filter { it.document.id != id },
        multiple = true, confirm = stringResource(R.string.merge), onDismiss = { merging = false },
    ) { ids -> merging = false; vm.merge(id, ids) }
    if (movingPages) DocumentPicker(
        title = stringResource(R.string.move_to), others = vm.documents.value.orEmpty().filter { it.document.id != id },
        multiple = false, confirm = stringResource(R.string.move), onDismiss = { movingPages = false },
    ) { ids -> movingPages = false; ids.firstOrNull()?.let { vm.movePages(chosenInOrder(), it) }; endSelection() }
    if (deletingPages) SheetDialog(
        onDismissRequest = { deletingPages = false },
        title = { Text(pluralStringResource(R.plurals.delete_pages_q, chosen.size, chosen.size)) },
        text = { Text(stringResource(R.string.cant_undo)) },
        confirmButton = {
            TextButton(onClick = { deletingPages = false; vm.deletePages(chosenInOrder()); endSelection() }) {
                Text(stringResource(if (chosen.size == 1) R.string.delete_page else R.string.delete_pages), color = ErrorText)
            }
        },
        dismissButton = { TextButton(onClick = { deletingPages = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (filing) FolderPicker(vm, doc.document.folder, onDismiss = { filing = false }) { f -> filing = false; vm.setFolder(id, f) }
    if (tagging) TagDialog(doc.document.tagList, { vm.setTags(id, it) }) { tagging = false }
    if (signing) SignaturePicker(vm, onDismiss = { signing = false }) { sig ->
        signing = false
        vm.open(Screen.Markup(id, signPage.coerceIn(0, pages.lastIndex.coerceAtLeast(0)), sign = true, signature = sig))
    }
    if (reordering) {
        ModalBottomSheet(onDismissRequest = { reordering = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card) {
            ReorderSheet(doc, store) { ids -> vm.reorder(id, ids); reordering = false }
        }
    }
}

/** The page itself, sharp: the small picture first at the same size, then the full one. */
@Composable
private fun LargePage(store: PageStore, page: String, version: Int, label: String) {
    val picture by produceMainState<ImageBitmap?>(null, page, version) {
        suspend fun read(file: java.io.File) = withContext(Dispatchers.IO) { runCatching { ImageProcessor.decodeFile(file, 1600) }.getOrNull()?.asImageBitmap() }
        if (value == null) value = read(store.thumb(page))
        read(store.rendered(page))?.let { value = it }
    }
    picture?.let {
        Image(it, label, Modifier.aspectRatio(it.width.toFloat() / it.height).shadow(6.dp, RoundedCornerShape(4.dp)).clip(RoundedCornerShape(4.dp)).background(Card), contentScale = ContentScale.Fit)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagDialog(current: List<String>, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val selected = remember { mutableStateListOf(*current.toTypedArray()) }
    var newTag by remember { mutableStateOf("") }
    val options = (Tags.builtIn + current).distinct()
    SheetDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tags)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in (options + selected).distinct()) {
                        val on = t in selected
                        Box(
                            Modifier.minimumInteractiveComponentSize().height(34.dp).clip(RoundedCornerShape(17.dp)).background(if (on) Ink else Color.White)
                                .border(1.dp, if (on) Ink else Line, RoundedCornerShape(17.dp))
                                .toggleable(on, role = androidx.compose.ui.semantics.Role.Checkbox) { if (it) selected.add(t) else selected.remove(t) }.padding(horizontal = 14.dp),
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
                        Icon(Icons.Outlined.ArrowUpward, stringResource(R.string.move_up), tint = if (i > 0) Ink else TextDisabled)
                    }
                    IconButton(enabled = i < order.lastIndex, onClick = { order.add(i + 1, order.removeAt(i)) }) {
                        Icon(Icons.Outlined.ArrowDownward, stringResource(R.string.move_down), tint = if (i < order.lastIndex) Ink else TextDisabled)
                    }
                }
            }
        }
    }
}

/** Pick other documents (several for merging, one for moving pages). */
@Composable
internal fun DocumentPicker(
    title: String, others: List<DocumentWithPages>, multiple: Boolean, confirm: String,
    onDismiss: () -> Unit, onPick: (List<Long>) -> Unit,
) {
    val picked = remember { mutableStateListOf<Long>() }
    PickerSheet(
        title = title, onDismiss = onDismiss,
        buttons = {
            SheetButton(stringResource(R.string.cancel), onClick = onDismiss)
            SheetButton(confirm, primary = true, enabled = picked.isNotEmpty()) { onPick(picked.toList()) }
        },
    ) {
            if (others.isEmpty()) Text(stringResource(R.string.no_other_documents), style = txt(14, color = Sub))
            else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                itemsIndexed(others, key = { _, d -> d.document.id }) { _, d ->
                    val on = d.document.id in picked
                    Row(
                        Modifier.fillMaxWidth().testTag("pick_doc").clip(RoundedCornerShape(RadiusElement)).clickable {
                            if (!multiple) picked.clear()
                            if (on) picked.remove(d.document.id) else picked.add(d.document.id)
                        }.heightIn(min = 52.dp).padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier.size(22.dp).clip(if (multiple) RoundedCornerShape(RadiusInner) else CircleShape)
                                .background(if (on) Accent else Card).border(2.dp, if (on) Accent else Control, if (multiple) RoundedCornerShape(RadiusInner) else CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { if (on) Icon(Icons.Outlined.Check, null, Modifier.size(15.dp), tint = Color.White) }
                        Column(Modifier.weight(1f)) {
                            Text(d.document.title, style = txt(15, FontWeight.Medium), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(pluralStringResource(R.plurals.page_count, d.pages.size, d.pages.size), style = txt(12, color = Sub))
                        }
                    }
                }
            }
    }
}

/** Choose a folder for the document, or none, or make a new one. */
@Composable
internal fun FolderPicker(vm: AppViewModel, current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var making by remember { mutableStateOf(false) }
    if (making) {
        FolderNameDialog(stringResource(R.string.new_folder), "", { making = false }) { onPick(it) }
        return
    }
    val folders = vm.folders(vm.documents.value.orEmpty())
    PickerSheet(
        title = stringResource(R.string.move_to_folder), onDismiss = onDismiss,
        buttons = { SheetButton(stringResource(R.string.cancel), onClick = onDismiss) },
    ) {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                itemsIndexed(listOf("") + folders, key = { _, f -> "f:$f" }) { _, f ->
                    Row(
                        Modifier.fillMaxWidth().testTag("pick_folder").clip(RoundedCornerShape(RadiusElement)).clickable { onPick(f) }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(if (f.isEmpty()) Icons.Outlined.Description else Icons.Outlined.Folder, null, tint = Accent)
                        Text(if (f.isEmpty()) stringResource(R.string.no_folder) else f, style = txt(15, if (f == current) FontWeight.Bold else FontWeight.Normal), modifier = Modifier.weight(1f))
                        if (f == current) Icon(Icons.Outlined.Check, null, tint = Accent)
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(RadiusElement)).clickable { making = true }.padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Outlined.CreateNewFolder, null, tint = Accent)
                        Text(stringResource(R.string.new_folder), style = txt(15, FontWeight.Medium, Accent))
                    }
                }
            }
    }
}
