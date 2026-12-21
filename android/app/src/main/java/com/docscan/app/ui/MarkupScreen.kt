package com.docscan.app.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.offset
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Square
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.Mark
import com.docscan.app.image.PageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Redact (black boxes) or sign (place saved signatures) on the pages of a document. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkupScreen(doc: DocumentWithPages, startIndex: Int, sign: Boolean, firstSignature: String?, vm: AppViewModel, startWhite: Boolean = false) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    val pages = doc.orderedPages
    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, max(0, pages.lastIndex))) }
    val page = pages.getOrNull(index) ?: return
    val marks = remember { mutableStateMapOf<String, SnapshotStateList<Mark>>() }
    val bases = remember { mutableStateMapOf<String, ImageBitmap>() }
    val sigImages = remember { mutableStateMapOf<String, ImageBitmap>() }
    var selected by remember { mutableIntStateOf(-1) }
    var picking by remember { mutableStateOf(false) }
    var pendingSignature by remember { mutableStateOf(firstSignature) }
    var whiteout by remember { mutableStateOf(startWhite) }
    // Marks added by each action on each page, newest last, for Undo.
    val actions = remember { mutableStateMapOf<String, SnapshotStateList<Int>>() }
    val scope = rememberCoroutineScope()

    val list = marks.getOrPut(page.id) { mutableStateListOf(*Mark.listFromJson(page.markup).toTypedArray()) }
    val pageActions = actions.getOrPut(page.id) { mutableStateListOf() }
    LaunchedEffect(page.id) {
        selected = -1
        if (page.id !in bases) withContext(Dispatchers.Default) { ImageProcessor.renderBase(store, page, clean = vm.repo.settings.autoClean) }?.let { bases[page.id] = it.asImageBitmap() }
    }
    LaunchedEffect(list.size, pendingSignature, bases[page.id]) {
        val ids = list.mapNotNull { it.signature } + listOfNotNull(pendingSignature)
        for (id in ids) if (id !in sigImages) withContext(Dispatchers.IO) { BitmapFactory.decodeFile(store.signature(id).path) }?.let { sigImages[id] = it.asImageBitmap() }
        // Place a newly chosen signature in the middle of the page.
        val sig = pendingSignature
        val img = sig?.let { sigImages[it] }
        val base = bases[page.id]
        if (sig != null && img != null && base != null) {
            val w = 0.36f
            val h = w * img.height / img.width * base.width / base.height
            list += Mark(Mark.Kind.SIGN, (1 - w) / 2, 0.62f, w, h, sig)
            selected = list.lastIndex
            pendingSignature = null
        }
    }

    var pickingText by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    // Marks not yet saved are not thrown away by one tap.
    fun edited() = pages.any { p -> marks[p.id]?.let { Mark.listToJson(it) != Mark.listToJson(Mark.listFromJson(p.markup)) } == true }
    val changed = edited()
    BackHandler(changed) { leaving = true }
    if (leaving) SheetDialog(
        onDismissRequest = { leaving = false },
        title = { Text(stringResource(R.string.markup_discard_q)) },
        text = { Text(stringResource(R.string.markup_discard_body)) },
        confirmButton = { TextButton(onClick = { leaving = false; vm.back() }) { Text(stringResource(R.string.markup_discard), color = ErrorText) } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.markup_keep)) } },
    )

    if (pickingText) {
        val lines = remember(page.id, page.ocrJson) { com.docscan.app.ocr.ocrLinesFromJson(page.ocrJson) }
        val chosen = remember { mutableStateListOf<Int>() }
        PickerSheet(
            stringResource(R.string.blackout_text_title), { pickingText = false },
            buttons = {
                SheetButton(stringResource(R.string.cancel)) { pickingText = false }
                SheetButton(stringResource(R.string.done), primary = true, enabled = chosen.isNotEmpty()) {
                    for (i in chosen.sorted()) {
                        val l = lines[i]
                        // A little larger than the text, so no letter edge shows.
                        val x = (l.x - 0.005f).coerceAtLeast(0f); val y = (l.y - l.h * 0.1f).coerceAtLeast(0f)
                        list += Mark(Mark.Kind.REDACT, x, y, (l.w + 0.01f).coerceAtMost(1f - x), (l.h * 1.2f).coerceAtMost(1f - y))
                    }
                    pageActions += chosen.size
                    pickingText = false
                }
            },
        ) {
            if (lines.isEmpty()) Text(stringResource(R.string.blackout_text_none), style = txt(14, color = Sub))
            else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                itemsIndexed(lines) { i, line ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(i in chosen, role = androidx.compose.ui.semantics.Role.Checkbox) { if (it) chosen.add(i) else chosen.remove(i) },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        androidx.compose.material3.Checkbox(i in chosen, null)
                        Text(line.text, style = txt(15), modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Night)) {
        Header(
            stringResource(if (sign) R.string.sign else R.string.redact), dark = true,
            start = { LinkButton(stringResource(R.string.cancel), Color.White) { if (edited()) leaving = true else vm.back() } },
            end = {
                PillButton(stringResource(R.string.done)) {
                    // A signature chosen a moment ago may not be placed yet (page still loading): place it now.
                    pendingSignature?.let { sig ->
                        val img = sigImages[sig] ?: BitmapFactory.decodeFile(store.signature(sig).path)?.asImageBitmap()
                        val base = bases[page.id]
                        val w = 0.36f
                        val sigRatio = img?.let { it.height.toFloat() / it.width } ?: 0.4f
                        val pageRatio = base?.let { it.width.toFloat() / it.height } ?: 0.707f
                        list += Mark(Mark.Kind.SIGN, (1 - w) / 2, 0.62f, w, sigRatio * w * pageRatio, sig)
                        pendingSignature = null
                    }
                    for (p in pages) {
                        val edited = marks[p.id] ?: continue
                        if (Mark.listToJson(edited) != p.markup) vm.setMarks(p, edited.toList())
                    }
                    vm.back()
                }
            },
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = index > 0, onClick = { index-- }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.previous_page), tint = if (index > 0) Color.White else DarkLine)
            }
            Text(stringResource(R.string.page_x_of_y, index + 1, pages.size), style = txt(14, FontWeight.Medium, OnDark),
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            IconButton(enabled = index < pages.lastIndex, onClick = { index++ }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_page), tint = if (index < pages.lastIndex) Color.White else DarkLine)
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            val base = bases[page.id]
            if (base == null) CircularProgressIndicator(color = Color.White)
            else {
                val density = LocalDensity.current
                val boxW = with(density) { maxWidth.toPx() }
                val boxH = with(density) { maxHeight.toPx() }
                val s = min(boxW / base.width, boxH / base.height)
                val iw = base.width * s; val ih = base.height * s
                val ox = (boxW - iw) / 2; val oy = (boxH - ih) / 2
                fun norm(p: Offset) = Offset(((p.x - ox) / iw).coerceIn(0f, 1f), ((p.y - oy) / ih).coerceIn(0f, 1f))
                var draft by remember(page.id) { mutableStateOf<Rect?>(null) }
                var dragMode by remember { mutableIntStateOf(0) } // 1 draw, 2 move, 3 resize, 4 white-out brush
                val brushW = 0.035f
                val brushH = brushW * iw / ih
                var lastDab by remember { mutableStateOf(Offset.Zero) }
                fun dab(n: Offset) {
                    list += Mark(Mark.Kind.ERASE, (n.x - brushW / 2).coerceIn(0f, 1f - brushW), (n.y - brushH / 2).coerceIn(0f, 1f - brushH), brushW, brushH)
                    lastDab = n
                }
                Canvas(
                    // Tagged so a test can wait for the page picture before drawing on it.
                    Modifier.fillMaxSize().testTag("markup_canvas")
                        .pointerInput(page.id, sign, base, whiteout, boxW, boxH) {
                            detectTapGestures { p ->
                                val n = norm(p)
                                if (!sign && whiteout) { dab(n); pageActions += 1; return@detectTapGestures }
                                val hit = list.indexOfLast { it.x <= n.x && n.x <= it.x + it.w && it.y <= n.y && n.y <= it.y + it.h }
                                if (sign) selected = if (hit >= 0 && list[hit].kind == Mark.Kind.SIGN) hit else -1
                                else if (hit >= 0 && list[hit].kind == Mark.Kind.REDACT) list.removeAt(hit)
                            }
                        }
                        .pointerInput(page.id, sign, base, whiteout, boxW, boxH) {
                            var start = Offset.Zero
                            var stroke = 0
                            detectDragGestures(
                                onDragStart = { p ->
                                    val n = norm(p); start = n
                                    if (!sign && whiteout) { dragMode = 4; dab(n); stroke = 1 }
                                    else if (!sign) { dragMode = 1; draft = Rect(n, n) } else {
                                        val sel = list.getOrNull(selected)
                                        val corner = sel != null && abs(n.x - (sel.x + sel.w)) < 0.06f && abs(n.y - (sel.y + sel.h)) < 0.06f
                                        val hit = list.indexOfLast { it.kind == Mark.Kind.SIGN && it.x <= n.x && n.x <= it.x + it.w && it.y <= n.y && n.y <= it.y + it.h }
                                        dragMode = when {
                                            corner -> 3
                                            hit >= 0 -> { selected = hit; 2 }
                                            else -> 0
                                        }
                                    }
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    val dx = amount.x / iw; val dy = amount.y / ih
                                    when (dragMode) {
                                        1 -> draft = Rect(start, norm(change.position))
                                        4 -> {
                                            val n = norm(change.position)
                                            val d = n - lastDab
                                            if (abs(d.x) > brushW * 0.35f || abs(d.y) > brushH * 0.35f) { dab(n); stroke++ }
                                        }
                                        2 -> list.getOrNull(selected)?.let { m ->
                                            list[selected] = m.copy(x = (m.x + dx).coerceIn(0f, 1f - m.w), y = (m.y + dy).coerceIn(0f, 1f - m.h))
                                        }
                                        3 -> list.getOrNull(selected)?.let { m ->
                                            val ratio = m.h / m.w
                                            val w = (m.w + dx).coerceIn(0.08f, 1f - m.x)
                                            list[selected] = m.copy(w = w, h = min(w * ratio, 1f - m.y))
                                        }
                                    }
                                },
                                onDragEnd = {
                                    val d = draft
                                    if (dragMode == 1 && d != null) {
                                        val r = Rect(min(d.left, d.right), min(d.top, d.bottom), max(d.left, d.right), max(d.top, d.bottom))
                                        if (r.width > 0.01f && r.height > 0.005f) { list += Mark(Mark.Kind.REDACT, r.left, r.top, r.width, r.height); pageActions += 1 }
                                    }
                                    if (dragMode == 4 && stroke > 0) pageActions += stroke
                                    draft = null; dragMode = 0
                                },
                            )
                        }
                ) {
                    drawImage(base, dstOffset = androidx.compose.ui.unit.IntOffset(ox.toInt(), oy.toInt()), dstSize = IntSize(iw.toInt(), ih.toInt()))
                    list.forEachIndexed { i, m ->
                        val tl = Offset(ox + m.x * iw, oy + m.y * ih)
                        val sz = Size(m.w * iw, m.h * ih)
                        when (m.kind) {
                            Mark.Kind.REDACT -> drawRect(Color.Black, tl, sz)
                            Mark.Kind.ERASE -> drawOval(Color.White, tl, sz)
                            Mark.Kind.SIGN -> {
                                sigImages[m.signature]?.let { img ->
                                    drawImage(img, dstOffset = androidx.compose.ui.unit.IntOffset(tl.x.toInt(), tl.y.toInt()), dstSize = IntSize(sz.width.toInt(), sz.height.toInt()))
                                }
                                if (i == selected) {
                                    drawRect(Accent, tl, sz, style = Stroke(2.dp.toPx()))
                                    drawCircle(Color.White, 9.dp.toPx(), Offset(tl.x + sz.width, tl.y + sz.height))
                                    drawCircle(Accent, 9.dp.toPx(), Offset(tl.x + sz.width, tl.y + sz.height), style = Stroke(3.dp.toPx()))
                                }
                            }
                        }
                    }
                    draft?.let { d ->
                        val l = ox + min(d.left, d.right) * iw; val t = oy + min(d.top, d.bottom) * ih
                        drawRect(Color.Black.copy(alpha = 0.7f), Offset(l, t), Size(abs(d.width) * iw, abs(d.height) * ih))
                    }
                }
            }
        }
        Text(
            stringResource(if (sign) R.string.sign_help else if (whiteout) R.string.whiteout_help else R.string.redact_help), style = txt(13, color = Faint),
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        )
        if (!sign && !whiteout) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            LinkButton(stringResource(R.string.blackout_text), Color.White) { pickingText = true }
        }
        if (sign) Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DarkButton(Icons.Outlined.Draw, stringResource(R.string.signatures), Modifier.weight(1f)) { picking = true }
            DarkButton(Icons.Outlined.DeleteOutline, stringResource(R.string.delete), Modifier.weight(1f), enabled = selected >= 0) {
                if (selected in list.indices) list.removeAt(selected); selected = -1
            }
        } else Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DarkButton(Icons.Outlined.Square, stringResource(R.string.tool_blackout), Modifier.weight(1f), selected = !whiteout) { whiteout = false }
            DarkButton(Icons.Outlined.AutoFixHigh, stringResource(R.string.tool_whiteout), Modifier.weight(1f).testTag("tool_whiteout"), selected = whiteout) { whiteout = true }
            DarkButton(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.undo), Modifier.weight(1f), enabled = pageActions.isNotEmpty()) {
                val n = pageActions.removeAt(pageActions.lastIndex)
                repeat(minOf(n, list.size)) { list.removeAt(list.lastIndex) }
            }
        }
    }
    if (picking) SignaturePicker(vm, onDismiss = { picking = false }) { sig -> picking = false; scope.launch { pendingSignature = sig } }
}

@Composable
fun DarkButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier,
    enabled: Boolean = true, selected: Boolean = false, onClick: () -> Unit,
) {
    Row(
        modifier.height(52.dp).clip(RoundedCornerShape(RadiusContainer)).background(if (selected) Accent else DarkTile)
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).semantics { if (selected) this.selected = true },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (enabled) Color.White else Color(0x66FFFFFF)
        Icon(icon, null, Modifier.size(20.dp), tint = c)
        Spacer(Modifier.width(6.dp))
        Text(label, style = txt(14, FontWeight.SemiBold, c))
    }
}

/** Saved signatures plus a pad to draw a new one. Calls [onPick] with the signature id. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignaturePicker(vm: AppViewModel, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    var ids by remember { mutableStateOf(vm.signatures()) }
    var drawing by remember { mutableStateOf(ids.isEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<String?>(null) }
    removing?.let { id ->
        SheetDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.delete_signature_q)) },
            text = { Text(stringResource(R.string.cant_undo)) },
            confirmButton = { TextButton(onClick = { removing = null; vm.deleteSignature(id); ids = vm.signatures() }) { Text(stringResource(R.string.delete), color = ErrorText) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (drawing) {
        // Once Save is tapped the signature is on its way: ignore Cancel/Back and further taps.
        SignaturePad(saving = saving, onCancel = { if (!saving) { if (ids.isEmpty()) onDismiss() else drawing = false } }) { bmp ->
            if (!saving) { saving = true; vm.saveSignature(bmp, onPick) }
        }
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card) {
        Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.signatures), style = txt(17, FontWeight.SemiBold))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((n, id) in ids.withIndex()) {
                    val img = remember(id) { BitmapFactory.decodeFile(store.signature(id).path)?.asImageBitmap() }
                    Box(
                        Modifier.size(150.dp, 84.dp).clip(RoundedCornerShape(RadiusContainer)).border(1.dp, Line, RoundedCornerShape(RadiusContainer))
                            .clickable { onPick(id) }.padding(8.dp)
                    ) {
                        if (img != null) Image(img, stringResource(R.string.signature_n, n + 1), Modifier.fillMaxSize())
                        // A full-size target around the small cross: it deletes for good.
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-8).dp).size(48.dp)
                                .clickable(role = androidx.compose.ui.semantics.Role.Button) { removing = id },
                            contentAlignment = Alignment.TopEnd,
                        ) { Icon(Icons.Outlined.Close, stringResource(R.string.delete_signature, n + 1), Modifier.padding(8.dp).size(18.dp), tint = Sub) }
                    }
                }
                Box(
                    Modifier.size(150.dp, 84.dp).clip(RoundedCornerShape(RadiusContainer)).border(1.dp, Control, RoundedCornerShape(RadiusContainer))
                        .clickable { drawing = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Add, null, tint = Accent)
                        Text(stringResource(R.string.new_signature), style = txt(14, FontWeight.SemiBold, Accent))
                    }
                }
            }
        }
    }
}

/** Draw a signature with a finger; saved as a transparent PNG cropped to the ink. */
@Composable
fun SignaturePad(saving: Boolean = false, onCancel: () -> Unit, onSave: (Bitmap) -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val ink = Color(0xFF1B2A6B)
    SheetDialog(
        onDismissRequest = onCancel,
        // A signature being drawn is not thrown away by a tap outside or a drag down: only Cancel closes it
        // then. The pad takes its own drags, so drawing does not move the sheet.
        canDismiss = { strokes.isEmpty() && current.isEmpty() },
        title = { Text(stringResource(R.string.new_signature)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(RadiusContainer)).background(Ground).border(1.dp, Line, RoundedCornerShape(RadiusContainer))
                    .testTag("signature_pad")
            ) {
                if (strokes.isEmpty() && current.isEmpty()) Text(stringResource(R.string.sign_here), style = txt(15, color = Control), modifier = Modifier.align(Alignment.Center))
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        size = this.size
                        detectDragGestures(
                            onDragStart = { current = listOf(it) },
                            onDrag = { change, _ -> change.consume(); current = current + change.position },
                            onDragEnd = { if (current.size > 1) strokes += current; current = emptyList() },
                            // Keep what was drawn even if the system cuts the gesture short.
                            onDragCancel = { if (current.size > 1) strokes += current; current = emptyList() },
                        )
                    }
                ) {
                    for (s in strokes + listOf(current)) {
                        if (s.size < 2) continue
                        val path = Path().apply { moveTo(s[0].x, s[0].y); s.drop(1).forEach { lineTo(it.x, it.y) } }
                        drawPath(path, ink, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            PrimaryButton(stringResource(R.string.save), Modifier.fillMaxWidth(), enabled = strokes.isNotEmpty() && !saving) { onSave(renderSignature(strokes, size, ink)) }
            }
        },
        confirmButton = {},
        dismissButton = {
            Row {
                TextButton(onClick = { strokes.clear() }) { Text(stringResource(R.string.clear)) }
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

private fun renderSignature(strokes: List<List<Offset>>, size: IntSize, ink: Color): Bitmap {
    val pts = strokes.flatten()
    val pad = 12f
    val minX = max(0f, pts.minOf { it.x } - pad); val minY = max(0f, pts.minOf { it.y } - pad)
    val maxX = min(size.width.toFloat(), pts.maxOf { it.x } + pad); val maxY = min(size.height.toFloat(), pts.maxOf { it.y } + pad)
    val scale = 2f
    val w = max(1, ((maxX - minX) * scale).toInt()); val h = max(1, ((maxY - minY) * scale).toInt())
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(255, (ink.red * 255).toInt(), (ink.green * 255).toInt(), (ink.blue * 255).toInt())
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 7f * scale / 2f
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    for (s in strokes) {
        val path = android.graphics.Path()
        path.moveTo((s[0].x - minX) * scale, (s[0].y - minY) * scale)
        s.drop(1).forEach { path.lineTo((it.x - minX) * scale, (it.y - minY) * scale) }
        canvas.drawPath(path, paint)
    }
    return bmp
}
