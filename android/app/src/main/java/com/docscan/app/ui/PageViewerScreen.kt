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
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.Rotate90DegreesCw
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.platform.testTag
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
import com.docscan.app.image.Cleanup
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.PageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

private data class Look(val bg: Brush, val ink: Color)

private val looks = mapOf(
    ScanFilter.ORIGINAL to Look(Brush.linearGradient(listOf(Color(0xFFE9E1D0), Color(0xFFD8CFBC), Color(0xFFBFB6A3))), Color(0xFF4A453D)),
    ScanFilter.MAGIC to Look(Brush.linearGradient(listOf(Color.White, Color.White)), Color(0xFF1B1F27)),
    ScanFilter.GRAY to Look(Brush.linearGradient(listOf(Color(0xFFEDEDED), Color(0xFFD9D9D9))), Color(0xFF2E2E2E)),
    ScanFilter.BW to Look(Brush.linearGradient(listOf(Color.White, Color.White)), Color.Black),
)

/**
 * Preview of new brightness/contrast over a page already rendered with the old values:
 * undo the old line, apply the new one (same formula as ImageProcessor.adjust, without clamping).
 */
private fun adjustPreview(oldB: Int, oldC: Int, newB: Int, newC: Int): ColorFilter? {
    if (oldB == newB && oldC == newC) return null
    val co = maxOf(0.05f, 1f + oldC / 100f)
    val cn = 1f + newC / 100f
    val k = cn / co
    val off = (-128f - oldB * 1.28f) * k + 128f + newB * 1.28f
    return ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        k, 0f, 0f, 0f, off,
        0f, k, 0f, 0f, off,
        0f, 0f, k, 0f, off,
        0f, 0f, 0f, 1f, 0f,
    )))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageViewerScreen(doc: DocumentWithPages, startIndex: Int, ocrQueue: Set<String>, vm: AppViewModel) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    val pages = doc.orderedPages
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, max(0, pages.lastIndex))) { pages.size }
    var confirmDelete by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    var brightness by remember { mutableIntStateOf(0) }
    var contrast by remember { mutableIntStateOf(0) }
    var cleaning by remember { mutableStateOf(false) }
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
                val preview = if (adjusting && p.id == page.id) adjustPreview(p.brightness, p.contrast, brightness, contrast) else null
                FileImage(store.rendered(p.id), p.version, Modifier.fillMaxSize().shadow(20.dp), contentScale = ContentScale.Fit, colorFilter = preview)
                if (p.id in vm.flattening || p.id in ocrQueue) Text(
                    stringResource(if (p.id in vm.flattening) R.string.flattening_curve else R.string.reading_text), style = txt(12, FontWeight.Medium, Color.White),
                    modifier = Modifier.align(Alignment.TopCenter).clip(RoundedCornerShape(50)).background(Color(0x99000000))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        val flattened = vm.flattened
        if (flattened != null && flattened.id == page.id) {
            androidx.compose.runtime.LaunchedEffect(flattened) { kotlinx.coroutines.delay(8000); if (vm.flattened === flattened) vm.flattened = null }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp).clip(RoundedCornerShape(RadiusElement))
                    .background(Color(0xFF2A2C31)).padding(start = 14.dp).testTag("flatten_done"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.flatten_curve_done), style = txt(14, color = Color.White), modifier = Modifier.weight(1f))
                Text(
                    stringResource(R.string.undo), style = txt(14, FontWeight.SemiBold, Color(0xFF7DB3FF)),
                    modifier = Modifier.clickable { vm.undoFlattenCurve() }.testTag("flatten_undo").padding(horizontal = 14.dp, vertical = 14.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            for (f in ScanFilter.entries) {
                val on = page.scanFilter == f
                val look = looks.getValue(f)
                Column(
                    Modifier.clip(RoundedCornerShape(RadiusElement)).clickable(enabled = !on) { vm.setFilter(page, f) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(
                        Modifier.padding(3.dp)
                            .border(if (on) 3.dp else 1.dp, if (on) Accent else DarkLine, RoundedCornerShape(RadiusElement))
                            .padding(if (on) 3.dp else 1.dp)
                            .size(58.dp, 72.dp).clip(RoundedCornerShape(RadiusElement)).background(look.bg)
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
                NavItem(Icons.Outlined.AutoFixHigh, stringResource(R.string.flatten_curve), OnDark) { vm.flattenCurve(page) }
                NavItem(Icons.Outlined.Tune, stringResource(R.string.adjust), OnDark) {
                    brightness = page.brightness; contrast = page.contrast; adjusting = true
                }
                NavItem(Icons.Outlined.AutoFixHigh, stringResource(R.string.clean_up), OnDark) { cleaning = true }
                NavItem(Icons.Outlined.FormatColorFill, stringResource(R.string.redact), OnDark) { vm.open(Screen.Markup(id, pager.currentPage, sign = false)) }
                NavItem(Icons.AutoMirrored.Outlined.Notes, stringResource(R.string.text), OnDark) { vm.open(Screen.Text(id, pager.currentPage)) }
                NavItem(Icons.Outlined.DeleteOutline, stringResource(R.string.delete), Danger) { confirmDelete = true }
            }
        }
    }

    if (adjusting) {
        ModalBottomSheet(
            onDismissRequest = { adjusting = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Night, scrimColor = Color.Transparent,
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.adjust), style = txt(17, FontWeight.SemiBold, Color.White), modifier = Modifier.weight(1f))
                    LinkButton(stringResource(R.string.reset), Faint) { brightness = 0; contrast = 0 }
                    Box(Modifier.testTag("adjust_done")) {
                        LinkButton(stringResource(R.string.done), bold = true) {
                            adjusting = false
                            if (brightness != page.brightness || contrast != page.contrast) vm.setAdjust(page, brightness, contrast)
                        }
                    }
                }
                AdjustSlider(stringResource(R.string.brightness), brightness, "brightness") { brightness = it }
                AdjustSlider(stringResource(R.string.contrast), contrast, "contrast") { contrast = it }
            }
        }
    }

    if (cleaning) CleanUpSheet(page, store, vm) { cleaning = false }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_page_q)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deletePage(page) }) { Text(stringResource(R.string.delete), color = ErrorText) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Design 4.6: the page's clean-up fixes, each switchable, with what the checks found on this page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CleanUpSheet(page: com.docscan.app.data.PageEntity, store: PageStore, vm: AppViewModel, onClose: () -> Unit) {
    val start = remember(page.id) {
        Cleanup.Options.decode(page.cleanup) ?: if (vm.repo.settings.autoClean) Cleanup.Options.ALL else Cleanup.Options.NONE
    }
    var fingers by remember(page.id) { mutableStateOf(start.fingers) }
    var edges by remember(page.id) { mutableStateOf(start.edges) }
    var moire by remember(page.id) { mutableStateOf(start.moire) }
    var report by remember(page.id) { mutableStateOf<Cleanup.Report?>(null) }
    LaunchedEffect(page.id, page.quad) {
        report = withContext(Dispatchers.Default) { runCatching { ImageProcessor.cleanupReport(store, page) }.getOrNull() ?: Cleanup.Report() }
    }
    val found = report?.let { r ->
        listOfNotNull(
            stringResource(R.string.clean_found_finger).takeIf { r.fingers },
            stringResource(R.string.clean_found_edge).takeIf { r.edges },
            stringResource(R.string.clean_found_pattern).takeIf { r.moire },
        )
    }
    val summary = when {
        found == null -> stringResource(R.string.clean_checking)
        found.isEmpty() -> stringResource(R.string.clean_nothing)
        else -> stringResource(R.string.clean_found, found.joinToString(stringResource(R.string.clean_list_sep)))
    }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Night, scrimColor = Color.Transparent,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            Text(stringResource(R.string.clean_up), style = txt(19, FontWeight.SemiBold, Color.White))
            Text(summary, style = txt(14, color = Faint), modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
            CleanSwitch(stringResource(R.string.clean_fingers), stringResource(R.string.clean_fingers_sub), fingers, "clean_fingers") { fingers = it }
            CleanSwitch(stringResource(R.string.clean_edges), stringResource(R.string.clean_edges_sub), edges, "clean_edges") { edges = it }
            CleanSwitch(stringResource(R.string.clean_moire), stringResource(R.string.clean_moire_sub), moire, "clean_moire") { moire = it }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DarkSheetButton(stringResource(R.string.cancel), primary = false, onClick = onClose)
                DarkSheetButton(stringResource(R.string.apply), primary = true) {
                    val chosen = Cleanup.Options(fingers = fingers, edges = edges, moire = moire)
                    onClose()
                    if (chosen.encode() != page.cleanup) vm.setCleanup(page, chosen)
                }
            }
        }
    }
}

@Composable
private fun CleanSwitch(label: String, sub: String, value: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = txt(16, color = Color.White))
            Text(sub, style = txt(12, color = Faint), modifier = Modifier.padding(top = 2.dp))
        }
        Switch(
            value, onChange, modifier = Modifier.testTag(tag),
            colors = SwitchDefaults.colors(checkedTrackColor = Accent, uncheckedTrackColor = DarkLine, uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = Color.White),
        )
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(DarkLine))
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DarkSheetButton(text: String, primary: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(RadiusContainer)).background(if (primary) Accent else DarkLine).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = txt(16, FontWeight.SemiBold, Color.White), maxLines = 1) }
}

@Composable
private fun AdjustSlider(label: String, value: Int, tag: String, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row {
            Text(label, style = txt(14, FontWeight.Medium, OnDark), modifier = Modifier.weight(1f))
            Text(if (value > 0) "+$value" else "$value", style = txt(14, FontWeight.SemiBold, Faint))
        }
        Slider(
            value = value.toFloat(), onValueChange = { onChange(it.toInt()) }, valueRange = -100f..100f,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent, inactiveTrackColor = DarkLine),
            modifier = Modifier.fillMaxWidth().testTag(tag),
        )
    }
}
