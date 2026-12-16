package com.docscan.app.ui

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
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material3.CircularProgressIndicator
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
        page.id, Quad.fromJson(page.quad), load = { ImageProcessor.sourcePreview(store, page.id) },
        onCancel = { vm.back() }, onApply = { vm.setQuad(page, it); vm.back() },
    )
}

/**
 * Corner editor on the original photo, with optional curved edges ("Flatten"). [key] names the photo,
 * [load] reads it (off the main thread); [onApply] gets null when the whole photo is the page.
 */
@Composable
fun CornerEditor(key: Any, corners: Quad?, load: () -> Bitmap?, onCancel: () -> Unit, onApply: (Quad?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photo by remember { mutableStateOf<ImageBitmap?>(null) }
    val start = remember { corners ?: Quad.FULL }
    // 16 numbers: 4 corners then 4 edge middles (top, right, bottom, left).
    var pts by remember { mutableStateOf(start.c + (start.m ?: start.straightMids())) }
    var curved by remember { mutableStateOf(start.m != null) }
    var active by remember { mutableIntStateOf(-1) }
    var touch by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(key) {
        val read = withContext(Dispatchers.IO) { runCatching { load() }.getOrNull() }?.asImageBitmap()
        if (read == null) { Toast.makeText(context, R.string.photo_unreadable, Toast.LENGTH_LONG).show(); onCancel() } else photo = read
    }
    fun movePoint(i: Int, x: Float, y: Float) {
        val n = pts.copyOf()
        n[i * 2] = x.coerceIn(0f, 1f)
        n[i * 2 + 1] = y.coerceIn(0f, 1f)
        if (!curved) Quad(n.copyOfRange(0, 8)).straightMids().copyInto(n, 8)
        pts = n
    }
    fun setCorners(q: Quad) { pts = q.c + q.straightMids(); curved = false }

    Column(Modifier.fillMaxSize().background(Night)) {
        Header(
            stringResource(R.string.adjust_corners), dark = true,
            start = { LinkButton(stringResource(R.string.cancel), Color.White) { onCancel() } },
            end = {
                PillButton(stringResource(R.string.apply)) {
                    val c = pts.copyOfRange(0, 8)
                    val q = Quad(c, if (curved) pts.copyOfRange(8, 16) else null)
                    onApply(if (!curved && c.contentEquals(Quad.FULL.c)) null else q)
                }
            },
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            val img = photo
            if (img == null) CircularProgressIndicator(color = Color.White) else {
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
                                val candidates = if (curved) 0 until 8 else 0 until 4
                                active = candidates.minByOrNull { val q = screen(it); hypot(q.x - p.x, q.y - p.y) }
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
                    drawPath(outline, Accent.copy(alpha = 0.12f))
                    // White around the blue, as on the camera: seen on any paper or table.
                    drawPath(outline, Color.White, style = Stroke(5.dp.toPx(), join = StrokeJoin.Round))
                    drawPath(outline, Accent, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
                    for (i in 0 until 8) {
                        val p = screen(i)
                        val corner = i < 4
                        if (!corner && !curved) {
                            drawCircle(Color.White.copy(alpha = 0.5f), 4.dp.toPx(), p)
                            continue
                        }
                        val r = if (corner) 12.dp.toPx() else 7.dp.toPx()
                        drawCircle(Color.White.copy(alpha = 0.95f), r, p)
                        drawCircle(Accent, r, p, style = Stroke(3.dp.toPx()))
                    }
                    // Magnifier while dragging.
                    if (active >= 0) {
                        val p = screen(active)
                        val r = 52.dp.toPx()
                        val center = Offset(if (p.x > size.width / 2) r + 8.dp.toPx() else size.width - r - 8.dp.toPx(), r + 8.dp.toPx())
                        val zoom = 2.5f
                        val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }
                        clipPath(circle) {
                            drawRect(Color(0xFF3B3125), center - Offset(r, r), Size(2 * r, 2 * r))
                            drawImage(
                                img,
                                dstOffset = IntOffset((center.x - (p.x - ox) * zoom).toInt(), (center.y - (p.y - oy) * zoom).toInt()),
                                dstSize = IntSize((iw * zoom).toInt(), (ih * zoom).toInt()),
                            )
                            drawLine(Accent, Offset(center.x, center.y - r), Offset(center.x, center.y + r), 1.dp.toPx())
                            drawLine(Accent, Offset(center.x - r, center.y), Offset(center.x + r, center.y), 1.dp.toPx())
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
                listOf(R.string.corner_top_left, R.string.corner_top_right, R.string.corner_bottom_right, R.string.corner_bottom_left).forEachIndexed { i, id ->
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
        }
        Text(
            stringResource(if (curved) R.string.flatten_help else R.string.crop_help), style = txt(13, color = Faint),
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        )
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DarkButton(Icons.Outlined.AutoFixHigh, stringResource(R.string.auto), Modifier.weight(1f)) {
                val image = photo?.asAndroidBitmap()
                scope.launch {
                    val q = image?.let { withContext(Dispatchers.Default) { PageModel.detect(context, it) } }
                    if (q != null) setCorners(q) else Toast.makeText(context, R.string.no_page_found, Toast.LENGTH_SHORT).show()
                }
            }
            DarkButton(Icons.Outlined.Fullscreen, stringResource(R.string.full_page), Modifier.weight(1f)) { setCorners(Quad.FULL) }
            DarkButton(Icons.Outlined.Gesture, stringResource(R.string.flatten), Modifier.weight(1f)) {
                curved = !curved
                if (!curved) {
                    val n = pts.copyOf()
                    Quad(n.copyOfRange(0, 8)).straightMids().copyInto(n, 8)
                    pts = n
                }
            }
        }
    }
}
