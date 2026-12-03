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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.docscan.app.data.Tags
import com.docscan.app.image.PageStore

@Composable
fun LibraryScreen(
    documents: List<DocumentWithPages>?,
    busy: Boolean,
    onOpen: (Long) -> Unit,
    onScan: () -> Unit,
    onImport: () -> Unit,
    onSettings: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var chip by rememberSaveable { mutableStateOf("") } // "" = All
    val q = query.trim()
    val all = documents.orEmpty()
    val shown = all.filter {
        (chip.isEmpty() || chip in it.document.tagList) &&
            (q.isEmpty() || it.document.title.contains(q, true) || it.allText.contains(q, true))
    }
    val chips = listOf("") + (Tags.builtIn + all.flatMap { it.document.tagList }).distinct()

    Box(Modifier.fillMaxSize().background(Ground)) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(Icons.Outlined.Settings, stringResource(R.string.settings), onSettings)
                    Spacer(Modifier.weight(1f))
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Color.White).border(1.dp, Line, RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = Color(0xFF1F8A4C))
                        Text(stringResource(R.string.on_device_only), style = txt(12, FontWeight.Medium, Muted))
                    }
                    Spacer(Modifier.weight(1f))
                    CircleButton(Icons.Outlined.PhotoLibrary, stringResource(R.string.import_photos), onImport)
                }
                Text(stringResource(R.string.documents), style = txt(34, FontWeight.Bold), modifier = Modifier.padding(top = 4.dp))
                Row(
                    Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp)).background(Field).padding(horizontal = 14.dp),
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
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Accent)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.processing), style = txt(13, color = Sub))
                }
            }
            when {
                documents == null -> Unit
                all.isEmpty() -> Empty(stringResource(R.string.empty_title), stringResource(R.string.empty_body))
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
}

@Composable
private fun DocCard(doc: DocumentWithPages, onClick: () -> Unit) {
    val context = LocalContext.current
    val store = PageStore(context)
    val first = doc.orderedPages.firstOrNull()
    Column(Modifier.testTag("doc_card").clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.fillMaxWidth().height(196.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).border(1.dp, Line, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (first != null) Paper(store.thumb(first.id), first.version, Modifier.size(112.dp, 152.dp), radius = 2.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(50)).background(Color(0xC70F1115))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) { Text("${doc.pages.size}", style = txt(11, FontWeight.SemiBold, Color.White)) }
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
            Box(Modifier.size(72.dp).clip(CircleShape).background(Color.White).border(1.dp, Line, CircleShape), contentAlignment = Alignment.Center) {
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
