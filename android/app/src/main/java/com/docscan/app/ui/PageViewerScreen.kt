package com.docscan.app.ui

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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.Rotate90DegreesCw
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.ScanFilter
import com.docscan.app.image.PageStore
import kotlin.math.max

private data class Look(val bg: Brush, val ink: Color)

private val looks = mapOf(
    ScanFilter.ORIGINAL to Look(Brush.linearGradient(listOf(Color(0xFFE9E1D0), Color(0xFFD8CFBC), Color(0xFFBFB6A3))), Color(0xFF4A453D)),
    ScanFilter.MAGIC to Look(Brush.linearGradient(listOf(Color.White, Color.White)), Color(0xFF1B1F27)),
    ScanFilter.GRAY to Look(Brush.linearGradient(listOf(Color(0xFFEDEDED), Color(0xFFD9D9D9))), Color(0xFF2E2E2E)),
    ScanFilter.BW to Look(Brush.linearGradient(listOf(Color.White, Color.White)), Color.Black),
)

@Composable
fun PageViewerScreen(doc: DocumentWithPages, startIndex: Int, ocrQueue: Set<String>, vm: AppViewModel) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    val pages = doc.orderedPages
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, max(0, pages.lastIndex))) { pages.size }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(pages.size) { if (pages.isEmpty()) vm.back() }
    val page = pages.getOrNull(pager.currentPage) ?: return
    val id = doc.document.id

    Column(Modifier.fillMaxSize().background(Dark)) {
        Header(
            stringResource(R.string.page_x_of_y, pager.currentPage + 1, pages.size), dark = true,
            start = { BackLink(stringResource(R.string.back), Color.White) { vm.back() } },
            end = { PillButton(stringResource(R.string.done)) { vm.back() } },
        )
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), key = { pages[it].id }) { i ->
            val p = pages[i]
            Box(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp), contentAlignment = Alignment.Center) {
                FileImage(store.rendered(p.id), p.version, Modifier.fillMaxSize().shadow(20.dp), contentScale = ContentScale.Fit)
                if (p.id in ocrQueue) Text(
                    stringResource(R.string.reading_text), style = txt(12, FontWeight.Medium, Color.White),
                    modifier = Modifier.align(Alignment.TopCenter).clip(RoundedCornerShape(50)).background(Color(0x99000000))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            for (f in ScanFilter.entries) {
                val on = page.scanFilter == f
                val look = looks.getValue(f)
                Column(
                    Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = !on) { vm.setFilter(page, f) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(
                        Modifier.padding(3.dp)
                            .border(if (on) 3.dp else 1.dp, if (on) Accent else Color(0xFF3A3F48), RoundedCornerShape(10.dp))
                            .padding(if (on) 3.dp else 1.dp)
                            .size(58.dp, 72.dp).clip(RoundedCornerShape(8.dp)).background(look.bg)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        for (w in listOf(0.7f, 0.86f, 0.6f, 0.8f)) Box(Modifier.fillMaxWidth(w).height(3.dp).clip(RoundedCornerShape(1.dp)).background(look.ink))
                    }
                    Text(filterLabel(f), style = txt(12, if (on) FontWeight.Bold else FontWeight.Medium, if (on) Color.White else Faint), maxLines = 1)
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Night)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(DarkLine))
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp)) {
                NavItem(Icons.Outlined.Crop, stringResource(R.string.crop), OnDark) { vm.open(Screen.Crop(id, page.id)) }
                NavItem(Icons.Outlined.Rotate90DegreesCw, stringResource(R.string.rotate), OnDark) { vm.rotate(page) }
                NavItem(Icons.Outlined.FormatColorFill, stringResource(R.string.redact), OnDark) { vm.open(Screen.Markup(id, pager.currentPage, sign = false)) }
                NavItem(Icons.AutoMirrored.Outlined.Notes, stringResource(R.string.text), OnDark) { vm.open(Screen.Text(id, pager.currentPage)) }
                NavItem(Icons.Outlined.DeleteOutline, stringResource(R.string.delete), Danger) { confirmDelete = true }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_page_q)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deletePage(page) }) { Text(stringResource(R.string.delete), color = Color(0xFFD92D20)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
