package com.docscan.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.BrandingWatermark
import androidx.compose.material.icons.outlined.CallMerge
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.export.ExportFormat
import kotlinx.coroutines.launch

/** A coloured file-type mark: the same four in Tools and in the share sheet. */
internal enum class Badge(val text: String, val ground: Color, val ink: Color) {
    WORD("DOC", Color(0xFFE3ECFB), Color(0xFF274FA0)), EXCEL("XLS", Color(0xFFE2F4E7), Color(0xFF11692A)),
    PICTURES("JPG", Color(0xFFFFEFE3), Color(0xFFA5400B)), TEXT("TXT", Color(0xFFE7EBEE), Color(0xFF2E3E49)),
}

@Composable
internal fun BadgeMark(badge: Badge) {
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(RadiusElement)).background(badge.ground), contentAlignment = Alignment.Center) {
        // A drawn mark, not reading text: it keeps its size, so large text does not cut it off. The name is next to it.
        val size = with(androidx.compose.ui.platform.LocalDensity.current) { 12.dp.toSp() }
        Text(badge.text, style = txt(12, FontWeight.Bold, badge.ink).copy(fontFamily = Inter, fontSize = size), maxLines = 1, softWrap = false)
    }
}

private enum class Section(val label: Int) {
    SCAN(R.string.group_scan), IMPORT(R.string.group_import), CONVERT(R.string.group_convert), EDIT(R.string.group_edit), MORE(R.string.group_more),
}

/** [needsDocument]: the tool works on a document, so one is chosen first. */
private enum class Tool(val group: Section, val label: Int, val icon: ImageVector?, val needsDocument: Boolean, val badge: Badge? = null) {
    ID(Section.SCAN, R.string.mode_id, Icons.Outlined.Badge, false),
    GET_TEXT(Section.SCAN, R.string.home_text, Icons.Outlined.DocumentScanner, false),
    BOOK(Section.SCAN, R.string.mode_book, Icons.AutoMirrored.Outlined.MenuBook, false),
    LONG(Section.SCAN, R.string.mode_long, Icons.Outlined.Receipt, false),
    QR(Section.SCAN, R.string.mode_qr, Icons.Outlined.QrCodeScanner, false),
    PHOTOS(Section.IMPORT, R.string.home_photos, Icons.Outlined.PhotoLibrary, false),
    PDF(Section.IMPORT, R.string.home_pdf, Icons.Outlined.PictureAsPdf, false),
    TO_WORD(Section.CONVERT, R.string.to_word, null, true, Badge.WORD),
    TO_EXCEL(Section.CONVERT, R.string.to_excel, null, true, Badge.EXCEL),
    TO_PICTURES(Section.CONVERT, R.string.to_pictures, null, true, Badge.PICTURES),
    TO_TEXT(Section.CONVERT, R.string.to_text, null, true, Badge.TEXT),
    SIGN(Section.EDIT, R.string.sign, Icons.Outlined.Draw, true),
    WATERMARK(Section.EDIT, R.string.tool_watermark, Icons.Outlined.BrandingWatermark, true),
    WHITE_OUT(Section.EDIT, R.string.tool_whiteout, Icons.Outlined.Brush, true),
    BLACK_OUT(Section.EDIT, R.string.tool_blackout, Icons.Outlined.FormatColorFill, true),
    CLEAN(Section.EDIT, R.string.clean_up, Icons.Outlined.AutoFixHigh, true),
    MERGE(Section.EDIT, R.string.merge, Icons.Outlined.CallMerge, true),
    TAKE_OUT(Section.EDIT, R.string.tool_take_out, Icons.Outlined.FileCopy, true),
    REORDER(Section.EDIT, R.string.reorder, Icons.Outlined.SwapVert, true),
    COLLAGE(Section.EDIT, R.string.collage, Icons.Outlined.Dashboard, true),
    PASSWORD(Section.EDIT, R.string.tool_password, Icons.Outlined.Lock, true),
    SMALLER(Section.EDIT, R.string.tool_smaller, Icons.Outlined.Compress, true),
    PRINT(Section.MORE, R.string.print, Icons.Outlined.Print, true),
    BACKUP(Section.MORE, R.string.tool_backup, Icons.Outlined.Save, false),
}

/** Every tool in five groups on one page; a tab goes to its group. */
@Composable
internal fun ToolsTab(documents: List<DocumentWithPages>?, vm: AppViewModel, act: HomeActions) {
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val print = rememberPrint(vm)
    val places = remember { IntArray(Section.entries.size) }
    var measured by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    /** The tool that waits for a document. */
    var waiting by remember { mutableStateOf<Tool?>(null) }
    val at by remember {
        derivedStateOf {
            measured
            if (scroll.value > 0 && scroll.value >= scroll.maxValue) Section.entries.lastIndex
            else places.indexOfLast { it <= scroll.value + 24 }.coerceAtLeast(0)
        }
    }

    fun use(tool: Tool, doc: DocumentWithPages?) {
        val id = doc?.document?.id ?: -1
        when (tool) {
            Tool.ID -> act.scan(ScanMode.ID)
            Tool.GET_TEXT -> act.scan(ScanMode.TEXT)
            Tool.BOOK -> act.scan(ScanMode.BOOK)
            Tool.LONG -> act.scan(ScanMode.LONG)
            Tool.QR -> act.scan(ScanMode.QR)
            Tool.PHOTOS -> act.photos()
            Tool.PDF -> act.pdf()
            Tool.TO_WORD -> vm.shareAs(id, ExportFormat.DOCX)
            Tool.TO_EXCEL -> vm.shareAs(id, ExportFormat.XLSX)
            Tool.TO_PICTURES -> vm.shareAs(id, ExportFormat.IMAGES)
            Tool.TO_TEXT -> vm.shareAs(id, ExportFormat.TEXT)
            Tool.SIGN -> vm.openFor(id, DocStart.SIGN)
            Tool.WATERMARK -> vm.open(Screen.Export(id, ExportStart.WATERMARK))
            Tool.WHITE_OUT -> vm.open(Screen.Markup(id, 0, sign = false, whiteout = true))
            Tool.BLACK_OUT -> vm.open(Screen.Markup(id, 0, sign = false))
            Tool.CLEAN -> vm.openClean(id)
            Tool.MERGE -> vm.openFor(id, DocStart.MERGE)
            Tool.TAKE_OUT, Tool.COLLAGE -> vm.openFor(id, DocStart.SELECT)
            Tool.REORDER -> vm.openFor(id, DocStart.REORDER)
            Tool.PASSWORD -> vm.open(Screen.Export(id, ExportStart.PASSWORD))
            Tool.SMALLER -> vm.open(Screen.Export(id, ExportStart.SMALLER))
            Tool.PRINT -> doc?.let { print(it) }
            Tool.BACKUP -> vm.openBackup()
        }
    }
    fun pick(tool: Tool) { if (tool.needsDocument) waiting = tool else use(tool, null) }

    fun endSearch() { searching = false; query = "" }
    BackHandler(searching) { endSearch() }

    Column(Modifier.fillMaxSize()) {
        if (searching) SearchField(query, { query = it }, stringResource(R.string.tools_search)) { endSearch() }
        else TabTitle(stringResource(R.string.tab_tools)) {
            IconButton({ searching = true }) { Icon(Icons.Outlined.Search, stringResource(R.string.tools_search), tint = Ink) }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.weight(1f).fillMaxWidth().clip(SheetShape).background(Card)) {
            if (searching) Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val names = Tool.entries.map { it to stringResource(it.label) }
                val found = names.filter { it.second.contains(query.trim(), ignoreCase = true) }
                for ((tool, _) in found) Row(Modifier.fillMaxWidth()) { Wide(tool) { pick(tool) } }
                if (found.isEmpty()) Empty(stringResource(R.string.tools_none), null)
            } else {
                // With large text the names need more than the width of the screen.
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 8.dp)) {
                    for (s in Section.entries) {
                        val on = s.ordinal == at
                        Column(
                            Modifier.width(IntrinsicSize.Max).heightIn(min = 52.dp).testTag("group_${s.name}")
                                .selectable(on, role = Role.Tab) { scope.launch { scroll.animateScrollTo(places[s.ordinal]) } },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                stringResource(s.label), style = txt(14, if (on) FontWeight.SemiBold else FontWeight.Medium, if (on) Ink else Sub),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), maxLines = 1,
                            )
                            Box(Modifier.fillMaxWidth().height(3.dp).background(if (on) Accent else Color.Transparent))
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
                Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, bottom = 56.dp)) {
                    for (s in Section.entries) Column(
                        Modifier.fillMaxWidth().onGloballyPositioned {
                            val y = it.positionInParent().y.toInt()
                            if (places[s.ordinal] != y) { places[s.ordinal] = y; measured++ }
                        },
                    ) { Tools(s, ::pick) }
                }
            }
        }
    }

    val tool = waiting
    if (tool != null) {
        if (documents.isNullOrEmpty()) PickerSheet(
            stringResource(R.string.tool_pick), { waiting = null },
            buttons = {
                SheetButton(stringResource(R.string.cancel)) { waiting = null }
                SheetButton(stringResource(R.string.scan), primary = true) { waiting = null; act.scan(ScanMode.DOCUMENT) }
            },
        ) { Text(stringResource(R.string.tool_pick_none), style = txt(15, color = Sub)) }
        else DocumentPicker(
            title = stringResource(R.string.tool_pick), others = documents, multiple = false, confirm = stringResource(R.string.w_next), onDismiss = { waiting = null },
        ) { ids -> waiting = null; documents.find { it.document.id == ids.firstOrNull() }?.let { use(tool, it) } }
    }
}

@Composable
private fun ColumnScope.Tools(section: Section, onPick: (Tool) -> Unit) {
    val tools = Tool.entries.filter { it.group == section }
    Text(stringResource(section.label), style = txt(14, FontWeight.SemiBold, Sub), modifier = Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() })
    val tiles = section == Section.SCAN || section == Section.EDIT
    // Large text: fewer per row, so a tool's name is never broken in the middle of a word.
    val big = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    val across = if (tiles) (if (big) 2 else 4) else (if (big) 1 else 2)
    for (line in tools.chunked(across)) Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(if (tiles) 4.dp else 8.dp),
    ) {
        for (t in line) if (tiles) Tile(t) { onPick(t) } else Wide(t) { onPick(t) }
        repeat(across - line.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun RowScope.Tile(tool: Tool, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).heightIn(min = 88.dp).clip(RoundedCornerShape(RadiusContainer)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(RadiusContainer)).background(Ground), contentAlignment = Alignment.Center) {
            tool.icon?.let { Icon(it, null, Modifier.size(24.dp), tint = Ink) }
        }
        Text(stringResource(tool.label), style = txt(12, FontWeight.Medium), textAlign = TextAlign.Center)
    }
}

@Composable
private fun RowScope.Wide(tool: Tool, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).fillMaxHeight().heightIn(min = 56.dp).card().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (tool.badge != null) BadgeMark(tool.badge) else tool.icon?.let { Icon(it, null, Modifier.size(24.dp), tint = Ink) }
        Text(stringResource(tool.label), style = txt(14, FontWeight.SemiBold))
    }
}
