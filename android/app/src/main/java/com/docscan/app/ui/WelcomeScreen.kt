package com.docscan.app.ui

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.docscan.app.R
import com.docscan.app.image.SamplePage
import kotlinx.coroutines.launch
import kotlin.math.max

private class Slide(val title: Int, val body: Int)

private val slides = listOf(
    Slide(R.string.w1_title, R.string.w1_body), Slide(R.string.w2_title, R.string.w2_body),
    Slide(R.string.w3_title, R.string.w3_body), Slide(R.string.w4_title, R.string.w4_body),
)

/** Four slides, shown once: what the app does, that search reads inside pages, that pages stay here, and the camera. */
@Composable
fun WelcomeScreen(onSkip: () -> Unit, onCamera: () -> Unit, onSample: () -> Unit) {
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == slides.lastIndex
    Column(Modifier.fillMaxSize().background(Night).testTag("welcome")) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // Large text needs the room more than the picture does.
                    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                    val art = maxHeight * when { scale > 1.6f -> 0.34f; scale > 1.3f -> 0.5f; else -> 0.6f }
                    // Scrolls as a whole when large text or a phone held sideways leaves too little room.
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Box(Modifier.fillMaxWidth().height(art).clipToBounds().clearAndSetSemantics {}) { Art(i, active = pager.currentPage == i) }
                        Column(Modifier.widthIn(max = 560.dp).padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)) {
                            Text(
                                stringResource(slides[i].title),
                                style = txt(if (arabicUi) 30 else 36, FontWeight.Bold, Color.White).copy(lineHeight = if (arabicUi) 1.4.em else 1.15.em),
                                modifier = Modifier.semantics { heading() },
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(slides[i].body), style = txt(16, color = Color(0xFFC3CCD2)))
                        }
                    }
                }
            }
            Box(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 8.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
                    .clickable(role = Role.Button, onClick = onSkip).padding(horizontal = 4.dp).testTag("welcome_skip"),
                contentAlignment = Alignment.Center,
            ) {
                // Dark behind the word: on the last slide it lies over white paper.
                Text(
                    stringResource(if (last) R.string.not_now else R.string.skip), style = txt(14, FontWeight.SemiBold, Color.White),
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Night.copy(alpha = 0.72f)).padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)) {
            if (last) Box(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(RadiusContainer)).clickable(role = Role.Button, onClick = onSample)
                    .testTag("welcome_sample"),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.w_sample), style = txt(16, FontWeight.SemiBold, OnDark)) }
            if (last) Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (last) PrimaryButton(stringResource(R.string.w_start), Modifier.weight(1f).testTag("welcome_camera"), icon = Icons.Outlined.PhotoCamera, onClick = onCamera)
                else {
                    val step = stringResource(R.string.w_step, pager.currentPage + 1, slides.size)
                    Row(Modifier.weight(1f).padding(start = 8.dp).semantics { contentDescription = step }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (k in slides.indices) {
                            val wide by animateDpAsState(if (k == pager.currentPage) 28.dp else 8.dp, tween(Motion.FAST), label = "dot")
                            Box(Modifier.size(wide, 8.dp).clip(CircleShape).background(if (k == pager.currentPage) Color.White else Color(0xFF5A6870)))
                        }
                    }
                    PrimaryButton(stringResource(R.string.w_next), Modifier.widthIn(min = 152.dp).testTag("welcome_next"), end = Icons.AutoMirrored.Outlined.ArrowForward) {
                        scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(slides.lastIndex)) }
                    }
                }
            }
        }
    }
}

/** A page picture drawn at [left], [top], [width] wide. */
private fun DrawScope.sheet(b: ImageBitmap, left: Float, top: Float, width: Float) = drawImage(
    b, dstOffset = IntOffset(left.toInt(), top.toInt()), dstSize = IntSize(width.toInt(), (width * b.height / b.width).toInt()),
)

/** [b] filling the canvas, as the camera preview does. Returns where its left top corner and its scale are. */
private fun DrawScope.filling(b: ImageBitmap): Triple<Float, Float, Float> {
    val k = max(size.width / b.width, size.height / b.height)
    val x = (size.width - b.width * k) / 2; val y = (size.height - b.height * k) / 2
    drawImage(b, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize((b.width * k).toInt(), (b.height * k).toInt()))
    return Triple(x, y, k)
}

@Composable
private fun Art(slide: Int, active: Boolean) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    when (slide) {
        0 -> {
            val photo = remember(locale) { SamplePage.photo(context, 900, 1200).asImageBitmap() }
            val page = remember(locale) { SamplePage.page(context).asImageBitmap() }
            val at = remember { Animatable(if (Motion.reduced(context)) 0.5f else 0.94f) }
            LaunchedEffect(active) { if (active) at.animateTo(0.5f, tween(Motion.SLOW, delayMillis = 250, easing = Motion.Move)) }
            Canvas(Modifier.fillMaxSize()) {
                filling(photo)
                val x = size.width * at.value
                clipRect(left = x) {
                    drawRect(Night)
                    val w = size.height * 0.66f * page.width / page.height
                    sheet(page, (size.width - w) / 2, size.height * 0.24f, w)
                }
                val glow = 22.dp.toPx()
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, LiveEdge.copy(alpha = 0.55f), Color.Transparent), x - glow, x + glow), Offset(x - glow, 0f), Size(glow * 2, size.height))
                drawRect(LiveEdge, Offset(x - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), size.height))
            }
        }
        1 -> {
            val page = remember(locale) { SamplePage.page(context, marked = true).asImageBitmap() }
            Canvas(Modifier.fillMaxSize()) {
                val w = size.height * 0.84f * page.width / page.height
                sheet(page, (size.width - w) / 2, size.height * 0.36f, w)
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                Row(
                    Modifier.align(Alignment.TopCenter).padding(top = maxHeight * 0.225f, start = 24.dp, end = 24.dp).widthIn(max = 420.dp).fillMaxWidth()
                        .shadow(16.dp, RoundedCornerShape(RadiusContainer)).background(Card).heightIn(min = 56.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Outlined.Search, null, tint = Ink)
                    Text(remember(locale) { SamplePage.searched(context) }, style = txt(19, FontWeight.SemiBold))
                    Box(Modifier.size(2.dp, 24.dp).background(Accent))
                }
            }
        }
        2 -> {
            val pages = remember(locale) { SamplePage.Kind.entries.map { SamplePage.page(context, it).asImageBitmap() } }
            Canvas(Modifier.fillMaxSize()) {
                val h = size.height * 0.66f
                val w = h * pages[0].width / pages[0].height
                val x = (size.width - w) / 2; val y = size.height * 0.23f
                for ((k, turn, shift) in listOf(Triple(2, -13f, -0.26f), Triple(1, 11f, 0.28f), Triple(0, -2f, 0f))) rotate(turn) {
                    val left = x + shift * w
                    for (i in 1..4) drawRoundRect(Color(0x22000000), Offset(left - i * 3.dp.toPx(), y - i * 1.dp.toPx()), Size(w + i * 6.dp.toPx(), h + i * 5.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()))
                    sheet(pages[k], left, y, w)
                }
            }
            Box(Modifier.fillMaxSize().padding(bottom = 4.dp), contentAlignment = Alignment.BottomCenter) {
                Box(
                    Modifier.clip(RoundedCornerShape(32.dp)).background(Night).padding(8.dp).size(72.dp).clip(RoundedCornerShape(24.dp)).background(Card),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Lock, null, Modifier.size(28.dp), tint = Ink) }
            }
        }
        else -> {
            val photo = remember(locale) { SamplePage.photo(context, 900, 1200).asImageBitmap() }
            Canvas(Modifier.fillMaxSize()) {
                val (x, y, k) = filling(photo)
                val q = SamplePage.QUAD.c
                val pts = FloatArray(8) { if (it % 2 == 0) x + q[it] * photo.width * k else y + q[it] * photo.height * k }
                val path = CaptureStage.outline(pts)
                drawPath(path, Color.White.copy(alpha = 0.7f), style = Stroke(5.dp.toPx(), join = StrokeJoin.Round))
                drawPath(path, LiveEdge, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
                handles(pts, 10.dp.toPx())
            }
        }
    }
}
