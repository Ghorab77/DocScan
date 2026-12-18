package com.docscan.app.ui

import androidx.compose.foundation.selection.selectableGroup
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.docscan.app.R
import com.docscan.app.data.AppSettings
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.PageStore
import com.docscan.app.image.SamplePage

/** What the tabs ask the activity for. */
class HomeActions(val scan: (ScanMode) -> Unit, val photos: () -> Unit, val pdf: () -> Unit)

/** White sheet that carries the lists of Home, Files and Tools. */
internal val SheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

/** The four tabs, with the camera in the middle of the bar below them. */
@Composable
fun HomeTabs(documents: List<DocumentWithPages>?, settings: AppSettings, vm: AppViewModel, act: HomeActions) {
    val files = rememberFiles(documents, vm)
    Column(Modifier.fillMaxSize().background(Ground)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (vm.tab) {
                Tab.HOME -> HomeTab(documents, vm, act)
                Tab.FILES -> FilesTab(documents, files, vm, act)
                Tab.TOOLS -> ToolsTab(documents, vm, act)
                Tab.SETTINGS -> SettingsScreen(settings, vm)
            }
        }
        if (vm.tab == Tab.FILES && files.selecting) SelectionBar(files, vm) else BottomBar(vm, act)
    }
}

@Composable
private fun BottomBar(vm: AppViewModel, act: HomeActions) {
    Box(Modifier.fillMaxWidth().zIndex(1f)) {
        Row(
            Modifier.fillMaxWidth().background(Card).navigationBarsPadding().heightIn(min = 68.dp).padding(horizontal = 4.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabItem(Icons.Outlined.Home, R.string.tab_home, Tab.HOME, vm)
            TabItem(Icons.Outlined.Description, R.string.tab_files, Tab.FILES, vm)
            Spacer(Modifier.weight(1f))
            TabItem(Icons.Outlined.Dashboard, R.string.tab_tools, Tab.TOOLS, vm)
            TabItem(Icons.Outlined.Settings, R.string.settings, Tab.SETTINGS, vm)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        val scan = stringResource(R.string.scan)
        Box(
            Modifier.align(Alignment.TopCenter).offset(y = (-26).dp).requiredSize(78.dp)
                .shadow(10.dp, CircleShape, ambientColor = Accent, spotColor = Accent).background(Card, CircleShape)
                .padding(5.dp).clip(CircleShape).background(Accent).testTag("scan")
                .semantics { contentDescription = scan }.clickable(role = Role.Button) { act.scan(ScanMode.DOCUMENT) },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(30.dp), tint = Color.White) }
    }
}

@Composable
private fun RowScope.TabItem(icon: ImageVector, label: Int, tab: Tab, vm: AppViewModel) {
    val on = vm.tab == tab
    val color = if (on) Accent else Sub
    Column(
        Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(RadiusContainer)).testTag("tab_${tab.name}")
            .selectable(on, role = Role.Tab) { vm.go(tab) }.padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = color)
        // Four names share the bar: past 1.3x text they would be cut off, so they stop growing there.
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val style = txt(12, if (on) FontWeight.SemiBold else FontWeight.Medium, color)
        Text(stringResource(label), style = style.copy(fontSize = style.fontSize * (minOf(scale, 1.3f) / scale)), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A tab's large title and its one action. */
@Composable
internal fun TabTitle(text: String, action: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 12.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = txt(30, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
        action()
    }
}

@Composable
private fun HomeTab(documents: List<DocumentWithPages>?, vm: AppViewModel, act: HomeActions) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().heightIn(min = 52.dp).card()
                    .clickable(role = Role.Button) { vm.go(Tab.FILES, search = true) }.padding(horizontal = 16.dp).testTag("home_search"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Outlined.Search, null, tint = Sub)
                Text(stringResource(R.string.home_search), style = txt(16, color = Sub), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        item { Shortcuts(vm, act) }
        item {
            Row(
                Modifier.fillMaxWidth().clip(SheetShape).background(Card).padding(start = 16.dp, end = 8.dp, top = 10.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.home_recent), style = txt(19, FontWeight.Bold), modifier = Modifier.weight(1f).semantics { heading() })
                if (!documents.isNullOrEmpty()) Box(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(RadiusElement)).clickable(role = Role.Button) { vm.go(Tab.FILES) }.padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.home_all), style = txt(14, FontWeight.SemiBold, Accent)) }
            }
        }
        if (documents != null && documents.isEmpty()) item {
            Column(
                Modifier.fillMaxWidth().background(Card).padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.home_empty), style = txt(16, FontWeight.SemiBold), textAlign = TextAlign.Center)
                Text(stringResource(R.string.home_empty_body), style = txt(14, color = Sub), textAlign = TextAlign.Center)
                PrimaryButton(stringResource(R.string.scan), Modifier.padding(top = 4.dp).widthIn(min = 168.dp), icon = Icons.Outlined.PhotoCamera) { act.scan(ScanMode.DOCUMENT) }
            }
        }
        items(documents.orEmpty().take(20), key = { it.document.id }) { d ->
            DocRow(d, Modifier.background(Card).padding(horizontal = 16.dp), onShare = { vm.sharing = d.document.id }) { vm.open(Screen.Document(d.document.id)) }
        }
        // The white goes on behind the last rows, down to the bar.
        item { Box(Modifier.fillParentMaxHeight(if ((documents?.size ?: 0) < 5) 0.35f else 0.08f).fillMaxWidth().background(Card)) }
    }
}

/** Eight ways in, the camera first and largest. */
@Composable
private fun Shortcuts(vm: AppViewModel, act: HomeActions) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val gap = 8.dp
    // Large text: a name must never break in the middle of a word, so fewer stand side by side.
    val big = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
        val scan: @Composable (Modifier) -> Unit = { modifier ->
            Box(
                modifier.heightIn(min = 176.dp).clip(RoundedCornerShape(RadiusContainer)).background(Night)
                    .clickable(role = Role.Button) { act.scan(ScanMode.DOCUMENT) }.testTag("home_scan"),
            ) {
                // A small page with the blue edges the camera draws.
                val page = remember(locale) { ImageProcessor.capSize(SamplePage.page(context), 420).asImageBitmap() }
                Image(
                    page, null,
                    Modifier.align(Alignment.TopCenter).offset(y = (-16).dp).requiredSize(88.dp, 118.dp).rotate(6f).border(3.dp, LiveEdge).padding(3.dp),
                    contentScale = ContentScale.Crop,
                )
                Text(
                    stringResource(R.string.home_scan), style = txt(19, FontWeight.Bold, Color.White),
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 10.dp, bottom = 10.dp, top = 110.dp),
                )
            }
        }
        if (big) {
            scan(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                Box(Modifier.weight(1f)) { Shortcut(Icons.Outlined.Badge, R.string.mode_id) { act.scan(ScanMode.ID) } }
                Box(Modifier.weight(1f)) { Shortcut(Icons.Outlined.PhotoLibrary, R.string.home_photos, act.photos) }
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                Box(Modifier.weight(1f)) { Shortcut(Icons.Outlined.DocumentScanner, R.string.home_text) { act.scan(ScanMode.TEXT) } }
                Box(Modifier.weight(1f)) { Shortcut(Icons.Outlined.PictureAsPdf, R.string.home_pdf, act.pdf) }
            }
            Row(Modifier.fillMaxWidth()) { LowShortcut(Icons.AutoMirrored.Outlined.MenuBook, R.string.mode_book) { act.scan(ScanMode.BOOK) } }
            Row(Modifier.fillMaxWidth()) { LowShortcut(Icons.Outlined.Receipt, R.string.mode_long) { act.scan(ScanMode.LONG) } }
            Row(Modifier.fillMaxWidth()) { LowShortcut(Icons.Outlined.Dashboard, R.string.home_tools) { vm.go(Tab.TOOLS) } }
        } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
            scan(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap)) {
                Shortcut(Icons.Outlined.Badge, R.string.mode_id) { act.scan(ScanMode.ID) }
                Shortcut(Icons.Outlined.PhotoLibrary, R.string.home_photos, act.photos)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap)) {
                Shortcut(Icons.Outlined.DocumentScanner, R.string.home_text) { act.scan(ScanMode.TEXT) }
                Shortcut(Icons.Outlined.PictureAsPdf, R.string.home_pdf, act.pdf)
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
            LowShortcut(Icons.AutoMirrored.Outlined.MenuBook, R.string.mode_book) { act.scan(ScanMode.BOOK) }
            LowShortcut(Icons.Outlined.Receipt, R.string.mode_long) { act.scan(ScanMode.LONG) }
            LowShortcut(Icons.Outlined.Dashboard, R.string.home_tools) { vm.go(Tab.TOOLS) }
        }
        }
    }
}

/** White, hairline border, round corners. */
internal fun Modifier.card() = clip(RoundedCornerShape(RadiusContainer)).background(Card).border(1.dp, Line, RoundedCornerShape(RadiusContainer))

@Composable
private fun Shortcut(icon: ImageVector, label: Int, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 84.dp).card().clickable(role = Role.Button, onClick = onClick).padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Icon(icon, null, Modifier.size(24.dp), tint = Ink)
        Text(stringResource(label), style = txt(14, FontWeight.SemiBold), modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun RowScope.LowShortcut(icon: ImageVector, label: Int, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).fillMaxHeight().heightIn(min = 56.dp).card().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = Ink)
        Text(stringResource(label), style = txt(14, FontWeight.SemiBold))
    }
}

/** One document in a list: its first page, name, date and length. [end] stands in for the share button. */
@Composable
internal fun DocRow(doc: DocumentWithPages, modifier: Modifier = Modifier, onShare: () -> Unit, end: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    val first = doc.orderedPages.firstOrNull()
    Row(
        Modifier.fillMaxWidth().testTag("doc_card").clickable(onClick = onClick).then(modifier).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(60.dp, 72.dp).clip(RoundedCornerShape(RadiusElement)).background(Card).border(1.dp, Line, RoundedCornerShape(RadiusElement))) {
            if (first != null) FileImage(store.thumb(first.id), first.version, Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f)) {
            Text(doc.document.title, style = txt(16, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                friendlyDate(doc.document.updatedAt) + " · " + pluralStringResource(R.plurals.page_count, doc.pages.size, doc.pages.size),
                style = txt(14, color = Sub), maxLines = 2,
            )
        }
        if (end != null) end() else IconButton(onShare, Modifier.testTag("row_share")) {
            Icon(Icons.Outlined.IosShare, stringResource(R.string.share) + ": " + doc.document.title, tint = Sub)
        }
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

/** Nothing here yet, or nothing found. */
@Composable
internal fun Empty(title: String, body: String?) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Outlined.CenterFocusWeak, null, Modifier.padding(bottom = 8.dp).size(32.dp), tint = Sub)
        Text(title, style = txt(17, FontWeight.SemiBold), textAlign = TextAlign.Center)
        if (body != null) Text(body, style = txt(14, color = Sub), textAlign = TextAlign.Center)
    }
}
