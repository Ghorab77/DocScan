package com.docscan.app.ui

import androidx.compose.foundation.selection.selectable
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Rotate90DegreesCw
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.PageEntity
import com.docscan.app.data.ScanFilter
import com.docscan.app.image.Cleanup
import com.docscan.app.image.PageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

private data class Look(val bg: Brush, val ink: Color)

private val looks = mapOf(
    ScanFilter.ORIGINAL to Look(Brush.linearGradient(listOf(Color(0xFFE9E1D0), Color(0xFFD8CFBC), Color(0xFFBFB6A3))), Color(0xFF4A453D)),
    ScanFilter.MAGIC to Look(Brush.linearGradient(listOf(Color.White, Color.White)), Color(0xFF1B1F27)),
    ScanFilter.GRAY to Look(Brush.linearGradient(listOf(Color(0xFFEDEDED), Color(0xFFD9D9D9))), Color(0xFF2E2E2E)),
    ScanFilter.BW to Look(Brush.linearGradient(listOf(Color.White, Color.White)), Color.Black),
)

/**
 * Accent for text and icons on the dark viewer (--color-text-accent on dark): the accent token,
 * lightened so small labels keep 4.5:1 on the dark surfaces.
 */
private val AccentOnDark = lerp(Accent, Color.White, 0.45f)

/** Uncurl tool (design 4.5): a page bent at the top and bottom edges, same drawing as the board. */
private val UncurlIcon: ImageVector by lazy {
    ImageVector.Builder("Uncurl", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(4f, 7f); curveToRelative(5f, -3f, 11f, -3f, 16f, 0f)
            moveTo(4f, 17f); curveToRelative(5f, -3f, 11f, -3f, 16f, 0f)
            moveTo(4f, 7f); verticalLineToRelative(10f)
            moveTo(20f, 7f); verticalLineToRelative(10f)
        }
    }.build()
}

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

/** The clean-up sheet's switches, shared with the dashed marks over the page (design 4.6). */
@Stable
private class CleanChoice(start: Cleanup.Options) {
    var fingers by mutableStateOf(start.fingers)
    var edges by mutableStateOf(start.edges)
    var moire by mutableStateOf(start.moire)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageViewerScreen(doc: DocumentWithPages, startIndex: Int, ocrQueue: Set<String>, vm: AppViewModel) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    val pages = doc.orderedPages
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, max(0, pages.lastIndex))) { pages.size }
    var confirmDelete by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    var brightness by remember { mutableIntStateOf(0) }
    var contrast by remember { mutableIntStateOf(0) }
    var cleaning by remember { mutableStateOf(vm.takeClean()) }
    LaunchedEffect(pages.size) { if (pages.isEmpty()) vm.back() }
    val page = pages.getOrNull(pager.currentPage) ?: return
    val id = doc.document.id
    val flattened = vm.flattened?.takeIf { it.id == page.id }

    // Clean up (design 4.6): what the checks found and where, while the sheet is open.
    val cleanStart = remember(page.id, page.cleanup) {
        Cleanup.Options.decode(page.cleanup) ?: if (vm.repo.settings.autoClean) Cleanup.Options.ALL else Cleanup.Options.NONE
    }
    val choice = remember(page.id, cleaning, cleanStart) { CleanChoice(cleanStart) }
    var marks by remember(page.id) { mutableStateOf<CleanMarks?>(null) }
    LaunchedEffect(cleaning, page.id, page.quad, page.rotation) {
        if (!cleaning) { marks = null; return@LaunchedEffect }
        val found = withContext(Dispatchers.Default) { runCatching { CleanMarks.find(store, page) }.getOrNull() }
            ?: CleanMarks(Cleanup.Report(), emptyList(), emptyList(), 0f)
        // Nothing to remove: the screen-pattern switch starts off (design 4.6).
        if (!found.report.moire) choice.moire = false
        marks = found
    }

    Column(Modifier.fillMaxSize().background(Dark)) {
        Header(
            stringResource(R.string.page_x_of_y, pager.currentPage + 1, pages.size), dark = true,
            start = { BackLink(stringResource(R.string.pages_back), Color.White) { vm.back() } },
            end = { PillButton(stringResource(R.string.done)) { vm.back() } },
        )
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), key = { pages.getOrNull(it)?.id ?: it }) { i ->
            // The pager can ask for a page index of the list before an edit (a page just deleted) for one more frame.
            val p = pages.getOrNull(i) ?: return@HorizontalPager
            Box(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp), contentAlignment = Alignment.Center) {
                val preview = if (adjusting && p.id == page.id) adjustPreview(p.brightness, p.contrast, brightness, contrast) else null
                val before = if (flattened != null && p.id == flattened.id) curvedBefore(vm, flattened, p.rotation) else null
                if (before != null) BeforeAfter(before) {
                    FileImage(store.rendered(p.id), p.version, Modifier.fillMaxSize().shadow(20.dp), contentScale = ContentScale.Fit, colorFilter = preview)
                } else Box(Modifier.fillMaxSize()) {
                    FileImage(store.rendered(p.id), p.version, Modifier.fillMaxSize().shadow(20.dp), contentScale = ContentScale.Fit, colorFilter = preview)
                    val m = marks
                    if (cleaning && p.id == page.id && m != null) CleanMarksOverlay(m, choice, Modifier.matchParentSize())
                }
                if (p.id in vm.flattening || p.id in ocrQueue) Text(
                    stringResource(if (p.id in vm.flattening) R.string.flattening_curve else R.string.reading_text), style = txt(12, FontWeight.Medium, Color.White),
                    modifier = Modifier.align(Alignment.TopCenter).clip(RoundedCornerShape(50)).background(Color(0x99000000))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        if (flattened != null) {
            LaunchedEffect(flattened) { kotlinx.coroutines.delay(8000); if (vm.flattened === flattened) vm.flattened = null }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp).clip(RoundedCornerShape(RadiusContainer))
                    .background(Color(0xFF2A2C31)).padding(start = 14.dp, end = 4.dp).testTag("flatten_done")
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = Green)
                Text(stringResource(R.string.flatten_curve_done), style = txt(14, color = Color.White), modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                Box(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(RadiusElement)).clickable(role = Role.Button) { vm.undoFlattenCurve() }
                        .testTag("flatten_undo").padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.undo), style = txt(14, FontWeight.SemiBold, AccentOnDark)) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            for (f in ScanFilter.entries) {
                val on = page.scanFilter == f
                val look = looks.getValue(f)
                Column(
                    Modifier.clip(RoundedCornerShape(RadiusElement)).selectable(selected = on, role = androidx.compose.ui.semantics.Role.RadioButton) { if (!on) vm.setFilter(page, f) },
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
        // Main tools per design 4.5; Redact, Text and Delete wait under More so each target stays wide.
        Column(Modifier.fillMaxWidth().background(Night)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(DarkLine))
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp)) {
                ToolItem(Icons.Outlined.Crop, stringResource(R.string.crop)) { vm.open(Screen.Crop(id, page.id)) }
                ToolItem(Icons.Outlined.Rotate90DegreesCw, stringResource(R.string.rotate)) { vm.rotate(page) }
                ToolItem(Icons.Outlined.Tune, stringResource(R.string.adjust), on = adjusting) {
                    brightness = page.brightness; contrast = page.contrast; adjusting = true
                }
                ToolItem(UncurlIcon, stringResource(R.string.flatten_curve), on = flattened != null || page.id in vm.flattening, tag = "tool_uncurl") {
                    vm.flattenCurve(page)
                }
                ToolItem(Icons.Outlined.AutoFixHigh, stringResource(R.string.clean_up), on = cleaning) { cleaning = true }
                ToolItem(Icons.Outlined.MoreHoriz, stringResource(R.string.more_tools), on = more, tag = "tool_more") { more = true }
            }
        }
    }

    if (more) {
        ModalBottomSheet(
            onDismissRequest = { more = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Night,
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                MoreRow(Icons.Outlined.FormatColorFill, stringResource(R.string.redact), OnDark) {
                    more = false; vm.open(Screen.Markup(id, pager.currentPage, sign = false))
                }
                MoreRow(Icons.AutoMirrored.Outlined.Notes, stringResource(R.string.text), OnDark) {
                    more = false; vm.open(Screen.Text(id, pager.currentPage))
                }
                // Uncurl can be undone any time while its curved photo is kept, not only from the bar.
                val canUndo by produceState(false, page.id, page.version) { value = vm.canUndoUncurl(page) }
                if (canUndo) MoreRow(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.undo_uncurl), OnDark) {
                    more = false; vm.undoUncurl(page)
                }
                MoreRow(Icons.Outlined.DeleteOutline, stringResource(R.string.delete), Danger) { more = false; confirmDelete = true }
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

    if (cleaning) CleanUpSheet(page, cleanStart, choice, marks?.report, vm) { cleaning = false }

    if (confirmDelete) {
        ModalBottomSheet(
            onDismissRequest = { confirmDelete = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Night,
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
                Text(
                    stringResource(R.string.delete_page_q), style = txt(19, FontWeight.SemiBold, Color.White),
                    modifier = Modifier.semantics { heading() },
                )
                Text(stringResource(R.string.cant_undo), style = txt(14, color = OnDark), modifier = Modifier.padding(top = 8.dp))
                Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DarkSheetButton(stringResource(R.string.cancel), primary = false) { confirmDelete = false }
                    DarkSheetButton(stringResource(R.string.delete), primary = true, fill = ErrorText) { confirmDelete = false; vm.deletePage(page) }
                }
            }
        }
    }
}

/** The kept curved photo of [before] (design 4.5), or null while it loads or once it is gone. */
@Composable
private fun curvedBefore(vm: AppViewModel, before: PageEntity, rotation: Int): Bitmap? {
    val bitmap by produceState<Bitmap?>(null, before, rotation) { value = vm.curvedPreview(before, rotation) }
    return bitmap
}

/** Design 4.5: the curved page small at the start, an arrow, the flattened page large. */
@Composable
private fun BeforeAfter(before: Bitmap, after: @Composable () -> Unit) {
    Row(Modifier.fillMaxSize().testTag("flatten_compare"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(0.34f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Image(
                before.asImageBitmap(), stringResource(R.string.before_label),
                Modifier.fillMaxWidth().aspectRatio(before.width.toFloat() / max(1, before.height)).clip(RoundedCornerShape(RadiusInner)),
                contentScale = ContentScale.Fit,
            )
            Text(stringResource(R.string.before), style = txt(12, color = Faint))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(24.dp), tint = Faint)
        Column(Modifier.weight(0.66f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth()) { after() }
            Text(stringResource(R.string.after), style = txt(12, color = Faint))
        }
    }
}

/** Dashed accent marks over what clean-up found (design 4.6), for the parts that are switched on. */
@Composable
private fun CleanMarksOverlay(marks: CleanMarks, choice: CleanChoice, modifier: Modifier) {
    if (marks.aspect <= 0f) return
    val show = (if (choice.fingers) marks.fingers.map { it to true } else emptyList()) +
        (if (choice.edges) marks.edges.map { it to false } else emptyList())
    if (show.isEmpty()) return
    Canvas(modifier.testTag("clean_marks")) {
        // Where ContentScale.Fit put the page inside this box.
        val w = min(size.width, size.height * marks.aspect)
        val h = w / marks.aspect
        val left = (size.width - w) / 2f
        val top = (size.height - h) / 2f
        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
        for ((r, round) in show) {
            val o = Offset(left + r.left * w, top + r.top * h)
            val s = Size(max(2f, r.width() * w), max(2f, r.height() * h))
            val radius = if (round) CornerRadius(min(s.width, s.height) / 2f) else CornerRadius.Zero
            drawRoundRect(AccentMuted, o, s, radius)
            drawRoundRect(Accent, o, s, radius, style = Stroke(width = 2.dp.toPx(), pathEffect = dash))
        }
    }
}

/** A page tool: icon over a label, at least 48 dp wide and 64 dp tall; accent while its tool is open. */
@Composable
private fun RowScope.ToolItem(icon: ImageVector, label: String, on: Boolean = false, tag: String? = null, onClick: () -> Unit) {
    val color = if (on) AccentOnDark else OnDark
    Column(
        Modifier.weight(1f).heightIn(min = 64.dp).clip(RoundedCornerShape(RadiusElement))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = on }
            .let { if (tag != null) it.testTag(tag) else it }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = color)
        Text(label, style = txt(12, if (on) FontWeight.SemiBold else FontWeight.Medium, color), maxLines = 1)
    }
}

/** A row of the More sheet: 56 dp tall, icon and label. */
@Composable
private fun MoreRow(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(RadiusElement)).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = color)
        Text(label, style = txt(16, color = color))
    }
}

/** Design 4.6: the page's clean-up fixes, each switchable, with what the checks found on this page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CleanUpSheet(page: PageEntity, start: Cleanup.Options, choice: CleanChoice, report: Cleanup.Report?, vm: AppViewModel, onClose: () -> Unit) {
    val found = report?.let { r ->
        listOfNotNull(
            stringResource(R.string.clean_found_finger).takeIf { r.fingers },
            stringResource(R.string.clean_found_edge).takeIf { r.edges },
            stringResource(R.string.clean_found_pattern).takeIf { r.moire },
        )
    }
    val sep = stringResource(R.string.clean_list_sep)
    val last = stringResource(R.string.clean_list_last)
    val summary = when {
        found == null -> stringResource(R.string.clean_checking)
        found.isEmpty() -> stringResource(R.string.clean_nothing)
        else -> stringResource(R.string.clean_found, if (found.size == 1) found[0] else found.dropLast(1).joinToString(sep) + last + found.last())
    }
    val noPattern = report != null && !report.moire
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Night, scrimColor = Color.Transparent,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            Text(stringResource(R.string.clean_up), style = txt(19, FontWeight.SemiBold, Color.White), modifier = Modifier.semantics { heading() })
            Text(summary, style = txt(14, color = Faint), modifier = Modifier.padding(top = 2.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
            CleanSwitch(stringResource(R.string.clean_fingers), stringResource(R.string.clean_fingers_sub), choice.fingers, "clean_fingers") { choice.fingers = it }
            CleanSwitch(stringResource(R.string.clean_edges), stringResource(R.string.clean_edges_sub), choice.edges, "clean_edges") { choice.edges = it }
            CleanSwitch(
                stringResource(R.string.clean_moire), stringResource(if (noPattern) R.string.clean_moire_sub_none else R.string.clean_moire_sub),
                choice.moire, "clean_moire",
            ) { choice.moire = it }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DarkSheetButton(stringResource(R.string.cancel), primary = false, onClick = onClose)
                DarkSheetButton(stringResource(R.string.apply), primary = true) {
                    val chosen = Cleanup.Options(fingers = choice.fingers, edges = choice.edges, moire = choice.moire)
                    onClose()
                    // Switching off a screen pattern that is not there changes nothing: no new render for it.
                    val unchanged = if (noPattern) chosen.copy(moire = start.moire) == start else chosen == start
                    if (!unchanged) vm.setCleanup(page, chosen)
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
private fun RowScope.DarkSheetButton(text: String, primary: Boolean, fill: Color = Accent, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(RadiusContainer)).background(if (primary) fill else DarkLine)
            .clickable(role = Role.Button, onClick = onClick),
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
