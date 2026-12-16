package com.docscan.app.ui

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.SearchText
import com.docscan.app.data.Tags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.docscan.app.image.PageStore

@Composable
fun LibraryScreen(
    documents: List<DocumentWithPages>?,
    vm: AppViewModel,
    onOpen: (Long) -> Unit,
    onScan: () -> Unit,
    onImport: () -> Unit,
    onImportPdf: () -> Unit,
    onSettings: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var chip by rememberSaveable { mutableStateOf("") } // "" = All
    var importMenu by remember { mutableStateOf(false) }
    var folderMenu by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf(false) }
    var renameFolder by remember { mutableStateOf(false) }
    var deleteFolder by remember { mutableStateOf(false) }
    val folder = vm.folder
    val q = query.trim()
    val all = documents.orEmpty()
    val folders = vm.folders(all)
    // Every document's name and text, made comparable away from the screen's thread.
    val index by produceState(emptyMap<Long, String>(), all, q.isNotEmpty()) {
        if (q.isNotEmpty()) value = withContext(Dispatchers.Default) {
            all.associate { it.document.id to SearchText.fold(it.document.title + "\n" + it.allText) }
        }
    }
    val wanted = remember(q) { SearchText.fold(q) }
    // A search looks everywhere; otherwise show the open folder (or the documents outside folders).
    val shown = all.filter {
        (chip.isEmpty() || chip in it.document.tagList) &&
            (if (q.isEmpty()) it.document.folder == folder.orEmpty() else it.document.title.contains(q, true) || index[it.document.id]?.contains(wanted) == true)
    }
    val chips = listOf("") + (Tags.builtIn + all.flatMap { it.document.tagList }).distinct()

    Box(Modifier.fillMaxSize().background(Ground)) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(Icons.Outlined.Settings, stringResource(R.string.settings), onSettings)
                    Spacer(Modifier.weight(1f))
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Card).border(1.dp, Line, RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = Green)
                        Text(stringResource(R.string.on_device_only), style = txt(12, FontWeight.Medium, Muted))
                    }
                    Spacer(Modifier.weight(1f))
                    Box {
                        CircleButton(Icons.Outlined.PhotoLibrary, stringResource(R.string.import_title)) { importMenu = true }
                        DropdownMenu(expanded = importMenu, onDismissRequest = { importMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.import_photos)) },
                                leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, null) },
                                onClick = { importMenu = false; onImport() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.import_pdf)) },
                                leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, null) },
                                onClick = { importMenu = false; onImportPdf() },
                            )
                        }
                    }
                }
                if (folder != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BackLink(stringResource(R.string.documents)) { vm.folder = null }
                    Spacer(Modifier.weight(1f))
                    Box {
                        IconButton(onClick = { folderMenu = true }) { Icon(Icons.Outlined.MoreHoriz, stringResource(R.string.more), tint = Accent) }
                        DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.rename_folder)) }, onClick = { folderMenu = false; renameFolder = true })
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete_folder), color = ErrorText) },
                                onClick = { folderMenu = false; deleteFolder = true },
                            )
                        }
                    }
                }
                Text(folder ?: stringResource(R.string.documents), style = txt(34, FontWeight.Bold), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Row(
                    Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(RadiusContainer)).background(Field).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = Sub)
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text(stringResource(R.string.search_hint), style = txt(16, color = Sub), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        BasicTextField(query, { query = it }, singleLine = true, textStyle = txt(16), cursorBrush = SolidColor(Accent), modifier = Modifier.fillMaxWidth())
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in chips) {
                        val on = c == chip
                        Box(
                            Modifier.height(34.dp).clip(RoundedCornerShape(17.dp))
                                .background(if (on) Ink else Color.White)
                                .border(1.dp, if (on) Ink else Line, RoundedCornerShape(17.dp))
                                .clickable { chip = c }.padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (c.isEmpty()) stringResource(R.string.tag_all) else tagLabel(c), style = txt(13, FontWeight.SemiBold, if (on) Color.White else Muted))
                        }
                    }
                }
                if (folder == null && q.isEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (f in folders) FolderTile(f, all.count { it.document.folder == f }) { vm.folder = f }
                    Row(
                        Modifier.height(56.dp).clip(RoundedCornerShape(RadiusContainer)).border(1.dp, Control, RoundedCornerShape(RadiusContainer))
                            .clickable { newFolder = true }.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.CreateNewFolder, null, Modifier.size(20.dp), tint = Muted)
                        Text(stringResource(R.string.new_folder), style = txt(13, FontWeight.SemiBold, Muted))
                    }
                }
            }
            when {
                documents == null -> Unit
                all.isEmpty() -> Empty(stringResource(R.string.empty_title), stringResource(R.string.empty_body))
                folder != null && shown.isEmpty() && q.isEmpty() -> Empty(stringResource(R.string.folder_empty), stringResource(R.string.folder_empty_body))
                shown.isEmpty() && q.isEmpty() && chip.isEmpty() -> Empty(stringResource(R.string.empty_title), stringResource(R.string.empty_body))
                shown.isEmpty() -> Empty(stringResource(R.string.no_results, q.ifEmpty { if (chip.isEmpty()) "" else tagLabel(chip) }), null)
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 150.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) { items(shown, key = { it.document.id }) { DocCard(it) { onOpen(it.document.id) } } }
            }
        }
        // Fade and the big Scan button.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(150.dp)
                .background(Brush.verticalGradient(0f to Ground.copy(alpha = 0f), 0.55f to Ground))
        )
        Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp)
                .shadow(16.dp, RoundedCornerShape(30.dp), spotColor = Accent).clip(RoundedCornerShape(30.dp))
                .background(Accent).clickable(onClick = onScan).height(60.dp).padding(horizontal = 30.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Outlined.CenterFocusWeak, null, Modifier.size(22.dp), tint = Color.White)
            Text(stringResource(R.string.scan), style = txt(17, FontWeight.SemiBold, Color.White))
        }
    }
    if (newFolder) FolderNameDialog(stringResource(R.string.new_folder), "", { newFolder = false }) {
        vm.createFolder(it); newFolder = false; vm.folder = it
    }
    if (renameFolder && folder != null) FolderNameDialog(stringResource(R.string.rename_folder), folder, { renameFolder = false }) {
        vm.renameFolder(folder, it); renameFolder = false
    }
    if (deleteFolder && folder != null) SheetDialog(
        onDismissRequest = { deleteFolder = false },
        title = { Text(stringResource(R.string.delete_folder_q, folder)) },
        text = { Text(stringResource(R.string.delete_folder_body)) },
        confirmButton = {
            TextButton(onClick = { deleteFolder = false; vm.deleteFolder(folder) }) { Text(stringResource(R.string.delete_folder), color = ErrorText) }
        },
        dismissButton = { TextButton(onClick = { deleteFolder = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun FolderTile(name: String, count: Int, onClick: () -> Unit) {
    Row(
        Modifier.testTag("folder_tile").height(56.dp).clip(RoundedCornerShape(RadiusContainer)).background(Card)
            .border(1.dp, Line, RoundedCornerShape(RadiusContainer)).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.Folder, null, Modifier.size(22.dp), tint = Accent)
        Column {
            Text(name, style = txt(14, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
            Text(localNumber(count), style = txt(12, color = Sub))
        }
    }
}

/** Asks for a folder name. */
@Composable
fun FolderNameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    SheetDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.folder_name)) }, singleLine = true,
                modifier = Modifier.testTag("folder_name"))
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun DocCard(doc: DocumentWithPages, onClick: () -> Unit) {
    val context = LocalContext.current
    val store = PageStore(context)
    val first = doc.orderedPages.firstOrNull()
    Column(Modifier.testTag("doc_card").clip(RoundedCornerShape(RadiusContainer)).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.fillMaxWidth().height(196.dp).clip(RoundedCornerShape(RadiusContainer)).background(Card).border(1.dp, Line, RoundedCornerShape(RadiusContainer)),
            contentAlignment = Alignment.Center,
        ) {
            if (first != null) Paper(store.thumb(first.id), first.version, Modifier.size(112.dp, 152.dp), radius = 2.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(50)).background(Color(0xC70F1115))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) { Text(localNumber(doc.pages.size), style = txt(11, FontWeight.SemiBold, Color.White)) }
        }
        Text(doc.document.title, style = txt(14, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(friendlyDate(doc.document.updatedAt), style = txt(12, color = Sub), maxLines = 1)
    }
}

@Composable
fun friendlyDate(time: Long): String {
    val context = LocalContext.current
    val clock = DateFormat.getTimeFormat(context).format(time)
    return when {
        DateUtils.isToday(time) -> stringResource(R.string.today) + " · " + clock
        DateUtils.isToday(time + DateUtils.DAY_IN_MILLIS) -> stringResource(R.string.yesterday)
        else -> DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
}

@Composable
private fun Empty(title: String, body: String?) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(Card).border(1.dp, Line, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.CenterFocusWeak, null, Modifier.size(32.dp), tint = Accent)
            }
            Spacer(Modifier.height(14.dp))
            Text(title, style = txt(17, FontWeight.SemiBold), textAlign = TextAlign.Center)
            if (body != null) {
                Spacer(Modifier.height(4.dp))
                Text(body, style = txt(14, color = Sub), textAlign = TextAlign.Center)
            }
        }
    }
}
