package com.docscan.app.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.CallMerge
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.SearchText
import com.docscan.app.data.Tags
import com.docscan.app.image.PageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The order of the documents in the Files tab. */
enum class FileSort(val label: Int) { NEWEST(R.string.sort_newest), NAME(R.string.sort_name), PAGES(R.string.sort_pages) }

/** What the person typed, filtered and picked in the Files tab. */
@Stable
internal class Files(sort: FileSort, grid: Boolean) {
    var query by mutableStateOf("")
    /** "" = every tag. */
    var tag by mutableStateOf("")
    var sort by mutableStateOf(sort)
    var grid by mutableStateOf(grid)
    var selecting by mutableStateOf(false)
    val chosen = mutableStateListOf<Long>()
    fun endSelection() { selecting = false; chosen.clear() }
    fun toggle(id: Long) { if (!chosen.remove(id)) chosen.add(id) }
}

@Composable
internal fun rememberFiles(documents: List<DocumentWithPages>?, vm: AppViewModel): Files {
    val files = remember { Files(FileSort.entries.find { it.name == vm.repo.settings.fileSort } ?: FileSort.NEWEST, vm.repo.settings.fileGrid) }
    // Another tab, or the search closed: what was typed or picked is over.
    LaunchedEffect(vm.tab) { if (vm.tab != Tab.FILES) { files.endSelection(); files.tag = "" } }
    LaunchedEffect(vm.searching) { if (!vm.searching) files.query = "" }
    LaunchedEffect(documents) {
        if (documents != null) { val here = documents.map { it.document.id }.toSet(); files.chosen.removeAll { it !in here } }
    }
    return files
}

@Composable
internal fun FilesTab(documents: List<DocumentWithPages>?, files: Files, vm: AppViewModel, act: HomeActions) {
    var newFolder by remember { mutableStateOf(false) }
    val all = documents.orEmpty()
    val folder = vm.folder
    val folders = vm.folders(all)
    val q = files.query.trim()
    // Every document's name and text, made comparable away from the screen's thread.
    val index by produceMainState(emptyMap<Long, String>(), all, vm.searching) {
        if (vm.searching) value = withContext(Dispatchers.Default) {
            all.associate { it.document.id to SearchText.fold(it.document.title + "\n" + it.allText) }
        }
    }
    val wanted = remember(q) { SearchText.fold(q) }
    // A search or a tag looks everywhere; otherwise the open folder, or the documents outside folders.
    val everywhere = q.isNotEmpty() || (files.tag.isNotEmpty() && folder == null)
    val found = all.filter {
        (files.tag.isEmpty() || files.tag in it.document.tagList) &&
            if (q.isNotEmpty()) it.document.title.contains(q, true) || index[it.document.id]?.contains(wanted) == true
            else everywhere || it.document.folder == folder.orEmpty()
    }
    val shown = when (files.sort) {
        FileSort.NEWEST -> found
        FileSort.NAME -> { val byName = java.text.Collator.getInstance(); found.sortedWith { a, b -> byName.compare(a.document.title, b.document.title) } }
        FileSort.PAGES -> found.sortedByDescending { it.pages.size }
    }
    val shownFolders = if (folder == null && !everywhere && !files.selecting) folders else emptyList()
    fun open(d: DocumentWithPages) { if (files.selecting) files.toggle(d.document.id) else vm.open(Screen.Document(d.document.id)) }

    BackHandler(vm.searching) { vm.searching = false }
    BackHandler(files.selecting) { files.endSelection() }

    Column(Modifier.fillMaxSize()) {
        when {
            files.selecting -> SelectionTitle(files, shown)
            vm.searching -> SearchField(files.query, { files.query = it }, stringResource(R.string.home_search)) { vm.searching = false }
            folder != null -> FolderTitle(folder, vm)
            else -> TabTitle(stringResource(R.string.tab_files)) {
                IconButton({ vm.searching = true }, Modifier.testTag("files_search")) { Icon(Icons.Outlined.Search, stringResource(R.string.home_search), tint = Ink) }
            }
        }
        // Large text: the three stand on top of each other, so no word breaks in two.
        val big = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
        if (!vm.searching && !files.selecting && folder == null) {
            val around = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)
            if (big) Column(around, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) { FileAction(Icons.Outlined.PictureAsPdf, R.string.files_import, act.pdf) }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) { FileAction(Icons.Outlined.PhotoLibrary, R.string.import_photos, act.photos) }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) { FileAction(Icons.Outlined.CreateNewFolder, R.string.new_folder) { newFolder = true } }
            } else Row(around.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FileAction(Icons.Outlined.PictureAsPdf, R.string.files_import, act.pdf)
                FileAction(Icons.Outlined.PhotoLibrary, R.string.import_photos, act.photos)
                FileAction(Icons.Outlined.CreateNewFolder, R.string.new_folder) { newFolder = true }
            }
        } else Box(Modifier.height(12.dp))
        Column(Modifier.weight(1f).fillMaxWidth().clip(SheetShape).background(Card)) {
            Controls(files, all, shown.size, vm)
            val nothing: Pair<String, String?>? = when {
                documents == null || shown.isNotEmpty() || shownFolders.isNotEmpty() -> null
                q.isNotEmpty() -> stringResource(R.string.no_results, q) to stringResource(R.string.no_results_body)
                files.tag.isNotEmpty() -> stringResource(R.string.no_tagged, tagLabel(files.tag)) to null
                folder != null -> stringResource(R.string.folder_empty) to stringResource(R.string.folder_empty_body)
                else -> stringResource(R.string.home_empty) to stringResource(R.string.home_empty_body)
            }
            val around = PaddingValues(start = 16.dp, end = 16.dp, bottom = 48.dp)
            if (files.grid) LazyVerticalGrid(
                GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = around,
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(shownFolders, key = { "f:$it" }, span = { GridItemSpan(maxLineSpan) }) { f -> FolderRow(f, all.count { it.document.folder == f }) { vm.folder = f } }
                items(shown, key = { it.document.id }) { d -> DocTile(d, files) { open(d) } }
                if (nothing != null) item(span = { GridItemSpan(maxLineSpan) }) { Empty(nothing.first, nothing.second) }
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = around) {
                items(shownFolders, key = { "f:$it" }) { f -> FolderRow(f, all.count { it.document.folder == f }) { vm.folder = f } }
                items(shown, key = { it.document.id }) { d ->
                    DocRow(
                        d, onShare = { vm.sharing = d.document.id },
                        end = if (files.selecting) ({ Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Tick(d.document.id in files.chosen) } }) else null,
                    ) { open(d) }
                }
                if (nothing != null) item { Empty(nothing.first, nothing.second) }
            }
        }
    }
    if (newFolder) FolderNameDialog(stringResource(R.string.new_folder), "", { newFolder = false }) {
        vm.createFolder(it); newFolder = false; vm.folder = it
    }
}

@Composable
private fun RowScope.FileAction(icon: ImageVector, label: Int, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).fillMaxHeight().heightIn(min = 76.dp).card().clickable(role = Role.Button, onClick = onClick).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = Ink)
        Text(stringResource(label), style = txt(14, FontWeight.SemiBold), modifier = Modifier.padding(top = 6.dp))
    }
}

/** "All (4)" with the tags behind it, then sort, grid and select. */
@Composable
private fun Controls(files: Files, all: List<DocumentWithPages>, count: Int, vm: AppViewModel) {
    var tags by remember { mutableStateOf(false) }
    var sorts by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Row(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(RadiusElement)).clickable(role = Role.DropdownList) { tags = true }
                    .padding(horizontal = 8.dp).testTag("files_tags"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val name = if (files.tag.isEmpty()) stringResource(R.string.tag_all) else tagLabel(files.tag)
                Text(stringResource(R.string.files_tag_count, name, localNumber(count)), style = txt(19, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Outlined.KeyboardArrowDown, null, tint = Ink)
            }
            DropdownMenu(tags, { tags = false }) {
                for (t in listOf("") + (Tags.builtIn + all.flatMap { it.document.tagList }).distinct()) DropdownMenuItem(
                    text = { Text(if (t.isEmpty()) stringResource(R.string.tag_all) else tagLabel(t)) },
                    trailingIcon = { if (t == files.tag) Icon(Icons.Outlined.Check, null, tint = Accent) },
                    onClick = { files.tag = t; tags = false },
                )
            }
        }
        Box {
            IconButton({ sorts = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, stringResource(R.string.files_sort), tint = Ink) }
            DropdownMenu(sorts, { sorts = false }) {
                for (s in FileSort.entries) DropdownMenuItem(
                    text = { Text(stringResource(s.label)) }, trailingIcon = { if (s == files.sort) Icon(Icons.Outlined.Check, null, tint = Accent) },
                    onClick = { files.sort = s; vm.repo.settings.fileSort = s.name; sorts = false },
                )
            }
        }
        IconButton({ files.grid = !files.grid; vm.repo.settings.fileGrid = files.grid }) {
            Icon(
                if (files.grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                stringResource(if (files.grid) R.string.files_list else R.string.files_grid), tint = Ink,
            )
        }
        IconButton({ if (files.selecting) files.endSelection() else files.selecting = true }, enabled = count > 0) {
            Icon(Icons.Outlined.CheckBox, stringResource(if (files.selecting) R.string.cancel_selection else R.string.files_select), tint = if (count > 0) Ink else TextDisabled)
        }
    }
}

/** A search field in place of the title, with the way back. */
@Composable
internal fun SearchField(value: String, onChange: (String) -> Unit, hint: String, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = Ink) }
        Row(
            Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(RadiusContainer)).background(Card)
                .border(2.dp, Accent, RoundedCornerShape(RadiusContainer)).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Outlined.Search, null, tint = Sub)
            // The hint lives inside the field, so a screen reader hears the field and its name as one.
            BasicTextField(
                value, onChange, singleLine = true, textStyle = txt(16), cursorBrush = SolidColor(Accent),
                modifier = Modifier.weight(1f).focusRequester(focus).testTag("search_field"),
                decorationBox = { field ->
                    Box {
                        if (value.isEmpty()) Text(hint, style = txt(16, color = Sub), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        field()
                    }
                },
            )
        }
    }
}

@Composable
private fun FolderTitle(folder: String, vm: AppViewModel) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ vm.folder = null }, Modifier.testTag("folder_back")) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = Ink) }
        Text(folder, style = txt(22, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Box {
            IconButton({ menu = true }) { Icon(Icons.Outlined.MoreHoriz, stringResource(R.string.more), tint = Ink) }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.rename_folder)) }, onClick = { menu = false; renaming = true })
                DropdownMenuItem(text = { Text(stringResource(R.string.delete_folder), color = ErrorText) }, onClick = { menu = false; deleting = true })
            }
        }
    }
    if (renaming) FolderNameDialog(stringResource(R.string.rename_folder), folder, { renaming = false }) { vm.renameFolder(folder, it); renaming = false }
    if (deleting) SheetDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(R.string.delete_folder_q, folder)) },
        text = { Text(stringResource(R.string.delete_folder_body)) },
        confirmButton = { TextButton(onClick = { deleting = false; vm.deleteFolder(folder) }) { Text(stringResource(R.string.delete_folder), color = ErrorText) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun SelectionTitle(files: Files, shown: List<DocumentWithPages>) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 8.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        LinkButton(stringResource(R.string.cancel)) { files.endSelection() }
        Text(stringResource(R.string.n_selected, files.chosen.size), style = txt(16, FontWeight.SemiBold), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        LinkButton(stringResource(R.string.select_all)) { files.chosen.clear(); files.chosen.addAll(shown.map { it.document.id }) }
    }
}

/** In place of the tabs while documents are picked: move, merge, delete. */
@Composable
internal fun SelectionBar(files: Files, vm: AppViewModel) {
    var moving by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val n = files.chosen.size
    Column(Modifier.fillMaxWidth().background(Card)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp)) {
            NavItem(Icons.AutoMirrored.Outlined.DriveFileMove, stringResource(R.string.move_to_folder), if (n > 0) Ink else TextDisabled, enabled = n > 0) { moving = true }
            NavItem(Icons.Outlined.CallMerge, stringResource(R.string.merge), if (n > 1) Ink else TextDisabled, enabled = n > 1) { merging = true }
            NavItem(Icons.Outlined.DeleteOutline, stringResource(R.string.delete), if (n > 0) ErrorText else TextDisabled, enabled = n > 0) { deleting = true }
        }
    }
    val number = localNumber(n)
    if (moving) FolderPicker(vm, vm.folder.orEmpty(), { moving = false }) { f -> moving = false; vm.setFolder(files.chosen.toList(), f); files.endSelection() }
    if (merging) PickerSheet(
        pluralStringResource(R.plurals.merge_docs_q, n, number), { merging = false },
        buttons = {
            SheetButton(stringResource(R.string.cancel)) { merging = false }
            SheetButton(stringResource(R.string.merge), primary = true) { merging = false; vm.merge(files.chosen.first(), files.chosen.drop(1)); files.endSelection() }
        },
    ) { Text(stringResource(R.string.files_merge_body), style = txt(15, color = Sub)) }
    if (deleting) SheetDialog(
        onDismissRequest = { deleting = false },
        title = { Text(pluralStringResource(R.plurals.delete_docs_q, n, number)) },
        text = { Text(stringResource(R.string.files_delete_body)) },
        confirmButton = { TextButton(onClick = { deleting = false; vm.deleteDocuments(files.chosen.toList()); files.endSelection() }) { Text(stringResource(R.string.delete), color = ErrorText) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Tick(on: Boolean) {
    Box(
        // Merged into the row or tile, so a screen reader says ticked or not ticked.
        Modifier.semantics { toggleableState = ToggleableState(on) }.size(24.dp).clip(CircleShape).background(if (on) Accent else Card).border(2.dp, if (on) Accent else Control, CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (on) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = Color.White) }
}

@Composable
private fun FolderRow(name: String, count: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().testTag("folder_tile").clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(60.dp).clip(RoundedCornerShape(RadiusContainer)).background(Ground), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Folder, null, tint = Ink)
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = txt(16, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.files_folder, pluralStringResource(R.plurals.doc_count, count, localNumber(count))), style = txt(14, color = Sub))
        }
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Sub) }
    }
}

@Composable
private fun DocTile(doc: DocumentWithPages, files: Files, onClick: () -> Unit) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    val first = doc.orderedPages.firstOrNull()
    Column(Modifier.testTag("doc_card").clip(RoundedCornerShape(RadiusElement)).clickable(onClick = onClick)) {
        val picked = files.selecting && doc.document.id in files.chosen
        Box(Modifier.fillMaxWidth().aspectRatio(0.76f).clip(RoundedCornerShape(RadiusElement)).border(if (picked) 3.dp else 1.dp, if (picked) Accent else Line, RoundedCornerShape(RadiusElement))) {
            if (first != null) FileImage(store.thumb(first.id), first.version, Modifier.fillMaxSize())
            if (files.selecting) Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { Tick(doc.document.id in files.chosen) }
        }
        Text(doc.document.title, style = txt(14, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(pluralStringResource(R.plurals.page_count, doc.pages.size, doc.pages.size), style = txt(12, color = Sub), maxLines = 1)
    }
}

/** Asks for a document's name. */
@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    PickerSheet(
        title, onDismiss,
        buttons = {
            SheetButton(stringResource(R.string.cancel), onClick = onDismiss)
            SheetButton(stringResource(R.string.save), primary = true, enabled = name.isNotBlank()) { onSave(name.trim()) }
        },
    ) {
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.title)) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("doc_name"))
    }
}

/** Asks for a folder name. */
@Composable
fun FolderNameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    PickerSheet(
        title, onDismiss,
        buttons = {
            SheetButton(stringResource(R.string.cancel), onClick = onDismiss)
            SheetButton(stringResource(R.string.save), primary = true, enabled = name.isNotBlank()) { onSave(name.trim()) }
        },
    ) {
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.folder_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("folder_name"))
    }
}
