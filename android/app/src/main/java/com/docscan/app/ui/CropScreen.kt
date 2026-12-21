package com.docscan.app.ui

import kotlin.math.atan2
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.RotateLeft
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.PageEntity
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.PageModel
import com.docscan.app.image.PageStore
import com.docscan.app.image.Quad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min

/** Corner editor for a saved page. */
@Composable
fun CropScreen(page: PageEntity, vm: AppViewModel) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    CornerEditor(
        page.id, Quad.fromJson(page.quad), page.rotation, load = { ImageProcessor.sourcePreview(store, page.id) },
        onCancel = { vm.back() }, onApply = { vm.setShape(page, it.quad, it.turns - page.rotation); vm.back() },
    )
}

/**
 * What the person set. [quad]: on the photo as it was taken, null = the whole photo. [turns]: quarter turns
 * clockwise. [view], [photo] and [place]: the same corners on the photo as it was shown, and where on the screen.
 */
internal class Edges(val quad: Quad?, val turns: Int, val view: Quad, val photo: Bitmap, val place: Rect)

/**
 * The [Edges.quad] the editor gives back when Next is tapped with nothing changed, for [corners] shown
 * unturned: the same corners (and edge middles when curved), or null for the whole photo. Must follow
 * CornerEditor's apply().
 */
internal fun untouched(corners: Quad?): Quad? {
    val start = corners ?: Quad.FULL
    if (start.m == null && start.c.contentEquals(Quad.FULL.c)) return null
    return Quad(start.c.copyOf(), start.m?.copyOf())
}

/** The same edges, number for number (null = the whole photo). */
internal fun sameEdges(a: Quad?, b: Quad?): Boolean =
    if (a == null || b == null) a == null && b == null
    else a.c.contentEquals(b.c) && (a.m?.let { m -> b.m?.contentEquals(m) == true } ?: (b.m == null))

/** Corners and edge middles after a quarter turn clockwise of the photo under them, again from the top left. */
internal fun turnedClockwise(p: FloatArray): FloatArray {
    val out = FloatArray(16)
    for (group in 0..1) for (i in 0 until 4) {
        val from = group * 4 + (i + 3) % 4
        out[(group * 4 + i) * 2] = 1f - p[from * 2 + 1]
        out[(group * 4 + i) * 2 + 1] = p[from * 2]
    }
    return out
}

/**
 * Corner editor on the original photo, with optional curved edges ("Flatten"). [key] names the photo,
 * [load] reads it (off the main thread) and [turns] is how it is turned already. [first]: the step right after
 * the shutter, which goes on to the scan or back to the camera.
 */
@Composable
internal fun CornerEditor(
    key: Any, corners: Quad?, turns: Int, load: () -> Bitmap?, first: Boolean = false, noneFound: Boolean = false,
    onCancel: () -> Unit, onApply: (Edges) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photo by remember { mutableStateOf<ImageBitmap?>(null) }
    var turned by remember { mutableIntStateOf(turns.mod(4)) }
    val start = remember { corners ?: Quad.FULL }
    // 16 numbers: 4 corners then 4 edge middles (top, right, bottom, left), on the photo as shown.
    var pts by remember {
        var p = start.c + (start.m ?: start.straightMids())
        repeat(turns.mod(4)) { p = turnedClockwise(p) }
        mutableStateOf(p)
    }
    var curved by remember { mutableStateOf(start.m != null) }
    var active by remember { mutableIntStateOf(-1) }
    var touch by remember { mutableStateOf(Offset.Zero) }
    var place by remember { mutableStateOf(Rect.Zero) }
    var busy by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    /** Quarter turns tapped while the photo was loading or turning: carried out once it is free. */
    var queued by remember { mutableIntStateOf(0) }

    LaunchedEffect(key) {
        val read = withContext(Dispatchers.IO) {
            runCatching { load()?.let { if (turned == 0) it else ImageProcessor.rotate(it, turned * 90f) } }.getOrNull()
        }?.asImageBitmap()
        if (read == null) { Toast.makeText(context, R.string.photo_unreadable, Toast.LENGTH_LONG).show(); onCancel() } else photo = read
    }
    fun movePoint(i: Int, x: Float, y: Float) {
        val n = pts.copyOf()
        if (i >= 4 && !curved) {
            // The middle of a straight edge moves the whole edge.
            val a = i - 4; val b = (a + 1) % 4
            val dx = (x - pts[i * 2]).coerceIn(-minOf(pts[a * 2], pts[b * 2]), 1f - maxOf(pts[a * 2], pts[b * 2]))
            val dy = (y - pts[i * 2 + 1]).coerceIn(-minOf(pts[a * 2 + 1], pts[b * 2 + 1]), 1f - maxOf(pts[a * 2 + 1], pts[b * 2 + 1]))
            for (k in intArrayOf(a, b)) { n[k * 2] += dx; n[k * 2 + 1] += dy }
        } else {
            n[i * 2] = x.coerceIn(0f, 1f)
            n[i * 2 + 1] = y.coerceIn(0f, 1f)
        }
        if (!curved) Quad(n.copyOfRange(0, 8)).straightMids().copyInto(n, 8)
        pts = n
    }
    fun setCorners(q: Quad) { pts = q.c + q.straightMids(); curved = false }
    fun whole() = !curved && pts.copyOfRange(0, 8).contentEquals(Quad.FULL.c)
    fun turn(quarters: Int) {
        val image = photo?.asAndroidBitmap()
        if (image == null || busy) { queued = (queued + quarters) % 4; return }
        busy = true
        scope.launch {
            val next = withContext(Dispatchers.Default) { runCatching { ImageProcessor.rotate(image, quarters * 90f) }.getOrNull() }
            if (next != null) {
                var p = pts
                repeat(quarters) { p = turnedClockwise(p) }
                // "Whole photo" stays exactly that.
                pts = if (whole()) Quad.FULL.c + Quad.FULL.straightMids() else p
                photo = next.asImageBitmap()
                turned = (turned + quarters) % 4
            }
            busy = false
        }
    }
    fun findEdges() {
        val image = photo?.asAndroidBitmap() ?: return
        if (finding) return
        finding = true
        scope.launch {
            val q = withContext(Dispatchers.Default) { PageModel.detect(context, image) }
            finding = false
            if (q != null) setCorners(q) else Toast.makeText(context, R.string.no_page_found, Toast.LENGTH_SHORT).show()
        }
    }
    // Before the Apply effect below, so a queued turn sets busy before Apply looks at it.
    LaunchedEffect(queued, photo, busy) { if (queued != 0 && photo != null && !busy) { val q = queued; queued = 0; turn(q) } }
    // A tap on Apply or Next while the photo is still loading or turning is kept and carried out once it is ready.
    var wanted by remember { mutableStateOf(false) }
    fun apply() {
        val image = photo?.asAndroidBitmap()
        if (image == null || busy || queued != 0) {
            // For the device tests' logs: a Next that waits says what it waits for.
            if (!wanted) android.util.Log.i("DocScan", "edges: Next kept until the photo is free (shown ${image != null}, turning $busy, turns waiting $queued)")
            wanted = true; return
        }
        wanted = false
        var p = pts
        repeat((4 - turned) % 4) { p = turnedClockwise(p) }
        val quad = if (whole()) null else Quad(p.copyOfRange(0, 8), if (curved) p.copyOfRange(8, 16) else null)
        onApply(Edges(quad, turned, Quad(pts.copyOfRange(0, 8)), image, place))
    }
    // Also waits for the photo's place on the screen: the scan's animation starts from there.
    LaunchedEffect(wanted, photo, busy, place, queued) { if (wanted && photo != null && !busy && queued == 0 && place != Rect.Zero) apply() }

    // Takes every touch: the camera or the result is still underneath.
    Column(Modifier.fillMaxSize().background(Night).pointerInput(Unit) { detectTapGestures { } }.testTag("edges")) {
        Text(
            stringResource(if (first) R.string.edges_title else R.string.adjust_corners), style = txt(16, FontWeight.SemiBold, Color.White), textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp).semantics { heading() },
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)
            .onGloballyPositioned { box ->
                val img = photo
                if (img != null) {
                    val area = box.boundsInRoot()
                    val s = min(area.width / img.width, area.height / img.height)
                    place = Rect(Offset(area.center.x - img.width * s / 2, area.center.y - img.height * s / 2), Size(img.width * s, img.height * s))
                }
            }, contentAlignment = Alignment.Center) {
            val img = photo
            if (img == null) Spinner(40.dp, 4.dp) else {
                val density = LocalDensity.current
                val bw = with(density) { maxWidth.toPx() }; val bh = with(density) { maxHeight.toPx() }
                val s = min(bw / img.width, bh / img.height)
                val iw = img.width * s; val ih = img.height * s
                val ox = (bw - iw) / 2; val oy = (bh - ih) / 2
                fun screen(i: Int) = Offset(ox + pts[i * 2] * iw, oy + pts[i * 2 + 1] * ih)
                Canvas(
                    Modifier.fillMaxSize().pointerInput(img, curved, bw, bh) {
                        detectDragGestures(
                            onDragStart = { p ->
                                // A corner wins over the middle of an edge when both are near.
                                active = (0 until 8).minByOrNull { val q = screen(it); hypot(q.x - p.x, q.y - p.y) + if (it < 4) 0f else 8.dp.toPx() }
                                    ?.takeIf { val q = screen(it); hypot(q.x - p.x, q.y - p.y) < 48.dp.toPx() } ?: -1
                                touch = p
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val i = active
                                if (i >= 0) {
                                    movePoint(i, (change.position.x - ox) / iw, (change.position.y - oy) / ih)
                                    touch = change.position
                                }
                            },
                            onDragEnd = { active = -1 },
                            onDragCancel = { active = -1 },
                        )
                    }
                ) {
                    drawImage(img, dstOffset = IntOffset(ox.toInt(), oy.toInt()), dstSize = IntSize(iw.toInt(), ih.toInt()))
                    val outline = Path().apply {
                        val c = (0 until 4).map { screen(it) }
                        val m = (4 until 8).map { screen(it) }
                        moveTo(c[0].x, c[0].y)
                        for (e in 0 until 4) {
                            val a = c[e]; val b = c[(e + 1) % 4]; val mid = m[e]
                            if (curved) {
                                // Quadratic curve through the middle point.
                                quadraticBezierTo(2 * mid.x - (a.x + b.x) / 2, 2 * mid.y - (a.y + b.y) / 2, b.x, b.y)
                            } else lineTo(b.x, b.y)
                        }
                        close()
                    }
                    // What is left out is dimmed.
                    val rest = Path().apply { addRect(Rect(Offset(ox, oy), Size(iw, ih))); addPath(outline); fillType = PathFillType.EvenOdd }
                    drawPath(rest, Night.copy(alpha = 0.45f))
                    // White around the blue, as on the camera: seen on any paper or table.
                    drawPath(outline, Color.White, style = Stroke(5.dp.toPx(), join = StrokeJoin.Round))
                    drawPath(outline, LiveEdge, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
                    for (i in 0 until 8) {
                        val p = screen(i)
                        val corner = i < 4
                        if (!corner && !curved) {
                            // A bar along the edge: it moves the edge, not a point.
                            val from = screen(i - 4); val to = screen((i - 3) % 4)
                            val along = Math.toDegrees(atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble())).toFloat()
                            val bar = Size(30.dp.toPx(), 10.dp.toPx())
                            val at = Offset(p.x - bar.width / 2, p.y - bar.height / 2)
                            rotate(along, p) {
                                drawRoundRect(Color.White, at, bar, CornerRadius(bar.height / 2))
                                drawRoundRect(LiveEdge, at, bar, CornerRadius(bar.height / 2), style = Stroke(2.5.dp.toPx()))
                            }
                            continue
                        }
                        val r = if (corner) 12.dp.toPx() else 8.dp.toPx()
                        drawCircle(Color.White, r, p)
                        drawCircle(LiveEdge, r, p, style = Stroke(3.dp.toPx()))
                    }
                    // Magnifier while dragging.
                    if (active >= 0) {
                        val p = screen(active)
                        val r = 52.dp.toPx()
                        val center = Offset(if (p.x > size.width / 2) r + 8.dp.toPx() else size.width - r - 8.dp.toPx(), r + 8.dp.toPx())
                        val zoom = 2.5f
                        val circle = Path().apply { addOval(Rect(center, r)) }
                        clipPath(circle) {
                            drawRect(DarkTile, center - Offset(r, r), Size(2 * r, 2 * r))
                            drawImage(
                                img,
                                dstOffset = IntOffset((center.x - (p.x - ox) * zoom).toInt(), (center.y - (p.y - oy) * zoom).toInt()),
                                dstSize = IntSize((iw * zoom).toInt(), (ih * zoom).toInt()),
                            )
                            drawLine(LiveEdge, Offset(center.x, center.y - r), Offset(center.x, center.y + r), 1.dp.toPx())
                            drawLine(LiveEdge, Offset(center.x - r, center.y), Offset(center.x + r, center.y), 1.dp.toPx())
                        }
                        drawCircle(Color.White, r, center, style = Stroke(3.dp.toPx()))
                    }
                }
                // The corners for a screen reader: found by name, moved with its actions menu.
                val half = with(density) { 24.dp.toPx() }
                val moves = listOf(
                    stringResource(R.string.move_up) to Offset(0f, -0.02f), stringResource(R.string.move_down) to Offset(0f, 0.02f),
                    stringResource(R.string.move_left) to Offset(-0.02f, 0f), stringResource(R.string.move_right) to Offset(0.02f, 0f),
                )
                // Then the four edges (the middle points while flattening), reached the same way.
                listOf(
                    R.string.corner_top_left, R.string.corner_top_right, R.string.corner_bottom_right, R.string.corner_bottom_left,
                    R.string.edge_top, R.string.edge_right, R.string.edge_bottom, R.string.edge_left,
                ).forEachIndexed { i, id ->
                    val name = stringResource(id)
                    Box(
                        Modifier.align(AbsoluteAlignment.TopLeft)
                            .absoluteOffset { screen(i).let { IntOffset((it.x - half).toInt(), (it.y - half).toInt()) } }
                            .size(48.dp)
                            .semantics {
                                contentDescription = name
                                customActions = moves.map { (label, by) ->
                                    CustomAccessibilityAction(label) { movePoint(i, pts[i * 2] + by.x, pts[i * 2 + 1] + by.y); true }
                                }
                            },
                    )
                }
            }
            // Looking for the edges: the app's spinner in the middle of the photo.
            if (finding) Spinner(40.dp, 4.dp)
        }
        Text(
            stringResource(if (curved) R.string.flatten_help else if (noneFound && whole()) R.string.no_page_found else R.string.crop_help),
            style = txt(14, color = Faint), textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                // Left stays on the left in Arabic too: these are real directions.
                val left: @Composable () -> Unit = { EdgeTool(Icons.Outlined.RotateLeft, R.string.edges_left, "edges_left") { turn(3) } }
                val right: @Composable () -> Unit = { EdgeTool(Icons.Outlined.RotateRight, R.string.edges_right, "edges_right") { turn(1) } }
                if (arabicUi) { right(); left() } else { left(); right() }
                // One button: the whole photo, or back to the edges the app finds.
                if (whole()) EdgeTool(Icons.Outlined.CropFree, R.string.edges_auto_crop, "edges_auto") { findEdges() }
                else EdgeTool(Icons.Outlined.Fullscreen, R.string.edges_whole, "edges_whole") { setCorners(Quad.FULL) }
                EdgeTool(Icons.Outlined.Gesture, R.string.flatten, "edges_curve", on = curved, toggle = true) {
                    curved = !curved
                    if (!curved) {
                        val n = pts.copyOf()
                        Quad(n.copyOfRange(0, 8)).straightMids().copyInto(n, 8)
                        pts = n
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ResultButton(stringResource(if (first) R.string.cap_retake_short else R.string.cancel), false, Modifier.weight(1f).fillMaxHeight().testTag("edges_back"), null, onClick = onCancel)
                ResultButton(
                    stringResource(if (first) R.string.w_next else R.string.apply), true,
                    // As on the result screen: two equal buttons in Arabic and in large text.
                    Modifier.weight(if (arabicUi || LocalDensity.current.fontScale > 1.15f) 1f else 1.35f).fillMaxHeight().testTag("edges_next"), null,
                    end = if (first) Icons.AutoMirrored.Outlined.ArrowForward else null, onClick = { apply() },
                )
            }
        }
    }
}

@Composable
private fun RowScope.EdgeTool(icon: ImageVector, label: Int, tag: String, on: Boolean = false, toggle: Boolean = false, onClick: () -> Unit) {
    Column(
        // An on/off tool is read out as a switch with its state, not only shown in blue.
        Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(RadiusElement))
            .then(if (toggle) Modifier.toggleable(on, role = Role.Switch) { onClick() } else Modifier.clickable(role = Role.Button, onClick = onClick))
            .padding(vertical = 6.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = if (on) LiveEdge else Color.White)
        Text(stringResource(label), style = txt(12, FontWeight.Medium, if (on) LiveEdge else OnDark), textAlign = TextAlign.Center)
    }
}
