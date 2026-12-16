package com.docscan.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docscan.app.R
import com.docscan.app.image.Quad
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Motion tokens (DESIGN.md, Astryx): how long things move and how they start and stop. */
internal object Motion {
    const val FAST = 175
    const val MEDIUM = 410
    const val SCAN = 730
    const val SLOW = 975
    val Move = CubicBezierEasing(0.24f, 1f, 0.4f, 1f)
    /** The scanning light: an even sweep that eases at both ends. */
    val Sweep = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)

    /** "Remove animations" is on in the phone's settings: nothing may travel across the screen. */
    fun reduced(context: Context): Boolean =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    /** Runs fades at their real length even when the phone has animations off: nothing travels in a fade. */
    object RealTime : MotionDurationScale { override val scaleFactor = 1f }
}

/** A phone held sideways: the result's controls stand beside the page, not under it, or no room is left for the page. */
@Composable
internal fun shortWindow(): Boolean = LocalConfiguration.current.run { screenHeightDp < 480 && screenWidthDp >= 560 }

/** Width of the controls beside the page in a [shortWindow]. */
internal val SidePanel = 340.dp

/** Where nothing may be put: the navigation bar and the camera cutout. */
internal val sideInsets: WindowInsets
    @Composable get() = WindowInsets.navigationBars.union(WindowInsets.displayCutout)

/** The page cut out of the photo: where it was ([quad], null = the whole photo) and how it looks before cleaning. */
internal interface CutPage {
    val quad: Quad?
    val photoAspect: Float
    val page: Bitmap
}

/** The finished page: [turns] quarter turns to bring it upright, [raw] the uncleaned page already turned. */
internal interface FinishedPage {
    val turns: Int
    val raw: Bitmap
    val shown: Bitmap
}

/**
 * One shot in front of the person (design/prototype/capture-flow.html): the photo freezes, a scanning
 * light runs down the page, the page lifts off the desk and turns flat, and the light passes again and
 * leaves the clean page behind it. The light keeps passing for as long as the work takes.
 *
 * Everything that moves is read while drawing only, so a frame never recomposes the screen.
 */
@Stable
internal class CaptureStage(private val still: Boolean) {
    /** What the camera showed when the shutter was pressed, filling the screen. */
    var frozen by mutableStateOf<Bitmap?>(null)
    /** The outline seen live, on the camera frame. */
    var live by mutableStateOf<Quad?>(null)
    var frameAspect = 0.75f

    private var quad by mutableStateOf<Quad?>(null)
    private var photoAspect = 0.75f
    private var raw by mutableStateOf<Bitmap?>(null)
    /** The page as it will be saved. */
    var page by mutableStateOf<Bitmap?>(null)
        private set
    private var next by mutableStateOf<Bitmap?>(null)
    var status by mutableStateOf<Int?>(null)
        private set
    /** The animation is over and the page is shown with its tools. */
    var settled by mutableStateOf(false)
        private set
    private var outlined by mutableStateOf(true)
    private var lit by mutableStateOf(false)

    private val flash = Animatable(0f)
    private val world = Animatable(1f)
    private val night = Animatable(1f)
    private val flat = Animatable(0f)
    private val light = Animatable(0f)
    private val reveal = Animatable(0f)
    private val angle = Animatable(0f)
    private val aspect = Animatable(0.7f)
    private val fly = Animatable(0f)
    private val mix = Animatable(0f)
    private val fade = Animatable(1f)
    private val fades: CoroutineContext = if (still) Motion.RealTime else EmptyCoroutineContext

    /** Plays the whole sequence. False when the photo could not be read. */
    suspend fun play(cut: Deferred<CutPage?>, done: Deferred<FinishedPage?>): Boolean = coroutineScope {
        launch(fades) { flash.snapTo(if (still) 0.2f else 0.85f); flash.animateTo(0f, tween(Motion.MEDIUM)) }
        delay(200)
        status = R.string.cap_reading
        pass(Motion.SCAN)
        while (!cut.isCompleted) pass(Motion.SLOW)
        val c = cut.await() ?: return@coroutineScope false

        // Without edges nothing is straightened, and with animations off it is over at once.
        if (c.quad != null && !still) status = R.string.cap_straightening
        quad = c.quad; photoAspect = c.photoAspect
        aspect.snapTo(c.page.width.toFloat() / c.page.height)
        raw = c.page
        outlined = false
        if (still) { flat.snapTo(1f); withContext(fades) { world.animateTo(0f, tween(Motion.FAST)) } }
        else coroutineScope {
            launch { world.animateTo(0f, tween(Motion.MEDIUM, easing = Motion.Move)) }
            launch { flat.animateTo(1f, tween(Motion.MEDIUM, easing = Motion.Move)) }
        }

        status = R.string.cap_cleaning
        while (!done.isCompleted) pass(Motion.SLOW)
        val d = done.await() ?: return@coroutineScope false
        if (d.turns % 4 != 0) {
            val t = if (d.turns % 4 == 3) -90f else 90f * (d.turns % 4)
            turnTo(t)
            angle.snapTo(0f)
            aspect.snapTo(d.raw.width.toFloat() / d.raw.height)
            raw = d.raw
        }
        page = d.shown
        val shape = d.shown.width.toFloat() / d.shown.height
        if (still) { aspect.snapTo(shape); reveal.snapTo(1f) }
        else coroutineScope {
            launch { aspect.animateTo(shape, tween(Motion.FAST)) }
            launch { pass(Motion.SCAN, revealing = true) }
        }
        reveal.snapTo(1f)
        raw = null
        status = null
        true
    }

    fun settle() { settled = true }

    /** One sweep of the light down the page. With animations removed the spinner stands in for it. */
    private suspend fun pass(ms: Int, revealing: Boolean = false) {
        if (still) { delay(60); return }
        light.snapTo(0f)
        lit = true
        coroutineScope {
            launch { light.animateTo(1f, tween(ms, easing = Motion.Sweep)) }
            if (revealing) launch { reveal.animateTo(1f, tween(ms, easing = Motion.Sweep)) }
        }
        lit = false
    }

    private suspend fun turnTo(degrees: Float) {
        if (still) angle.snapTo(degrees) else angle.animateTo(degrees, tween(Motion.MEDIUM, easing = Motion.Move))
    }

    /** Turns the shown page a quarter clockwise, then shows [turned] (the same page, already turned). */
    suspend fun turn(turned: Bitmap) {
        turnTo(90f)
        angle.snapTo(0f)
        aspect.snapTo(turned.width.toFloat() / turned.height)
        next = null // left over when a fade was cut short
        page = turned
    }

    /** Fades to the same page in another look, or cropped differently. */
    suspend fun show(other: Bitmap) {
        mix.snapTo(0f)
        next = other
        try {
            coroutineScope {
                launch { aspect.animateTo(other.width.toFloat() / other.height, tween(if (still) 0 else Motion.FAST)) }
                launch { mix.animateTo(1f, tween(Motion.FAST)) }
            }
            page = other
        } finally {
            if (next === other) next = null // also when another change cuts the fade short
        }
    }

    /** The page lands on the stack of captured pages while the camera comes back behind it. */
    suspend fun flyAway() {
        settled = false
        if (still) { withContext(fades) { fade.animateTo(0f, tween(Motion.FAST)) }; return }
        coroutineScope {
            launch { night.animateTo(0f, tween(Motion.MEDIUM)) }
            launch { fly.animateTo(1f, tween(Motion.MEDIUM, easing = Motion.Move)) }
        }
    }

    // ---- Drawing

    /** [area]: where the flat page may be, between the title and the tools. [stack]: where it flies to. */
    fun DrawScope.draw(area: Rect, stack: Rect?) {
        drawRect(Night, alpha = night.value * fade.value)
        if (world.value > 0f) frozen?.let { filling(it, world.value) }

        val target = flatCorners(area, aspect.value, angle.value)
        val from = corners(quad ?: Quad.FULL, photoAspect, size)
        var pts = FloatArray(8) { from[it] + (target[it] - from[it]) * flat.value }
        if (fly.value > 0f && stack != null) {
            val s = floatArrayOf(stack.left, stack.top, stack.right, stack.top, stack.right, stack.bottom, stack.left, stack.bottom)
            pts = FloatArray(8) { pts[it] + (s[it] - pts[it]) * fly.value }
        }
        val before = raw
        val after = page
        if (before != null || after != null) {
            // The page lifts a little while it leaves the desk.
            val lift = (4f + 16f * sin(flat.value * PI.toFloat())).dp.toPx() * flat.value * (1f - fly.value)
            // Only over the desk or the camera: on the dark ground behind the result it cannot be seen.
            if (lift > 0f && (world.value > 0f || night.value < 1f)) shadow(FloatArray(8) { pts[it] + if (it % 2 == 0) lift * 0.4f else lift }, fade.value)
        }
        // With animations off the page fades in where it belongs while the photo fades away.
        if (before != null && reveal.value < 1f) mapped(before, pts, fade.value * if (still) 1f - world.value else 1f)
        if (after != null) mapped(after, pts, fade.value, reveal.value)
        next?.let { mapped(it, pts, mix.value * fade.value) }

        val seen = live
        if (lit) {
            val on = when {
                before != null || after != null -> pts
                seen != null -> corners(seen, frameAspect, size)
                else -> floatArrayOf(0f, 0f, size.width, 0f, size.width, size.height, 0f, size.height)
            }
            beam(on)
        }
        if (outlined && seen != null && raw == null) lockedOutline(corners(seen, frameAspect, size))
        if (flash.value > 0f) drawRect(Color.White, alpha = flash.value)
    }

    private fun DrawScope.filling(b: Bitmap, alpha: Float) = drawIntoCanvas { c ->
        val k = max(size.width / b.width, size.height / b.height)
        val m = Matrix().apply { setScale(k, k); postTranslate((size.width - b.width * k) / 2, (size.height - b.height * k) / 2) }
        c.nativeCanvas.drawBitmap(b, m, paint(alpha))
    }

    /** A soft shadow: a few thin coats, each a little wider than the last. */
    private fun DrawScope.shadow(pts: FloatArray, alpha: Float) = drawIntoCanvas { c ->
        val path = outline(pts).asAndroidPath()
        val p = paint(0.08f * alpha).apply { style = Paint.Style.FILL_AND_STROKE; strokeJoin = Paint.Join.ROUND }
        for (coat in 0 until 6) { p.strokeWidth = coat * 3.dp.toPx(); c.nativeCanvas.drawPath(path, p) }
    }

    /** [b] drawn onto four corners; only its top [part] when the light has not passed the rest yet. */
    private fun DrawScope.mapped(b: Bitmap, pts: FloatArray, alpha: Float, part: Float = 1f) = drawIntoCanvas { c ->
        if (alpha <= 0f || part <= 0f || b.isRecycled) return@drawIntoCanvas
        val w = b.width.toFloat(); val h = b.height.toFloat()
        val m = Matrix()
        if (!m.setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, pts, 0, 4)) return@drawIntoCanvas
        val n = c.nativeCanvas
        n.save()
        n.concat(m)
        if (part < 1f) n.clipRect(0f, 0f, w, h * part)
        n.drawBitmap(b, 0f, 0f, paint(alpha))
        n.restore()
    }

    private fun paint(alpha: Float) =
        Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { this.alpha = (alpha * 255).toInt().coerceIn(0, 255) }

    /** The band of light, lying on the paper: drawn in the page's own space, so it follows the perspective. */
    private fun DrawScope.beam(pts: FloatArray) = drawIntoCanvas { c ->
        val side = 1000f
        val m = Matrix()
        if (!m.setPolyToPoly(floatArrayOf(0f, 0f, side, 0f, side, side, 0f, side), 0, pts, 0, 4)) return@drawIntoCanvas
        val edge = light.value * side * 1.07f
        val top = edge - side * 0.26f
        val p = Paint().apply {
            shader = LinearGradient(
                0f, top, 0f, edge,
                intArrayOf(0x005AA5FF, 0x665AA5FF, 0xD9D9EBFF.toInt(), 0xFFFFFFFF.toInt()), floatArrayOf(0f, 0.7f, 0.96f, 1f), Shader.TileMode.CLAMP,
            )
        }
        // The glow on the paper just ahead of the edge.
        val ahead = edge + side * 0.045f
        val glow = Paint().apply { shader = LinearGradient(0f, edge, 0f, ahead, 0xB09CCAFF.toInt(), 0x009CCAFF, Shader.TileMode.CLAMP) }
        val n = c.nativeCanvas
        n.save()
        n.concat(m)
        n.clipRect(0f, 0f, side, side)
        n.drawRect(0f, top, side, edge, p)
        n.drawRect(0f, edge, side, ahead, glow)
        n.restore()
    }

    private fun DrawScope.lockedOutline(pts: FloatArray) {
        val path = outline(pts)
        drawPath(path, OutlineBlue.copy(alpha = 0.05f))
        drawPath(path, Color.White, style = Stroke(6.dp.toPx(), join = StrokeJoin.Round))
        drawPath(path, OutlineBlue, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
        handles(pts)
    }

    companion object {
        fun outline(p: FloatArray) = Path().apply {
            moveTo(p[0], p[1]); lineTo(p[2], p[3]); lineTo(p[4], p[5]); lineTo(p[6], p[7]); close()
        }

        /** A quad on a picture of shape [aspect] that fills the screen (cut at the sides or top), in screen pixels. */
        fun corners(q: Quad, aspect: Float, size: Size): FloatArray {
            val dw: Float; val dh: Float
            if (size.width / size.height > aspect) { dw = size.width; dh = size.width / aspect } else { dh = size.height; dw = size.height * aspect }
            return FloatArray(8) { if (it % 2 == 0) (size.width - dw) / 2 + q.c[it] * dw else (size.height - dh) / 2 + q.c[it] * dh }
        }

        /** A page of shape [aspect] as large as it fits inside [area], turned by [degrees]: TL, TR, BR, BL of the page itself. */
        fun flatCorners(area: Rect, aspect: Float, degrees: Float): FloatArray {
            val r = degrees * PI / 180
            val c = cos(r).toFloat(); val s = sin(r).toFloat()
            val bw = abs(aspect * c) + abs(s); val bh = abs(aspect * s) + abs(c)
            val k = max(0f, min(area.width / bw, area.height / bh))
            val w = aspect * k / 2; val h = k / 2
            val cx = area.center.x; val cy = area.center.y
            val local = floatArrayOf(-w, -h, w, -h, w, h, -w, h)
            return FloatArray(8) {
                val x = local[it - it % 2]; val y = local[it - it % 2 + 1]
                if (it % 2 == 0) cx + x * c - y * s else cy + x * s + y * c
            }
        }
    }
}

/** The outline over the camera picture: brighter than the accent, so it reads on any desk (DESIGN.md page-outline). */
internal val OutlineBlue = Color(0xFF0171E3)

/** White corner handles with a blue ring. */
internal fun DrawScope.handles(pts: FloatArray) {
    for (i in 0 until 4) {
        val p = Offset(pts[i * 2], pts[i * 2 + 1])
        drawCircle(Color.White, 6.dp.toPx(), p)
        drawCircle(OutlineBlue, 6.dp.toPx(), p, style = Stroke(3.dp.toPx()))
    }
}

@Composable
internal fun StagePicture(stage: CaptureStage, area: Rect, stack: Rect?, modifier: Modifier) {
    val short = shortWindow()
    val insets = sideInsets
    Canvas(modifier) { with(stage) { draw(pageArea(area, short, insets), stack) } }
}

/** [area] with room for a title in large text, and beside the controls instead of above them in a [short] window. */
private fun DrawScope.pageArea(area: Rect, short: Boolean, insets: WindowInsets): Rect {
    // The title's two lines in the 1.6 em of Arabic, over the 72 dp [area] leaves for them.
    val top = area.top + max(0f, (16.sp.toPx() + 12.sp.toPx()) * 1.6f + 24.dp.toPx() - 72.dp.toPx())
    if (!short) return Rect(area.left, top, area.right, max(top + 1f, area.bottom))
    val gap = area.left
    val panel = SidePanel.toPx()
    val rtl = layoutDirection == LayoutDirection.Rtl
    return Rect(
        insets.getLeft(this, layoutDirection) + if (rtl) panel else gap, top,
        size.width - insets.getRight(this, layoutDirection) - if (rtl) gap else panel,
        max(top + 1f, size.height - insets.getBottom(this) - gap),
    )
}

/** What the app is doing to the page right now, read out as it changes. */
@Composable
internal fun StageStatus(text: Int, spinner: Boolean, modifier: Modifier) {
    Row(
        modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(50)).background(DarkTile).padding(horizontal = 20.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }.testTag("stage_status"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (spinner) Spinner(20.dp, 2.5.dp)
        Text(stringResource(text), style = txt(16, FontWeight.SemiBold, Color.White), textAlign = TextAlign.Center)
    }
}
