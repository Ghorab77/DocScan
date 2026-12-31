package com.docscan.app.ui

import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import android.graphics.ColorMatrixColorFilter
import android.graphics.ColorMatrix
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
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
import com.docscan.app.R
import com.docscan.app.image.Quad
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.cancelAndJoin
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
    /** Where the camera picture is on the screen; null = all of it. */
    var card: Rect? = null
    /** The page before cleaning, shown over the result while the person compares. */
    var compare by mutableStateOf<Bitmap?>(null)

    /** The photo the edges were set on, lying where the editor showed it. */
    private var placed by mutableStateOf<Edges?>(null)

    private var quad by mutableStateOf<Quad?>(null)
    private var photoAspect = 0.75f
    private var raw by mutableStateOf<Bitmap?>(null)
    /** The page as it will be saved. */
    var page by mutableStateOf<Bitmap?>(null)
        private set
    private var next by mutableStateOf<Bitmap?>(null)
    var status by mutableStateOf<Int?>(null)
        private set
    /** Shown in place of [status] while it is set: the photo is still being taken. */
    var note by mutableStateOf<Int?>(null)
    /** The animation is over and the page is shown with its tools. */
    var settled by mutableStateOf(false)
        private set
    /** The result page seen closer. */
    val zoom = PageZoom()
    /** [page] in full detail ([sharpPage]), drawn only while looked at closer; and the page it was made for. */
    private var sharp by mutableStateOf<Bitmap?>(null)
    private var sharpOf: Bitmap? = null
    /** The full detail held for the page as it is now. */
    val detail: Bitmap? get() = sharp?.takeIf { sharpOf === page }

    /** [full] is [of] in full detail; dropped when the page has changed meanwhile. */
    fun sharpen(full: Bitmap, of: Bitmap) {
        if (of !== page) return
        sharpOf = of
        sharp = full
    }

    fun dropDetail() {
        sharp = null
        sharpOf = null
    }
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
    private val grey = Animatable(0f)
    private val fades: CoroutineContext = if (still) Motion.RealTime else EmptyCoroutineContext

    /**
     * The photo is taken: a flash, then the light passes for as long as [work] takes. [quick]: something else
     * takes the whole screen as soon as [work] is done (the edges editor), so after the first pass the light
     * stops there instead of finishing its sweep, which kept the editor waiting up to a second.
     */
    suspend fun read(work: Deferred<*>, text: Int, quick: Boolean = false) = coroutineScope {
        launch(fades) { flash.snapTo(if (still) 0.2f else 0.85f); flash.animateTo(0f, tween(Motion.MEDIUM)) }
        delay(200)
        status = text
        pass(Motion.SCAN)
        if (!quick) {
            while (!work.isCompleted) pass(Motion.SLOW)
        } else if (!work.isCompleted) {
            val sweeps = launch { while (true) pass(Motion.SLOW) }
            work.join()
            sweeps.cancelAndJoin()
        }
    }

    /** Plays the whole sequence, or the rest of it once the person has [set] the edges. False when the photo could not be read. */
    suspend fun play(cut: Deferred<CutPage?>, done: Deferred<FinishedPage?>, set: Edges? = null): Boolean = coroutineScope {
        if (set == null) read(cut, R.string.cap_reading)
        else {
            placed = set; frozen = null; live = null; outlined = false
            status = R.string.cap_reading
            while (!cut.isCompleted) pass(Motion.SCAN)
        }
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
        // The page waits in grey; the light then leaves the clean one behind it.
        if (still) grey.snapTo(1f) else grey.animateTo(1f, tween(Motion.FAST))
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
        placed = null
        status = null
        true
    }

    fun settle() { settled = true }

    /** The result as it was, with nothing to play: [shown] lies flat with its tools (the screen was built again). */
    suspend fun restore(shown: Bitmap) {
        outlined = false
        world.snapTo(0f)
        flat.snapTo(1f)
        aspect.snapTo(shown.width.toFloat() / shown.height)
        reveal.snapTo(1f)
        page = shown
        settled = true
    }

    /** One sweep of the light down the page. With animations removed the spinner stands in for it. */
    private suspend fun pass(ms: Int, revealing: Boolean = false) {
        if (still) { delay(60); return }
        light.snapTo(0f)
        lit = true
        try {
            coroutineScope {
                launch { light.animateTo(1f, tween(ms, easing = Motion.Sweep)) }
                if (revealing) launch { reveal.animateTo(1f, tween(ms, easing = Motion.Sweep)) }
            }
        } finally {
            // Also when a sweep is stopped halfway: no light is left lying on the page.
            lit = false
        }
    }

    private suspend fun turnTo(degrees: Float) {
        if (still) angle.snapTo(degrees) else angle.animateTo(degrees, tween(Motion.MEDIUM, easing = Motion.Move))
    }

    /** Turns the shown page a quarter clockwise, then shows [turned] (the same page, already turned). */
    suspend fun turn(turned: Bitmap) {
        zoom.reset()
        turnTo(90f)
        angle.snapTo(0f)
        aspect.snapTo(turned.width.toFloat() / turned.height)
        next = null // left over when a fade was cut short
        page = turned
    }

    /** Fades to the same page in another look, or cropped differently. */
    suspend fun show(other: Bitmap) {
        zoom.reset()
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
        zoom.reset()
        dropDetail()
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
        val desk = card ?: Rect(Offset.Zero, size)
        val shot = placed
        if (world.value > 0f) {
            frozen?.let { filling(it, desk, world.value) }
            shot?.let { mapped(it.photo, box(it.place), world.value) }
        }

        val target = flatCorners(area, aspect.value, angle.value)
        val from = if (shot != null) within(shot.view, shot.place) else cornersOn(quad ?: Quad.FULL, photoAspect, desk)
        var pts = FloatArray(8) { from[it] + (target[it] - from[it]) * flat.value }
        if (fly.value > 0f && stack != null) {
            val s = box(stack)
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
        // Closer only as a finished page; it then stays inside its own room, clear of the title and the buttons.
        zoom.area = area
        zoom.half = Size(
            (maxOf(pts[0], pts[2], pts[4], pts[6]) - minOf(pts[0], pts[2], pts[4], pts[6])) / 2,
            (maxOf(pts[1], pts[3], pts[5], pts[7]) - minOf(pts[1], pts[3], pts[5], pts[7])) / 2,
        )
        pts = zoom.seen(pts)
        val room = if (zoom.scale > 1f) area else Rect(Offset.Zero, size)
        // With animations off the page fades in where it belongs while the photo fades away.
        if (before != null && reveal.value < 1f) mapped(before, pts, fade.value * if (still) 1f - world.value else 1f, dark = grey.value)
        clipRect(room.left, room.top, room.right, room.bottom) {
            // At 1x the preview reads better: a much larger picture shimmers when drawn small.
            if (after != null) mapped(detail?.takeIf { zoom.scale > 1.2f && reveal.value >= 1f } ?: after, pts, fade.value, reveal.value)
            next?.let { mapped(it, pts, mix.value * fade.value) }
            compare?.let { mapped(it, pts, fade.value) }
        }

        val seen = live
        if (lit) {
            val on = when {
                before != null || after != null -> pts
                shot != null -> within(shot.view, shot.place)
                seen != null -> cornersOn(seen, frameAspect, desk)
                else -> box(desk)
            }
            beam(on)
        }
        if (outlined && seen != null && raw == null) lockedOutline(cornersOn(seen, frameAspect, desk))
        if (flash.value > 0f) drawRoundRect(Color.White, desk.topLeft, desk.size, corner(), alpha = flash.value)
    }

    private fun DrawScope.corner() = if (card == null) CornerRadius.Zero else CornerRadius(PREVIEW_RADIUS.dp.toPx())

    private fun DrawScope.filling(b: Bitmap, desk: Rect, alpha: Float) = drawIntoCanvas { c ->
        val k = max(desk.width / b.width, desk.height / b.height)
        val m = Matrix().apply { setScale(k, k); postTranslate(desk.center.x - b.width * k / 2, desk.center.y - b.height * k / 2) }
        val n = c.nativeCanvas
        n.save()
        n.clipPath(Path().apply { addRoundRect(RoundRect(desk, corner())) }.asAndroidPath())
        n.drawBitmap(b, m, paint(alpha))
        n.restore()
    }

    /** A soft shadow: a few thin coats, each a little wider than the last. */
    private fun DrawScope.shadow(pts: FloatArray, alpha: Float) = drawIntoCanvas { c ->
        val path = outline(pts).asAndroidPath()
        val p = paint(0.08f * alpha).apply { style = Paint.Style.FILL_AND_STROKE; strokeJoin = Paint.Join.ROUND }
        for (coat in 0 until 6) { p.strokeWidth = coat * 3.dp.toPx(); c.nativeCanvas.drawPath(path, p) }
    }

    /** [b] drawn onto four corners; only its top [part] when the light has not passed the rest yet. */
    private fun DrawScope.mapped(b: Bitmap, pts: FloatArray, alpha: Float, part: Float = 1f, dark: Float = 0f) = drawIntoCanvas { c ->
        if (alpha <= 0f || part <= 0f || b.isRecycled) return@drawIntoCanvas
        val w = b.width.toFloat(); val h = b.height.toFloat()
        val m = Matrix()
        if (!m.setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, pts, 0, 4)) return@drawIntoCanvas
        val n = c.nativeCanvas
        n.save()
        n.concat(m)
        if (part < 1f) n.clipRect(0f, 0f, w, h * part)
        n.drawBitmap(b, 0f, 0f, paint(alpha).apply {
            if (dark > 0f) colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
                setSaturation(1f - dark)
                val k = 1f - 0.45f * dark
                postConcat(ColorMatrix().apply { setScale(k, k, k, 1f) })
            })
        })
        n.restore()
    }

    private fun paint(alpha: Float) =
        Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { this.alpha = (alpha * 255).toInt().coerceIn(0, 255) }

    /** A thin line of light with a glow around it, lying on the paper: drawn in the page's own space, so it follows the perspective. */
    private fun DrawScope.beam(pts: FloatArray) = drawIntoCanvas { c ->
        val side = 1000f
        val m = Matrix()
        if (!m.setPolyToPoly(floatArrayOf(0f, 0f, side, 0f, side, side, 0f, side), 0, pts, 0, 4)) return@drawIntoCanvas
        val tall = max(1f, max(abs(pts[7] - pts[1]), abs(pts[5] - pts[3])))
        val edge = light.value * side
        val line = 1.5.dp.toPx() * side / tall
        val glow = min(120f, 44.dp.toPx() * side / tall)
        fun band(from: Float, to: Float, a: Int, b: Int) = Paint().apply { shader = LinearGradient(0f, from, 0f, to, a, b, Shader.TileMode.CLAMP) }
        val strong = 0x8C4C9BFF.toInt(); val none = 0x004C9BFF
        val n = c.nativeCanvas
        n.save()
        n.concat(m)
        n.clipRect(0f, 0f, side, side)
        n.drawRect(0f, edge - glow, side, edge, band(edge - glow, edge, none, strong))
        n.drawRect(0f, edge, side, edge + glow * 0.5f, band(edge, edge + glow * 0.5f, strong, none))
        n.drawRect(0f, edge - line, side, edge + line, Paint().apply { color = 0xFF4C9BFF.toInt() })
        n.drawRect(0f, edge - line * 0.35f, side, edge + line * 0.35f, Paint().apply { color = 0xFFEAF3FF.toInt() })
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
        /** Round corners of the camera picture. */
        const val PREVIEW_RADIUS = 24

        private fun box(r: Rect) = floatArrayOf(r.left, r.top, r.right, r.top, r.right, r.bottom, r.left, r.bottom)

        /** A quad on a picture shown whole in [place]. */
        fun within(q: Quad, place: Rect) = FloatArray(8) { if (it % 2 == 0) place.left + q.c[it] * place.width else place.top + q.c[it] * place.height }

        /** [corners], for a picture that fills [card] instead of the screen. */
        fun cornersOn(q: Quad, aspect: Float, card: Rect): FloatArray {
            val p = corners(q, aspect, card.size)
            return FloatArray(8) { p[it] + if (it % 2 == 0) card.left else card.top }
        }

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
internal val OutlineBlue = LiveEdge

/** White corner handles with a blue ring. */
internal fun DrawScope.handles(pts: FloatArray, radius: Float = 6.dp.toPx()) {
    for (i in 0 until 4) {
        val p = Offset(pts[i * 2], pts[i * 2 + 1])
        drawCircle(Color.White, radius, p)
        drawCircle(OutlineBlue, radius, p, style = Stroke(3.dp.toPx()))
    }
}

@Composable
internal fun StagePicture(stage: CaptureStage, area: Rect, stack: Rect?, modifier: Modifier) {
    val short = shortWindow()
    val insets = sideInsets
    Canvas(
        modifier
            // To check the quality: two fingers look closer and move about, a double tap goes closer or back.
            .pointerInput(stage) { detectTransformGestures { at, pan, by, _ -> if (stage.settled) stage.zoom.transform(at, pan, by) } }
            .pointerInput(stage) { detectTapGestures(onDoubleTap = { if (stage.settled) stage.zoom.toggle(it) }) },
    ) { with(stage) { draw(pageArea(area, short, insets), stack) } }
}

/** [area], beside the controls instead of under them in a [short] window. The caller leaves room for the title. */
private fun DrawScope.pageArea(area: Rect, short: Boolean, insets: WindowInsets): Rect {
    val top = area.top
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
