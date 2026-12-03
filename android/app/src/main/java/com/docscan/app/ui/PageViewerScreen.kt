package com.docscan.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.ScanFilter
import com.docscan.app.image.PageStore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageViewerScreen(doc: DocumentWithPages, startIndex: Int, ocrQueue: Set<String>, vm: AppViewModel) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    val pages = doc.orderedPages
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))) { pages.size }
    var showText by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(pages.size) { if (pages.isEmpty()) vm.back() }
    val page = pages.getOrNull(pager.currentPage) ?: return
    val light = Color(0xFFE8EAEE)

    Column(Modifier.fillMaxSize().background(Night)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = light) }
            Text(
                stringResource(R.string.page_x_of_y, pager.currentPage + 1, pages.size),
                color = light, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
            )
            if (page.id in ocrQueue) Text(stringResource(R.string.reading_text), color = light.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 12.dp))
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), key = { pages[it].id }) { i ->
            val p = pages[i]
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                FileImage(store.rendered(p.id), p.version, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (f in ScanFilter.entries) {
                val selected = page.scanFilter == f
                Text(
                    filterLabel(f),
                    color = if (selected) Color.White else light,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Accent else Color(0x22FFFFFF))
                        .clickable(enabled = !selected) { vm.setFilter(page, f) }
                        .padding(vertical = 10.dp),
                    textAlign = TextAlign.Center,
                )
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 6.dp)) {
            ViewerAction(Icons.Outlined.RotateRight, stringResource(R.string.rotate), light) { vm.rotate(page) }
            ViewerAction(Icons.AutoMirrored.Outlined.Notes, stringResource(R.string.text), light) { showText = true }
            ViewerAction(Icons.Outlined.DeleteOutline, stringResource(R.string.delete), Color(0xFFFF7B72)) { confirmDelete = true }
        }
    }

    if (showText) {
        ModalBottomSheet(onDismissRequest = { showText = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            TextSheet(page.ocrText.lines().filter { it.isNotBlank() }, page.ocrText)
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete) + " · " + stringResource(R.string.page_n, pager.currentPage + 1)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deletePage(page) }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ViewerAction(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint)
        Text(label, color = tint, style = MaterialTheme.typography.labelMedium)
    }
}
