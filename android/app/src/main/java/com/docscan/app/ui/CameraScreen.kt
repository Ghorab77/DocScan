package com.docscan.app.ui

import com.docscan.app.image.SamplePage
import com.docscan.app.camera.AutoShutter
import com.docscan.app.camera.CameraFallback
import com.docscan.app.camera.DetailSwitch
import com.docscan.app.camera.FullSensor
import com.docscan.app.camera.PhotoSize
import com.docscan.app.camera.PhotoSizes
import androidx.compose.material.icons.outlined.Hd
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.PersistableBundle
import android.os.SystemClock
import android.util.Size
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.docscan.app.R
import com.docscan.app.data.KeptScan
import com.docscan.app.data.NewPage
import com.docscan.app.data.ScanFilter
import com.docscan.app.data.Tags
import com.docscan.app.image.Cleanup
import com.docscan.app.image.Composer
import com.docscan.app.image.Geometry
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.PageModel
import com.docscan.app.image.PageSearch
import com.docscan.app.image.Quad
import com.docscan.app.image.Sharpness
import com.docscan.app.image.Unwarp
import com.docscan.app.ocr.OcrEngine
import com.docscan.app.ocr.OcrTimes
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.io.File
import java.text.NumberFormat
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class ScanMode(val label: Int, val help: Int, val icon: ImageVector) {
    TEXT(R.string.mode_text, R.string.help_text, Icons.AutoMirrored.Outlined.Notes),
    ID(R.string.mode_id, R.string.help_id, Icons.Outlined.Badge),
    DOCUMENT(R.string.mode_single, R.string.help_document, Icons.Outlined.Description),
    BATCH(R.string.mode_batch, R.string.help_batch, Icons.Outlined.FileCopy),
    BOOK(R.string.mode_book, R.string.help_book, Icons.AutoMirrored.Outlined.MenuBook),
    LONG(R.string.mode_long, R.string.help_long, Icons.Outlined.Receipt),
    QR(R.string.mode_qr, R.string.help_qr, Icons.Outlined.QrCodeScanner),
}

private class Frame(val luma: IntArray, val w: Int, val h: Int)

/**
 * A finished shot waiting for the person. [clean]: the page straightened, cleaned and upright, before
 * any look. [quad] and [turns]: where the page is on the photo and how it was turned.
 */
internal class Review(
    val pages: List<NewPage>,
    val clean: Bitmap,
    /** The page before cleaning, to compare with. */
    val raw: Bitmap,
    val quad: Quad?,
    val turns: Int,
    val look: ScanFilter,
    val blurry: Boolean,
    val mode: ScanMode,
    /** The person set the corners themselves, the whole photo included: no warning about edges then. */
    val placed: Boolean = false,
) {
    fun with(
        pages: List<NewPage> = this.pages, clean: Bitmap = this.clean, raw: Bitmap = this.raw, quad: Quad? = this.quad,
        turns: Int = this.turns, look: ScanFilter = this.look,
        placed: Boolean = this.placed,
    ) = Review(pages, clean, raw, quad, turns, look, blurry, mode, placed)
}

/**
 * Everything kept on one visit to the camera ([screen]). The view model holds it, so a screen built again
 * (dark mode switched, the app locked and unlocked) still has the pages.
 */
internal class CameraScan(val screen: Screen) {
    val pages = mutableStateListOf<NewPage>()
    val idShots = mutableStateListOf<Bitmap>()
    val longShots = mutableStateListOf<Bitmap>()
    /** The modes of the kept shots: a shot taken again must leave no tag behind. */
    val usedModes = mutableStateListOf<ScanMode>()
    var lastThumb by mutableStateOf<ImageBitmap?>(null)
    /** The page on the result screen, not kept yet. */
    var review by mutableStateOf<Review?>(null)
    /** The shot whose edges are being set. Kept as it is when the screen is built again meanwhile. */
    var unset by mutableStateOf<NewPage?>(null)
    /** The phone's own camera app is open for a shot in this mode, and its photo has [arrived]. */
    var awaiting: ScanMode? = null
    var arrived by mutableStateOf(false)
    /** The new document's name, when the person gave it one. */
    var name by mutableStateOf<String?>(null)
    /** The made-up page was scanned already. */
    var sampled = false
    /** The scan mode in use. */
    var mode by mutableStateOf((screen as? Screen.Camera)?.mode ?: ScanMode.DOCUMENT)
    /** What was decided for the shot under way when the shutter was pressed. */
    var plan: ShotPlan? = null
    /** The captured shot looked at again, its number in [items]; [review] is that shot then, still in its list. */
    var viewing by mutableStateOf<Int?>(null)
    /** Where the shot being taken again goes. */
    var slot: Slot? = null
    /** The shots were looked at since the last new one: nothing is saved by itself for that. */
    var looked = false
    /** What auto-capture remembers, among it the page shot last. */
    var shutter: AutoShutter? = null
    /** The look picked on one page is used for the next ones too. */
    var chosenLook by mutableStateOf<ScanFilter?>(null)
    /** The pages are on their way into the open document, or to their text. */
    var finishing by mutableStateOf(false)

    /** Puts the page of the result screen with the kept ones. */
    fun keepReview() {
        val r = review ?: return
        review = null
        // Looked at again: it is in its list already.
        if (viewing != null) { viewing = null; return }
        put(pages, Held.PAGES, r.pages)
        used(r.mode)
        shutter?.shotKept()
    }

    fun items() = capturedItems(pages.map { it.photo }, idShots.size, longShots.size)

    /** A new shot joins its list, at the place kept for it when it was taken again. */
    fun <T> put(list: MutableList<T>, kind: Held, added: List<T>) {
        val next = inPlace(list.toList(), added, slot, kind)
        list.clear()
        list.addAll(next)
        if (slot?.kind == kind) slot = null
        looked = false
    }

    /** The pages not in [pages] yet: waiting for their edges, or on the result screen. */
    private fun waiting() = unset?.let { listOf(it) } ?: review?.takeIf { viewing == null }?.pages.orEmpty()

    /** Every finished page, in order. */
    fun allSoFar() = inPlace(pages.toList(), waiting(), slot, Held.PAGES)

    /** The shot on screen was changed (look, turn, corners). One looked at again changes in its list at once. */
    fun revise(r: Review) {
        review = r
        val item = viewing?.let { items().getOrNull(it) } ?: return
        if (item.kind == Held.PAGES) r.pages.forEachIndexed { k, p -> pages[item.from + k] = p }
    }

    fun used(mode: ScanMode) { if (mode !in usedModes) usedModes += mode }
}

/**
 * What one shot leads to, settled when the shutter is pressed: a later tap on Auto or a mode is for the
 * next one. [edges]: the person checks the edges first. [result]: the page then waits on the result screen,
 * else it lands on the stack by itself after [landMs].
 */
internal data class ShotPlan(val mode: ScanMode, val edges: Boolean, val result: Boolean, val landMs: Long)

/**
 * A Single or Text page: the person checks the edges, then sees the result, also when auto-capture pressed
 * the shutter. A Batch page waits on the result. A Book spread waits there only when taken by hand. The
 * sides of an ID card or long page go on by themselves.
 */
internal fun planShot(mode: ScanMode, autoOn: Boolean, sample: Boolean): ShotPlan {
    val edges = sample || mode == ScanMode.DOCUMENT || mode == ScanMode.TEXT
    val result = edges || mode == ScanMode.BATCH || !autoOn && mode == ScanMode.BOOK
    return ShotPlan(mode, edges, result, if (autoOn) 650L else 250L)
}

/** The page cut out of the photo [file], the camera's own file. The photo itself is not held: it can be 50 MB. */
private class Cut(
    val file: File, override val photoAspect: Float, override val quad: Quad?, override val page: Bitmap, val blurry: Boolean,
    /** Quarter turns the person gave it in the edges editor ([page] is turned already); null when the app found the edges alone. */
    val handTurns: Int? = null,
) : CutPage

/** The photo with the edges the app found, for the person to check. [view]: the photo at the editor's size, made beforehand. */
private class Found(val file: File, val photo: Bitmap, val quad: Quad?, val view: Bitmap? = null)

/** Longest side of the photo in the edges editor. */
private const val EDITOR_SIDE = 1600

/** One step of a shot and how long it took, for the device tests' logs ("Edges editor waits" in the build). */
private fun shotStep(step: String, since: Long, more: String = "") =
    android.util.Log.i("DocScan", "shot: $step ${SystemClock.uptimeMillis() - since} ms$more")

/** As [shotStep], for a time measured elsewhere. */
private fun shotTime(step: String, ms: Long) = android.util.Log.i("DocScan", "shot: $step $ms ms")

/** The finished page. [review] for pages, [single] for one side of an ID card or one shot of a long page. */
private class Finished(
    override val turns: Int, override val raw: Bitmap, override val shown: Bitmap, val review: Review?, val single: Bitmap?, val thumb: Bitmap,
) : FinishedPage

/** Pictures worked on for the screen: sharp on any phone, quick to clean. The saved page is made from the full photo. */
private const val VIEW_SIDE = 2000
private const val VIEW_PHOTO_SIDE = 2400
/** Long page mode joins its shots at this width (Composer.stitch), so nothing wider is kept in memory. */
private const val LONG_WIDTH = 1240
/** Longer than any phone needs to take a photo. */
private const val PHOTO_WAIT_MS = 35_000L
/** The photo is taken after this long even when the camera is still looking for its focus. */
private const val REFOCUS_MS = 1_000L
/** The choice of the phone's own camera app, kept in place of a photo size. */
internal const val PHONE_CAMERA = "phone"
/** Behind the controls on the camera picture: white text stays readable (7:1) even over white paper. */
private val CameraPill = Color(0xA6000000)

/** What the live analyser remembers about focus and exposure (main thread only). */
private class AutoWatch {
    var focusQuad: Quad? = null
    var focusTime = 0L
    var focusHoldUntil = 0L
    /** Where the person tapped to focus, for as long as it holds. */
    var tapped: Offset? = null
    /** The latest focus run: its number, when it began, and whether it is over. */
    var focusRun = 0
    var focusStarted = 0L
    var focusDone = true
    /** The last page difference written to the log. */
    var logged = -1.0

    /** Auto-capture waits for the focus, but no longer than the shutter does. */
    fun focused(now: Long) = focusDone || now - focusStarted >= REFOCUS_MS

    companion object {
        /** Outline settled enough to aim focus at it. */
        const val FOCUS_STABLE = 3
        /** Re-aim focus when a corner moved more than this (share of the frame), at most once per [FOCUS_GAP_MS]. */
        const val FOCUS_MOVE = 0.10f
        const val FOCUS_GAP_MS = 1000L
        /** A tap on the preview keeps its focus point this long before the page takes over again. */
        const val TAP_HOLD_MS = 3000L
    }
}

/** Small upright grey frame from the camera's Y plane (about 240 px on the long side). */
private fun smallUprightLuma(proxy: ImageProxy): Frame {
    val plane = proxy.planes[0]
    val buf = plane.buffer
    val rs = plane.rowStride; val ps = plane.pixelStride
    val step = max(1, max(proxy.width, proxy.height) / 240)
    val sw = proxy.width / step; val sh = proxy.height / step
    val src = IntArray(sw * sh)
    for (y in 0 until sh) for (x in 0 until sw) src[y * sw + x] = buf.get(y * step * rs + x * step * ps).toInt() and 0xFF
    return when (proxy.imageInfo.rotationDegrees) {
        90 -> Frame(IntArray(sw * sh) { i -> val xd = i % sh; val yd = i / sh; src[(sh - 1 - xd) * sw + yd] }, sh, sw)
        180 -> Frame(IntArray(sw * sh) { i -> val xd = i % sw; val yd = i / sw; src[(sh - 1 - yd) * sw + (sw - 1 - xd)] }, sw, sh)
        270 -> Frame(IntArray(sw * sh) { i -> val xd = i % sh; val yd = i / sh; src[xd * sw + (sw - 1 - yd)] }, sh, sw)
        else -> Frame(src, sw, sh)
    }
}

/** The camera frame as an upright picture, for the page corner model. */
private fun uprightBitmap(proxy: ImageProxy): Bitmap {
    val raw = proxy.toBitmap()
    val turn = proxy.imageInfo.rotationDegrees
    if (turn == 0) return raw
    val out = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, android.graphics.Matrix().apply { postRotate(turn.toFloat()) }, true)
    if (out !== raw) raw.recycle()
    return out
}

private fun maxDelta(a: Quad, b: Quad): Float = PageSearch.drift(a, b)


@OptIn(ExperimentalGetImage::class, ExperimentalCamera2Interop::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CameraScreen(screen: Screen.Camera, vm: AppViewModel, onPhotos: () -> Unit) {
    val docId = screen.docId
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val locale = LocalConfiguration.current.locales[0]
    val repo = vm.repo

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted && !screen.sample) askPermission.launch(Manifest.permission.CAMERA) }
    // Allowed in the phone's settings meanwhile.
    LifecycleResumeEffect(Unit) {
        if (!granted) granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose { }
    }
    // Load the page corner model while the camera starts, so the first shot does not wait for it.
    // The reader too: it tells which way up the page is, and takes a moment to load.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            PageModel.get(context)
            if (repo.settings.autoRotate) runCatching { OcrEngine.get(context) }
        }
    }

    val scan = remember {
        val old = vm.scan?.takeIf { it.screen === vm.screen }
        old ?: CameraScan(vm.screen).also { vm.scan = it }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (vm.screen !== scan.screen && vm.scan === scan) { vm.scan = null; KeptScan.clear(repo.captureDir()) }
        }
    }
    // Noted on the phone after every change, so the pages are offered back when Android ends the app.
    LaunchedEffect(scan) {
        snapshotFlow {
            val r = scan.review
            KeptScan(
                docId, (scan.usedModes + listOfNotNull(r?.mode?.takeIf { scan.viewing == null })).distinct().map { it.name },
                scan.allSoFar(), scan.mode.name,
            )
        }.collect { kept -> withContext(Dispatchers.IO) { runCatching { KeptScan.write(repo.captureDir(), kept) } } }
    }

    var mode by scan::mode
    var auto by remember { mutableStateOf(repo.settings.autoCapture) }
    // The photo size, the HD button: the largest one the phone has unless the person picked another.
    var photoKey by remember { mutableStateOf(repo.settings.photoSize?.takeIf { it != PHONE_CAMERA }) }
    /** The phone's own camera app, as last chosen: kept in the settings, apart from the size. */
    var phoneChosen by remember { mutableStateOf(repo.settings.phoneCamera) }
    /** The phone's own camera app takes the photos. The sample needs no camera at all. */
    fun phoneCamera() = phoneChosen && !screen.sample
    /** Another app's shutter cannot be pressed from here. */
    fun autoOn() = auto && !phoneCamera()
    var torch by remember { mutableStateOf(false) }
    var quad by remember { mutableStateOf<Quad?>(null) }
    var frameAspect by remember { mutableStateOf(0.75f) }
    // A page whose edges were being set when the screen was built again: they are shown again.
    val reopen = remember { scan.unset }
    var capturing by remember { mutableStateOf(reopen != null) }
    var finishing by scan::finishing
    // The shot on screen: its animation, then its result (CaptureStage, CaptureResult).
    val still = remember { Motion.reduced(context) }
    // A result that was open when the screen was built again opens again.
    var stage by remember { mutableStateOf(scan.review?.let { CaptureStage(still) }) }
    var shotJob by remember { mutableStateOf<Job?>(null) }
    var lookJob by remember { mutableStateOf<Job?>(null) }
    var cropping by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    /** The shot waiting for its edges, and where the answer goes: null = take it again. */
    var setting by remember { mutableStateOf<Pair<Found, CompletableDeferred<Edges?>>?>(null) }
    var naming by remember { mutableStateOf(false) }
    var askDrop by remember { mutableStateOf(false) }
    var allModes by remember { mutableStateOf(false) }
    var askDiscard by remember { mutableStateOf(false) }
    var card by remember { mutableStateOf<Rect?>(null) }
    val autoName = remember { repo.defaultTitle() }
    var chosenLook by scan::chosenLook
    var stackPlace by remember { mutableStateOf<Rect?>(null) }
    var panelHeight by remember { mutableIntStateOf(0) }
    var topHeight by remember { mutableIntStateOf(0) }
    var added by remember { mutableIntStateOf(0) }
    var addedShown by remember { mutableStateOf(false) }
    val view = LocalView.current
    var qrValue by remember { mutableStateOf<String?>(null) }
    val pages = scan.pages
    val idShots = scan.idShots
    val longShots = scan.longShots
    val usedModes = scan.usedModes
    var lastThumb by scan::lastThumb
    var review by scan::review
    val shots = pages.size + idShots.size + longShots.size
    /** Pages the save makes: an ID card's two sides share one, long-page shots are joined. */
    val total = pages.size + (if (scan.viewing == null) review?.pages?.size ?: 0 else 0) + (idShots.size + 1) / 2 + (if (longShots.isEmpty()) 0 else 1)
    // Capture quality (design 4.3, 4.4): steadiness meter, focus ring, book page-turn hint.
    val waitSharp = remember { repo.settings.waitForSharp }
    val bookTurn = remember { repo.settings.bookAutoTurn }
    val watch = remember { AutoWatch() }
    val shutter = remember { scan.shutter ?: AutoShutter(waitSharp, bookTurn).also { scan.shutter = it } }
    var steady by remember { mutableIntStateOf(0) }
    /** The page in view was shot already. */
    var nextPage by remember { mutableStateOf(false) }
    var bookWaiting by remember { mutableStateOf(false) }
    var focusRing by remember { mutableStateOf<Offset?>(null) }
    var focusTick by remember { mutableIntStateOf(0) }

    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val ratio = remember { ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build() }
    var photoSizes by remember { mutableStateOf(PhotoSizes.of(context).filter { !it.full || repo.settings.fullSensorFails < 2 }) }
    val photoSize = photoSizes.firstOrNull { it.key == photoKey } ?: photoSizes.firstOrNull()
    var sizesShown by remember { mutableStateOf(false) }
    /** The camera would not start with the chosen size: about 12 megapixels, which every phone manages. */
    var plain by remember { mutableStateOf(false) }
    // Also used next to the full sensor, for the modes that join or shrink their photos.
    val usual = (if (photoSize?.full == true) photoSizes.firstOrNull { !it.full } else photoSize)?.takeIf { !plain }
    /** The camera failed with the maker's detail settings on: the usual photo without them, until the screen closes. */
    var noSwitches by remember { mutableStateOf(false) }
    // Only photos made of single pixels: turned on for a joined one, it would cost light for nothing.
    val switches = remember(usual, noSwitches) {
        if (noSwitches || usual == null || usual.pixels < DetailSwitch.FROM) emptyList() else DetailSwitch.of(context)
    }
    val imageCapture = remember(usual, switches) {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setJpegQuality(95)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setAllowedResolutionMode(if (usual == null) ResolutionSelector.PREFER_CAPTURE_RATE_OVER_HIGHER_RESOLUTION else ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
                    .setResolutionStrategy(ResolutionStrategy(usual?.let { Size(it.width, it.height) } ?: Size(4160, 3120), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                    // The picked size goes first. CameraX counts some 4:3 sizes (4624 x 3472) as another shape
                    // and would take a smaller photo in their place.
                    .apply { usual?.let { picked -> setResolutionFilter { sizes, _ -> sizes.sortedByDescending { it.width == picked.width && it.height == picked.height } } } }
                    .build()
            )
            .also { b -> switches.forEach { (key, on) -> runCatching { Camera2Interop.Extender(b).setCaptureRequestOption(key, on) } } }
            .build()
    }
    val analysis = remember {
        ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                    .build()
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
    }
    var camera by remember { mutableStateOf<Camera?>(null) }
    /** One more each time the camera has to be started again. */
    var starts by remember { mutableIntStateOf(0) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    // Made the first time QR mode reads a frame: no other mode needs it.
    val barcodes = remember { lazy { BarcodeScanning.getClient() } }
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }

    // ---- Capture and processing

    /** Is the page soft? Never fails the shot: false when the check cannot be made. */
    fun blurCheck(photo: Bitmap, q: Quad?, step: String = "blur"): Boolean {
        val t = SystemClock.uptimeMillis()
        return runCatching { Sharpness.isBlurry(photo, q) }.getOrDefault(false).also { shotStep(step, t) }
    }

    /** Finds the page on the photo and cuts it out. Quick, so the straightened page shows early. */
    suspend fun cutOut(file: File, liveQuad: Quad?, shotMode: ScanMode): Cut? = coroutineScope {
        val settings = repo.settings
        val side = when (shotMode) {
            ScanMode.DOCUMENT, ScanMode.BATCH, ScanMode.TEXT -> VIEW_PHOTO_SIDE
            // The cut-out page itself is what gets saved. Cards and long pages keep several at once in memory.
            ScanMode.BOOK -> min(4096, ImageProcessor.fullSide)
            else -> min(2600, ImageProcessor.fullSide)
        }
        var t = SystemClock.uptimeMillis()
        val photo = ImageProcessor.decodeUpright(context, Uri.fromFile(file), side) ?: return@coroutineScope null
        shotStep("decode", t, " (${photo.width} x ${photo.height})")
        // The page outline only with Auto-crop on, like imported photos: the corner model first
        // (when sure), else the live outline. Off: the whole photo is the page.
        t = SystemClock.uptimeMillis()
        val q = if (settings.autoCrop) PageModel.detect(context, photo, liveQuad) else null
        if (settings.autoCrop) shotStep("edges", t, ", ${PageSearch.lastLooks} looks")
        t = SystemClock.uptimeMillis()
        // The blur check only reads the photo: it runs while the page is cut out of it.
        val soft = async(Dispatchers.Default) { blurCheck(photo, q) }
        val page = when (shotMode) {
            ScanMode.DOCUMENT, ScanMode.BATCH, ScanMode.TEXT -> ImageProcessor.capSize(Geometry.warp(photo, q, VIEW_SIDE), VIEW_SIDE)
            else -> Geometry.warp(photo, q)
        }
        shotStep("warp", t)
        val blurry = soft.await()
        shotStep("cut", t)
        val aspect = photo.width.toFloat() / photo.height
        // Only once the blur check is done with it.
        if (page !== photo) photo.recycle()
        Cut(file, aspect, q, page, blurry)
    }

    /**
     * Finds the page for the person to check, or the whole photo. The editor's smaller copy of the photo is
     * made meanwhile, so the photo is there as soon as the editor opens.
     */
    suspend fun findPage(file: File, liveQuad: Quad?): Found? = coroutineScope {
        var t = SystemClock.uptimeMillis()
        val photo = ImageProcessor.decodeFile(file, VIEW_PHOTO_SIDE) ?: return@coroutineScope null
        shotStep("decode", t, " (${photo.width} x ${photo.height})")
        // Not needed for the edges: a failure here only means the editor makes its copy itself, as before.
        val view = async(Dispatchers.Default) { runCatching { ImageProcessor.capSize(photo, EDITOR_SIDE) }.getOrNull() }
        t = SystemClock.uptimeMillis()
        val quad = when {
            repo.settings.autoCrop -> PageModel.detect(context, photo, liveQuad).also { shotStep("edges", t, ", ${PageSearch.lastLooks} looks") }
            // The sample shows what the scanner does, also with Auto-crop off.
            screen.sample -> liveQuad
            else -> null
        }
        Found(file, photo, quad, view.await())
    }

    /**
     * Cuts the page out along the edges the person set: [quad] on the photo, turned [turns] quarters clockwise.
     * [ahead]: done while the edges editor is still open (only for the timing log).
     */
    suspend fun cutAlong(found: Found, quad: Quad?, turns: Int, ahead: Boolean = false): Cut = coroutineScope {
        val t = SystemClock.uptimeMillis()
        val pre = if (ahead) "early " else ""
        // The sample is drawn, so "hold the phone still" would make no sense. The check only reads the
        // photo: it runs while the page is cut out of it.
        val soft = if (screen.sample) null else async(Dispatchers.Default) { blurCheck(found.photo, quad, "${pre}blur") }
        val page = ImageProcessor.capSize(Geometry.warp(found.photo, quad, VIEW_SIDE), VIEW_SIDE)
        shotStep("${pre}warp", t)
        val blurry = soft?.await() ?: false
        shotStep("${pre}cut", t)
        Cut(
            found.file, found.photo.width.toFloat() / found.photo.height, quad,
            if (turns == 0) page else ImageProcessor.rotate(page, turns * 90f), blurry, turns,
        )
    }

    fun cleaned(b: Bitmap): Bitmap = if (!repo.settings.autoClean) b else runCatching { Cleanup.clean(b).bitmap }.getOrDefault(b)

    fun dressed(look: ScanFilter, b: Bitmap, soft: Boolean): Bitmap = runCatching { ImageProcessor.apply(look, b, soft) }.getOrDefault(b)

    /** The look a new page starts with: the one just used, else the one from Settings, Magic unless changed. */
    fun startLook(b: Bitmap): ScanFilter {
        val settings = repo.settings
        return chosenLook
            ?: if (settings.autoLook && !settings.defaultFilterChosen) { if (Cleanup.isMostlyText(b)) ScanFilter.BW else ScanFilter.MAGIC }
            else settings.defaultFilter
    }

    /**
     * Cleans the page, turns it upright and gives it its look. The slow part, done behind the light.
     * [ahead]: done while the edges editor is still open (only for the timing log). [stop]: the result is no
     * longer wanted; checked between the steps, it ends the work with a CancellationException.
     */
    suspend fun finishPage(cut: Cut, shotMode: ScanMode, ahead: Boolean = false, stop: () -> Boolean = { false }): Finished {
        val settings = repo.settings
        fun small(b: Bitmap) = ImageProcessor.capSize(b, 200)
        fun step(name: String) = if (ahead) "early $name" else name
        fun check() { if (stop()) throw CancellationException("page no longer wanted") }
        when (shotMode) {
            ScanMode.DOCUMENT, ScanMode.BATCH, ScanMode.TEXT -> {
                val tc = SystemClock.uptimeMillis()
                val cleanAsIs = cleaned(cut.page)
                shotStep(step("clean"), tc)
                check()
                // Upright now, so the result shows it upright. The page is saved with this turn and is
                // never turned again by itself. A page the person turned stays as they turned it.
                val byHand = cut.handTurns ?: 0
                val upright = settings.autoRotate && byHand == 0
                return coroutineScope {
                    // Most pages are upright already: their look is made on the page as it is while the upright
                    // check runs, and kept only when the check leaves the page as it is (the same picture as
                    // made after it). A page that is turned gets its look made again, after the turn. A failure
                    // here (memory) only means the look is made afterwards, as before.
                    val asIs = if (!upright) null else async(Dispatchers.Default) {
                        runCatching {
                            val tl = SystemClock.uptimeMillis()
                            val look = startLook(cleanAsIs)
                            (look to dressed(look, cleanAsIs, cut.blurry)).also { shotStep(step("look"), tl) }
                        }.getOrNull()
                    }
                    val tu = SystemClock.uptimeMillis()
                    val times = OcrTimes()
                    val t = if (upright) runCatching { OcrEngine.get(context).uprightTurns(cleanAsIs, urgent = true, stop = stop, times = times) }.getOrNull() else null
                    if (upright) {
                        shotStep(step("upright"), tu)
                        shotTime(step("upright wait"), times.waitedMs)
                        shotTime(step("upright lines"), times.linesMs)
                        shotTime(step("upright read"), times.readMs)
                    }
                    check()
                    val more = (t ?: 0) % 4
                    val clean = if (more == 0) cleanAsIs else ImageProcessor.rotate(cleanAsIs, more * 90f)
                    val raw = if (more == 0) cut.page else ImageProcessor.rotate(cut.page, more * 90f)
                    val turns = (byHand + more) % 4
                    val (look, shown) = (if (more == 0) asIs?.await() else null) ?: run {
                        val tl = SystemClock.uptimeMillis()
                        val chosen = startLook(clean)
                        (chosen to dressed(chosen, clean, cut.blurry)).also { shotStep(step(if (asIs == null) "look" else "look again"), tl) }
                    }
                    val page = NewPage(cut.file, cut.quad, rotation = turns, soft = cut.blurry, look = look, placed = t != null || byHand != 0)
                    Finished(
                        more, raw, shown,
                        Review(listOf(page), clean, raw, cut.quad, turns, look, cut.blurry, shotMode, placed = cut.handTurns != null), null, small(shown),
                    )
                }
            }
            ScanMode.BOOK -> {
                // Flatten the open book's curve (UVDoc), keep that as the photo (no corners), then split
                // it down the middle into two pages.
                val spread = (if (settings.flattenCurves) Unwarp.flatten(context, cut.page) else null) ?: cut.page
                val photo = repo.saveCapture(spread)
                cut.file.delete()
                val clean = cleaned(ImageProcessor.capSize(spread, VIEW_SIDE))
                val look = startLook(clean)
                val shown = dressed(look, clean, cut.blurry)
                val (left, right) = Quad.FULL.splitVertical()
                val ordered = if (rtl) listOf(right, left) else listOf(left, right)
                return Finished(
                    0, cut.page, shown,
                    Review(ordered.map { NewPage(photo, it, soft = cut.blurry, look = look) }, clean, ImageProcessor.capSize(cut.page, VIEW_SIDE), cut.quad, 0, look, cut.blurry, shotMode), null, small(shown),
                )
            }
            else -> {
                cut.file.delete()
                val view = ImageProcessor.capSize(cut.page, VIEW_SIDE)
                val shown = dressed(startLook(view), view, false)
                val p = cut.page
                val single = if (shotMode == ScanMode.LONG && p.width > LONG_WIDTH) {
                    Bitmap.createScaledBitmap(p, LONG_WIDTH, max(1, (p.height * LONG_WIDTH.toFloat() / p.width).roundToInt()), true)
                } else p
                return Finished(0, p, shown, null, single, small(shown))
            }
        }
    }

    /** Runs one step of the work off the main thread; null when it fails (out of memory, a damaged photo). */
    suspend fun <T> attempt(work: suspend () -> T?): T? = withContext(Dispatchers.Default) {
        try { work() } catch (e: CancellationException) { throw e } catch (t: Throwable) {
            android.util.Log.w("DocScan", "shot failed", t); null
        }
    }

    /** Felt in the hand: the photo was taken, or (not [ok]) it failed. */
    fun tick(ok: Boolean = true) {
        view.performHapticFeedback(
            if (android.os.Build.VERSION.SDK_INT < 30) HapticFeedbackConstants.LONG_PRESS
            else if (ok) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.REJECT
        )
    }

    /**
     * One shot, from the frozen picture to the result or the stack. [photo] brings the photo, written to [file].
     * [tappedAt]: when the shutter was pressed, before any focusing (for the timing log).
     */
    fun shoot(plan: ShotPlan, liveQuad: Quad?, frozen: Bitmap?, file: File, photo: CompletableDeferred<File?>, tappedAt: Long = SystemClock.uptimeMillis()) {
        val shotMode = plan.mode
        scan.plan = plan
        val s = CaptureStage(still).also { it.frozen = frozen; it.live = liveQuad; it.frameAspect = frameAspect; it.card = card }
        stage = s
        shotJob = scope.launch {
            var kept = false
            var made: Finished? = null
            try {
                // A camera that never answers (another app took it) must not keep the light running.
                suspend fun taken(): File? = if (screen.sample) photo.await() else withTimeoutOrNull(PHOTO_WAIT_MS) { photo.await() }.also { if (it == null) photo.complete(null) }
                fun failed() {
                    if (scan.unset?.photo == file) scan.unset = null
                    shutter.shotDropped()
                    tick(ok = false)
                    Toast.makeText(context, R.string.camera_error, Toast.LENGTH_SHORT).show()
                    stage = null
                    // Nothing to go on with: the sample needs no camera.
                    if (screen.sample && total == 0) vm.back()
                }
                var set: Edges? = null
                /** Work done while the edges editor was open, for the edges it showed; null when it cannot be used. */
                var earlyCut: Deferred<Cut?>? = null
                var earlyDone: Deferred<Finished?>? = null
                /** When Next was taken (for the timing log); 0 for shots without the editor. */
                var nextAt = 0L
                val cut = if (plan.edges) {
                    // Timings for the device tests' logs: whether the edges came late or Next was not taken.
                    val shotAt = SystemClock.uptimeMillis()
                    var foundAt = 0L
                    val finding = async {
                        val f = taken()
                        shotStep("photo", shotAt)
                        f?.let { attempt { findPage(it, liveQuad) } }.also { foundAt = SystemClock.uptimeMillis() }
                    }
                    // As soon as the edges are found, and while the person checks them, the page is cut out
                    // along them and finished, as Next with those edges untouched would do. It is used only
                    // when Next comes with exactly those edges (number for number) and no turn: the same
                    // work on the same input, so the same page. Else it is stopped and the page made after
                    // Next as before. Only the modes whose finishing has no side effects (files) do this.
                    if (shotMode == ScanMode.DOCUMENT || shotMode == ScanMode.BATCH || shotMode == ScanMode.TEXT) {
                        val ec = async { finding.await()?.let { f -> attempt { cutAlong(f, untouched(f.quad), 0, ahead = true) } } }
                        earlyCut = ec
                        earlyDone = async {
                            ec.await()?.let { c ->
                                val t = SystemClock.uptimeMillis()
                                attempt {
                                    val job = currentCoroutineContext()[Job]
                                    finishPage(c, shotMode, ahead = true) { job?.isActive == false }
                                }.also { shotStep("early finish", t) }
                            }
                        }
                    }
                    // The editor covers the screen: the light need not finish its sweep first.
                    s.read(finding, R.string.edges_finding, quick = true)
                    val found = finding.await() ?: run { failed(); return@launch }
                    // Time the editor still waited for the flash and the light once the edges were known.
                    if (foundAt > 0) shotStep("light", foundAt)
                    val answer = CompletableDeferred<Edges?>()
                    scan.unset = NewPage(found.file, found.quad)
                    if (screen.sample) scan.sampled = true
                    setting = found to answer
                    android.util.Log.i("DocScan", "edges: editor opened ${SystemClock.uptimeMillis() - shotAt} ms after the shutter, on ${Thread.currentThread().name}")
                    shotStep("tap to editor", tappedAt)
                    set = answer.await()
                    android.util.Log.i("DocScan", "edges: ${if (set == null) "retake" else "Next"} taken ${SystemClock.uptimeMillis() - shotAt} ms after the shutter, on ${Thread.currentThread().name}")
                    nextAt = SystemClock.uptimeMillis()
                    setting = null
                    // Kept after Next until the result is there, so a screen built again meanwhile still has the photo.
                    val chosen = set ?: run { scan.unset = null; shutter.shotDropped(); earlyDone?.cancel(); earlyCut?.cancel(); stage = null; return@launch }
                    val same = chosen.turns == 0 && sameEdges(chosen.quad, untouched(found.quad))
                    val ec = earlyCut?.takeIf { same }
                    if (ec == null) {
                        earlyDone?.cancel(); earlyCut?.cancel()
                        earlyDone = null; earlyCut = null
                    }
                    android.util.Log.i("DocScan", "edges: work done ahead ${if (ec != null) "kept" else if (same) "not made" else "dropped (edges changed)"}")
                    // Made again only when the work ahead failed (out of memory with the editor open).
                    async { ec?.await() ?: attempt { cutAlong(found, chosen.quad, chosen.turns) } }
                } else async {
                    val shotAt = SystemClock.uptimeMillis()
                    val f = taken()
                    shotStep("photo", shotAt)
                    f?.let { attempt { cutOut(it, liveQuad, shotMode) } }
                }
                val early = earlyCut to earlyDone
                val done = async {
                    cut.await()?.let { c ->
                        val (ec, ed) = early
                        // The page finished ahead, when it belongs to this very cut; else (or when it failed) made now.
                        (if (ec != null && ed != null && c === ec.await()) ed.await() else null) ?: run {
                            val t = SystemClock.uptimeMillis()
                            attempt { finishPage(c, shotMode) }.also { shotStep("finish", t) }
                        }
                    }.also { if (nextAt > 0) shotStep("next to done", nextAt) }
                }
                val result = if (s.play(cut, done, set)) done.await() else null
                if (nextAt > 0) shotStep("next to page", nextAt)
                if (result == null) { failed(); return@launch }
                made = result
                if (scan.unset?.photo == file) scan.unset = null
                val r = result.review
                if (plan.result && r != null) {
                    kept = true
                    review = r
                    s.settle()
                } else {
                    // It lands on the stack by itself and the camera goes on.
                    delay(plan.landMs)
                    s.flyAway()
                    kept = true
                    scan.used(shotMode)
                    shutter.shotKept()
                    lastThumb = result.thumb.asImageBitmap()
                    if (r != null) scan.put(pages, Held.PAGES, r.pages)
                    result.single?.let { if (shotMode == ScanMode.ID) scan.put(idShots, Held.ID, listOf(it)) else scan.put(longShots, Held.LONG, listOf(it)) }
                    stage = null
                    added++
                }
            } finally {
                photo.cancel()
                setting = null
                // The screen was built again while the edges were set: the page is kept there.
                val elsewhere = scan.unset?.photo == file || scan.pages.any { it.photo == file }
                if (!kept && !elsewhere) { file.delete(); made?.review?.pages?.forEach { it.photo.delete() } }
                capturing = false
            }
        }
    }

    /** Normalised analysis-frame point to preview-view pixels (the preview fills the view, centred, like the outline). */
    fun frameToView(nx: Float, ny: Float): Offset {
        val vw = previewView.width.toFloat(); val vh = previewView.height.toFloat()
        val dw: Float; val dh: Float
        if (vw / vh > frameAspect) { dw = vw; dh = vw / frameAspect } else { dh = vh; dw = vh * frameAspect }
        return Offset((vw - dw) / 2 + nx * dw, (vh - dh) / 2 + ny * dh)
    }

    /** Focus and exposure on a view point (design 4.3), with the focus ring shown there briefly. [done]: it is sharp, or cannot be. */
    fun focusAt(p: Offset, done: () -> Unit = {}) {
        val cam = camera ?: return done()
        if (previewView.width == 0 || previewView.height == 0) return done()
        val point = previewView.meteringPointFactory.createPoint(p.x, p.y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(5, TimeUnit.SECONDS).build()
        val run = ++watch.focusRun
        watch.focusStarted = SystemClock.uptimeMillis()
        watch.focusDone = false
        // A run cut short by a newer one ends too: only the newest counts.
        val over = { if (run == watch.focusRun) watch.focusDone = true; done() }
        runCatching { cam.cameraControl.startFocusAndMetering(action).addListener({ over() }, mainExecutor) }.onFailure { over() }
        focusRing = p
        focusTick++
    }

    /** Focuses once more right before a photo taken by hand: on the spot just tapped, else on the page. */
    suspend fun refocus() {
        if (previewView.width == 0 || previewView.height == 0) return
        val tapped = watch.tapped?.takeIf { SystemClock.uptimeMillis() < watch.focusHoldUntil }
        val c = quad?.c
        val p = tapped ?: if (c != null) frameToView((c[0] + c[2] + c[4] + c[6]) / 4f, (c[1] + c[3] + c[5] + c[7]) / 4f)
        else Offset(previewView.width / 2f, previewView.height / 2f)
        val sharp = CompletableDeferred<Unit>()
        focusAt(p) { sharp.complete(Unit) }
        withTimeoutOrNull(REFOCUS_MS) { sharp.await() }
    }

    fun shotFile() = File(repo.captureDir(), UUID.randomUUID().toString() + "-raw.jpg")

    val phoneCameraApp = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        capturing = false
        if (taken) scan.arrived = true else { scan.awaiting = null; repo.phonePhoto.delete() }
    }
    fun openPhoneCamera() {
        capturing = true
        scan.awaiting = mode
        try { phoneCameraApp.launch(repo.phonePhotoUri()) } catch (t: Exception) {
            android.util.Log.w("DocScan", "no camera app", t)
            capturing = false
            scan.awaiting = null
            // Back to this app's camera, also next time, with the size picked before.
            phoneChosen = false
            repo.settings.phoneCamera = false
            Toast.makeText(context, R.string.photo_phone_none, Toast.LENGTH_LONG).show()
        }
    }
    /** The phone's photo goes on like one taken here. */
    suspend fun phoneShot(shotMode: ScanMode) {
        val file = shotFile()
        val there = withContext(NonCancellable) {
            val there = withContext(Dispatchers.IO) { runCatching { repo.takePhonePhoto(file) }.getOrDefault(false) }
            scan.arrived = false
            scan.awaiting = null
            // Part of the scan from here on, so nothing that closes this screen loses it.
            if (there) { scan.unset = NewPage(file, null); scan.plan = null }
            there
        }
        val picture = if (there) attempt { ImageProcessor.decodeFile(file, VIEW_PHOTO_SIDE) } else null
        if (picture == null) {
            scan.unset = null
            file.delete()
            capturing = false
            tick(ok = false)
            // Some older camera apps answer without saving a photo: say what to do instead.
            Toast.makeText(context, if (there) R.string.camera_error else R.string.photo_phone_empty, Toast.LENGTH_LONG).show()
            return
        }
        frameAspect = picture.width.toFloat() / picture.height
        shoot(planShot(shotMode, autoOn(), screen.sample), null, picture, file, CompletableDeferred(file))
    }
    // Back from the phone's camera, also when the app had to be unlocked in between. The work runs in the
    // screen's own scope: it changes what this effect watches, which would call the effect off halfway.
    LaunchedEffect(scan.arrived, card == null, stage == null) {
        val shotMode = scan.awaiting
        if (!scan.arrived || shotMode == null || card == null || stage != null || capturing) return@LaunchedEffect
        capturing = true
        scope.launch(Dispatchers.Main) { phoneShot(shotMode) }
    }

    /** A shutter tap made while the camera was still starting: carried out once the camera is there. */
    var shotWanted by remember { mutableStateOf(false) }
    /** [byItself]: auto-capture, which waited for a sharp picture already. */
    fun capture(byItself: Boolean = false) {
        if (capturing || finishing || editing || stage != null || review != null || mode == ScanMode.QR) return
        if (phoneCamera()) { openPhoneCamera(); return }
        if (camera == null) { if (!byItself) shotWanted = true; return }
        capturing = true
        val tappedAt = SystemClock.uptimeMillis()
        val plan = planShot(mode, autoOn(), screen.sample)
        shutter.shotTaken()
        val file = shotFile()
        val photo = CompletableDeferred<File?>()
        fun usualPhoto() = imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(), mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) { if (!photo.complete(file)) file.delete() }
                override fun onError(exception: ImageCaptureException) { photo.complete(null) }
            },
        )
        val size = photoSize
        // A book, card or long page is joined or shrunk anyway: the quicker photo has all it needs.
        val full = android.os.Build.VERSION.SDK_INT >= 31 && size?.full == true && (mode == ScanMode.DOCUMENT || mode == ScanMode.BATCH || mode == ScanMode.TEXT)
        if (!full) {
            fun now() {
                tick()
                usualPhoto()
                shoot(plan, quad, runCatching { previewView.bitmap }.getOrNull(), file, photo, tappedAt)
            }
            if (byItself) { now(); return }
            scope.launch(Dispatchers.Main) {
                refocus()
                shotStep("refocus", tappedAt)
                // Left, asked whether to discard, or another mode picked, in that moment.
                if (stage != null || finishing || askDiscard || camera == null || mode != plan.mode) {
                    shutter.shotDropped()
                    capturing = false
                } else now()
            }
            return
        }
        shoot(plan, quad, runCatching { previewView.bitmap }.getOrNull(), file, photo, tappedAt)
        val s = stage
        s?.note = R.string.cap_hold_still
        val middle = quad?.c?.let { (it[0] + it[2] + it[4] + it[6]) / 4f to (it[1] + it[3] + it[5] + it[7]) / 4f }
        scope.launch(Dispatchers.Main) {
            try {
                // CameraX lets go of the camera for this one photo.
                val provider = runCatching { ProcessCameraProvider.getInstance(context).get() }.getOrNull()
                provider?.unbindAll()
                camera = null
                val turned = imageCapture.targetRotation * 90 // Surface.ROTATION_90 is 1, and so on
                val ok = android.os.Build.VERSION.SDK_INT >= 31 && FullSensor.take(context, size!!, turned, torch, middle, file)
                starts++
                if (ok) {
                    repo.settings.fullSensorFails = 0
                    tick()
                    if (!photo.complete(file)) file.delete()
                } else {
                    // Not the phone's fault when the app was left in between.
                    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && !photo.isCompleted) {
                        repo.settings.fullSensorFails++
                        if (repo.settings.fullSensorFails >= 2) photoSizes = photoSizes.filter { !it.full }
                    }
                    if (photo.isCompleted) { file.delete(); return@launch }
                    // The usual photo instead, once the camera is back.
                    if (withTimeoutOrNull(6_000) { snapshotFlow { camera }.first { it != null } } == null) photo.complete(null)
                    else { refocus(); if (photo.isCompleted) file.delete() else { tick(); usualPhoto() } }
                }
            } finally { s?.note = null }
        }
    }

    // A tap kept while the camera was starting; capture() checks again (mode, stage, leaving).
    LaunchedEffect(camera, shotWanted) { if (shotWanted && camera != null) { shotWanted = false; capture() } }
    // Another mode picked meanwhile: the kept tap was not for it.
    LaunchedEffect(mode) { shotWanted = false }

    // The made-up page in place of a photo: no camera needed.
    LaunchedEffect(card == null) {
        if (!screen.sample || scan.sampled || card == null || stage != null) return@LaunchedEffect
        capturing = true
        val picture = attempt { SamplePage.photo(context) }
        if (picture == null) { capturing = false; vm.back(); return@LaunchedEffect }
        frameAspect = picture.width.toFloat() / picture.height
        val file = shotFile()
        val photo = CompletableDeferred<File?>()
        shoot(planShot(ScanMode.DOCUMENT, autoOn(), sample = true), SamplePage.QUAD, picture, file, photo)
        photo.complete(attempt { file.takeIf { ImageProcessor.save(picture, it, 95) } })
    }

    // The edges that were open when the screen was built again, found once more on the same photo.
    var reopened by remember { mutableStateOf(false) }
    LaunchedEffect(card == null) {
        val p = reopen ?: return@LaunchedEffect
        if (reopened || card == null) return@LaunchedEffect
        reopened = true
        // A book, card or long page replaces its photo while it is finished: then there is nothing to show again.
        if (!p.photo.isFile) { scan.unset = null; capturing = false; return@LaunchedEffect }
        // In the screen's own scope: the card moving must not call this off halfway.
        scope.launch(Dispatchers.Main) {
            val picture = attempt { ImageProcessor.decodeFile(p.photo, VIEW_PHOTO_SIDE) }
            if (picture == null) {
                // Not to be shown now: kept as it is.
                scan.pages += p; scan.used(mode); scan.unset = null
                capturing = false
                return@launch
            }
            frameAspect = picture.width.toFloat() / picture.height
            shoot(scan.plan ?: planShot(mode, autoOn(), screen.sample), p.quad, picture, p.photo, CompletableDeferred(p.photo))
        }
    }
    LaunchedEffect(Unit) {
        val s = stage ?: return@LaunchedEffect
        val r = review ?: return@LaunchedEffect
        s.card = card
        // A card side or long page shot is shown as it is held.
        s.restore(if (r.mode == ScanMode.ID || r.mode == ScanMode.LONG) r.clean else attempt { dressed(r.look, r.clean, r.blurry) } ?: r.clean)
    }

    /** [mode] was used for a kept page or the one on the result screen. */
    fun used(mode: ScanMode) = mode in usedModes || scan.viewing == null && review?.mode == mode

    fun capturedTags() = buildList {
        if (used(ScanMode.BOOK)) add(Tags.BOOKS)
        if (used(ScanMode.ID)) add(Tags.IDS)
    }

    /** ID card sides, two to a page, and long-page shots, joined into one page. */
    suspend fun joined(): List<NewPage> = withContext(Dispatchers.Default) {
        val made = ArrayList<NewPage>()
        for (card in idShots.toList().chunked(2)) made += NewPage(repo.saveCapture(Composer.idCardPage(card[0], card.getOrNull(1))), null, look = chosenLook)
        // A very long one goes on over more than one page.
        if (longShots.isNotEmpty()) Composer.stitchPages(longShots.toList(), LONG_WIDTH) { made += NewPage(repo.saveCapture(it), null, look = chosenLook) }
        made
    }

    /** Everything captured, as pages. */
    suspend fun allPages(): List<NewPage> = scan.allSoFar() + joined()

    /** Leaves the camera with everything captured, saved in a document. A failed save stays here. */
    fun finish(after: After = if (used(ScanMode.TEXT)) After.TEXT else After.DOCUMENT) {
        if (finishing || total == 0) return
        finishing = true
        // Sign from a page looked at again signs that page, else the last one.
        val signAt = scan.viewing?.let { scan.items().getOrNull(it) }?.takeIf { it.kind == Held.PAGES }?.from
        vm.addCaptured(
            docId, capturedTags(), after, scan.name ?: autoName, signAt,
            onFailed = { scan.finishing = false; Toast.makeText(context, R.string.save_sheet_failed, Toast.LENGTH_LONG).show() },
        ) { allPages() }
    }

    /** False while the page is worked on or saved: its photo and corners must not change or go away then. */
    fun idle() = !editing && !finishing

    // ---- The captured shots looked at again (the thumbnail)

    /** The shot [item] as the result screen shows one. Nothing is written: it is worked out from what is held. */
    suspend fun reviewOf(item: CapturedItem, group: List<NewPage>, bitmap: Bitmap?): Review? {
        if (bitmap != null) {
            // Shown about as large as it is held (a very tall one is shrunk, to stay drawable): that is all the detail there is.
            val shotMode = if (item.kind == Held.ID) ScanMode.ID else ScanMode.LONG
            val shot = ImageProcessor.capSize(bitmap, 4096)
            return Review(emptyList(), shot, shot, Quad.FULL, 0, ScanFilter.ORIGINAL, false, shotMode, placed = true)
        }
        val p = group.first()
        // Two pages from one photo: a book spread, shown whole.
        val spread = group.size > 1
        val photo = ImageProcessor.decodeUpright(context, Uri.fromFile(p.photo), if (spread) VIEW_SIDE else VIEW_PHOTO_SIDE) ?: return null
        val cut = ImageProcessor.capSize(if (spread) photo else Geometry.warp(photo, p.quad, VIEW_SIDE), VIEW_SIDE)
        val raw = if (spread || p.rotation == 0) cut else ImageProcessor.rotate(cut, p.rotation * 90f)
        val clean = cleaned(raw)
        return Review(
            group, clean, raw, if (spread) Quad.FULL else p.quad, if (spread) 0 else p.rotation, p.look ?: startLook(clean), p.soft,
            if (spread) ScanMode.BOOK else ScanMode.BATCH, placed = spread || p.placed,
        )
    }

    suspend fun shotAt(item: CapturedItem): Review? {
        val group = if (item.kind == Held.PAGES) pages.subList(item.from, item.from + item.count).toList() else emptyList()
        val bitmap = when (item.kind) { Held.ID -> idShots[item.from]; Held.LONG -> longShots[item.from]; Held.PAGES -> null }
        return attempt { reviewOf(item, group, bitmap) }
    }

    fun thumbOf(b: Bitmap) = ImageProcessor.capSize(b, 200).asImageBitmap()

    /** Back to the camera; nothing is saved and nothing changes. */
    fun closeView() {
        lookJob?.cancel()
        if (scan.viewing == scan.items().lastIndex) stage?.page?.let { lastThumb = thumbOf(it) }
        scan.viewing = null
        review = null
        cropping = false
        stage = null
    }

    fun openShot(index: Int) {
        val items = scan.items()
        val item = items.getOrNull(index) ?: return
        if (editing || finishing) return
        editing = true
        scan.looked = true
        scan.slot = null
        scope.launch {
            try {
                lookJob?.cancelAndJoin()
                val r = shotAt(item)
                if (r == null) { tick(ok = false); Toast.makeText(context, R.string.cap_edit_failed, Toast.LENGTH_SHORT).show(); return@launch }
                val held = item.kind != Held.PAGES
                val shown = if (held) r.clean else attempt { dressed(r.look, r.clean, r.blurry) } ?: r.clean
                val s = CaptureStage(still).also { it.card = card }
                s.restore(shown)
                scan.viewing = index
                review = r
                stage = s
                if (index == items.lastIndex) lastThumb = thumbOf(shown)
            } finally { editing = false }
        }
    }

    /** Takes the shot on screen out. [retake]: the next shot goes where it was, in its mode. */
    fun removeViewed(retake: Boolean) {
        val index = scan.viewing ?: return
        val item = scan.items().getOrNull(index) ?: return
        lookJob?.cancel()
        when (item.kind) {
            Held.PAGES -> {
                pages.subList(item.from, item.from + item.count).map { it.photo }.distinct().forEach { it.delete() }
                pages.removeRange(item.from, item.from + item.count)
            }
            Held.ID -> idShots.removeAt(item.from)
            Held.LONG -> longShots.removeAt(item.from)
        }
        // A shot taken out leaves no tag behind.
        val left = scan.items()
        if (left.isEmpty()) usedModes.clear()
        if (left.none { it.kind == Held.PAGES && it.count > 1 }) usedModes.remove(ScanMode.BOOK)
        if (idShots.isEmpty()) usedModes.remove(ScanMode.ID)
        if (longShots.isEmpty()) usedModes.remove(ScanMode.LONG)
        scan.viewing = null
        review = null
        stage = null
        if (screen.sample && left.isEmpty()) { vm.back(); return }
        if (retake) {
            scan.slot = Slot(item.kind, item.from)
            mode = when {
                item.kind == Held.ID -> ScanMode.ID
                item.kind == Held.LONG -> ScanMode.LONG
                item.count > 1 -> ScanMode.BOOK
                mode == ScanMode.DOCUMENT || mode == ScanMode.BATCH -> mode
                else -> ScanMode.BATCH
            }
            // The same paper is wanted again.
            shutter.forget()
            left.lastOrNull()?.let { last -> scope.launch { shotAt(last)?.let { lastThumb = thumbOf(it.clean) } } }
        } else if (left.isNotEmpty()) openShot(min(index, left.lastIndex))
    }

    fun drop() {
        if (scan.viewing != null) { removeViewed(retake = true); return }
        lookJob?.cancel()
        review?.pages?.map { it.photo }?.distinct()?.forEach { it.delete() }
        review = null
        stage = null
        shutter.shotDropped()
        // Nothing to go back to: the sample needs no camera.
        if (screen.sample && total == 0) vm.back()
    }

    /** Keeps the page and goes back to the camera: it flies onto the stack. */
    fun addPage() {
        if (review == null) return
        if (scan.viewing != null) { closeView(); return }
        val s = stage
        lookJob?.cancel()
        s?.page?.let { lastThumb = ImageProcessor.capSize(it, 200).asImageBitmap() }
        scan.keepReview()
        // Back during the flight frees the camera early: a new shot's stage is not ours to clear.
        scope.launch { s?.flyAway(); if (stage === s) stage = null; added++ }
    }

    fun setLook(look: ScanFilter) {
        val r = review ?: return
        if (look == r.look) return
        stage?.compare = null
        scan.revise(r.with(look = look, pages = r.pages.map { it.copy(look = look) }))
        chosenLook = look
        val before = lookJob
        lookJob = scope.launch {
            before?.cancelAndJoin()
            // Once it has begun, the fade runs to its end: stopped halfway, the old picture would stay over the page.
            attempt { dressed(look, r.clean, r.blurry) }?.let { withContext(NonCancellable) { stage?.show(it) } }
        }
    }

    fun editFailed() {
        tick(ok = false)
        Toast.makeText(context, R.string.cap_edit_failed, Toast.LENGTH_SHORT).show()
    }

    fun rotatePage() {
        val r = review ?: return
        editing = true
        stage?.compare = null
        scope.launch {
            try {
                lookJob?.cancelAndJoin()
                val turned = attempt {
                    val clean = ImageProcessor.rotate(r.clean, 90f)
                    Triple(clean, dressed(r.look, clean, r.blurry), ImageProcessor.rotate(r.raw, 90f))
                }
                if (turned == null) { editFailed(); return@launch }
                stage?.turn(turned.second)
                val turns = (r.turns + 1) % 4
                scan.revise(r.with(clean = turned.first, raw = turned.third, turns = turns, pages = r.pages.map { it.copy(rotation = turns, placed = true) }))
            } finally { editing = false }
        }
    }

    fun setCorners(set: Edges) {
        val r = review ?: return
        cropping = false
        stage?.compare = null
        editing = true
        scope.launch {
            try {
                lookJob?.cancelAndJoin()
                val next = attempt {
                    val photo = ImageProcessor.decodeUpright(context, Uri.fromFile(r.pages.first().photo), VIEW_PHOTO_SIDE) ?: return@attempt null
                    val raw = ImageProcessor.rotate(ImageProcessor.capSize(Geometry.warp(photo, set.quad, VIEW_SIDE), VIEW_SIDE), set.turns * 90f)
                    val clean = cleaned(raw)
                    Triple(clean, dressed(r.look, clean, r.blurry), raw)
                }
                if (next == null) { editFailed(); return@launch }
                scan.revise(r.with(
                    clean = next.first, raw = next.third, quad = set.quad, turns = set.turns, placed = true,
                    pages = r.pages.map { it.copy(quad = set.quad, rotation = set.turns, placed = it.placed || set.turns != r.turns) },
                ))
                stage?.show(next.second)
            } finally { editing = false }
        }
    }

    // Android 8 and 9 ask for storage first.
    val storage = rememberStorageAccess(onDenied = { Toast.makeText(context, context.getString(R.string.save_sheet_no_access), Toast.LENGTH_LONG).show() })
    /** The page as it is now, at full quality, into the gallery. It stays here and can still be saved. */
    fun toGallery() = storage {
        if (review != null && idle()) {
            editing = true
            // A message, like the camera, needs the main thread, and the scope's own is not always that.
            scope.launch(Dispatchers.Main) {
                try {
                    lookJob?.join()
                    val r = review ?: return@launch
                    val number = scan.viewing?.let { scan.items().getOrNull(it) }?.let { it.from + 1 } ?: (total - r.pages.size + 1)
                    vm.shotToGallery(r.pages, scan.name ?: autoName, number)
                        .onSuccess { Toast.makeText(context, context.resources.getQuantityString(R.plurals.saved_to_photos, it, it), Toast.LENGTH_LONG).show() }
                        .onFailure { Toast.makeText(context, context.getString(R.string.save_photos_failed, whyFailed(context, it)), Toast.LENGTH_LONG).show() }
                } finally { editing = false }
            }
        }
    }

    /** Rotate taps made while the page was still being worked on: carried out one by one after it. */
    var turnsWanted by remember { mutableIntStateOf(0) }
    LaunchedEffect(turnsWanted, editing, finishing) {
        if (turnsWanted > 0 && idle() && review != null) { turnsWanted--; rotatePage() }
    }
    LaunchedEffect(stage) { turnsWanted = 0 } // a new shot: earlier taps were for the page before
    fun leave() {
        scan.unset = null
        shotJob?.cancel()
        drop()
        pages.forEach { it.photo.delete() }
        vm.back()
    }
    /** Cancel, or Back from the camera: asks first when scanned pages would be lost. */
    fun cancel() {
        if (!idle()) return
        if (total > 0) askDiscard = true else leave()
    }
    BackHandler {
        when {
            !idle() -> Unit // the page is being worked on: Back must not delete its photo
            cropping -> cropping = false
            scan.viewing != null -> closeView()
            review != null -> askDrop = true
            setting != null -> setting?.second?.complete(null)
            stage != null -> { scan.unset = null; shotJob?.cancel(); shutter.shotDropped(); stage = null; if (screen.sample && total == 0) vm.back() }
            else -> cancel()
        }
    }
    LaunchedEffect(added) { if (added > 0) { addedShown = true; delay(1700); addedShown = false } }

    // ID card mode finishes by itself after the back side, of every card.
    LaunchedEffect(idShots.size) { if (idShots.isNotEmpty() && idShots.size % 2 == 0 && mode == ScanMode.ID && !scan.looked) finish() }
    // Text mode: one shot, then straight to its text.
    LaunchedEffect(usedModes.size, pages.size, stage == null) { if (mode == ScanMode.TEXT && ScanMode.TEXT in usedModes && pages.isNotEmpty() && stage == null && !scan.looked) finish(After.TEXT) }

    // ---- Full detail on the result screen, for looking closer

    val closeUp = stage
    val closeUpOf = closeUp?.takeIf { it.settled && !finishing && !cropping }?.page
    // Made once the result is up; another page or look, or leaving, stops it.
    LaunchedEffect(closeUp, closeUpOf, review?.quad, review?.turns, review?.look) {
        closeUp?.dropDetail()
        val r = review ?: return@LaunchedEffect
        if (closeUp == null || closeUpOf == null) return@LaunchedEffect
        // Add page tapped at once: not begun at all.
        delay(300)
        sharpPage(r, repo.settings.autoClean)?.let { closeUp.sharpen(it, closeUpOf) }
    }

    // ---- Live analysis: page outline + auto capture, or QR codes

    val modeNow by rememberUpdatedState(mode)
    val qrShowing by rememberUpdatedState(qrValue != null)
    val captureNow by rememberUpdatedState({ capture(byItself = true) })
    // While a shot is taken or processed, or something covers the camera, the analyser stands aside: the photo's
    // own work (decode, corner model, clean-up) needs the memory and the model, and a frame analysed meanwhile is
    // never used. Read live, so a frame that was under way is turned away too.
    fun blocked() = capturing || editing || stage != null || review != null || finishing || askDiscard || allModes || sizesShown
    val isBlocked = blocked()
    LaunchedEffect(isBlocked) { if (!isBlocked) shutter.resumed() }
    LifecycleResumeEffect(Unit) {
        shutter.resumed()
        onPauseOrDispose { }
    }
    LaunchedEffect(autoOn()) { shutter.autoChanged(autoOn()); nextPage = false; steady = 0 }
    DisposableEffect(granted, imageCapture, starts) {
        if (!granted) return@DisposableEffect onDispose { }
        var prevLuma: IntArray? = null // analyser thread only
        var finder: PageSearch.Live? = null // analyser thread only
        analysis.setAnalyzer(executor) { proxy ->
            val m = modeNow
            if (blocked()) { proxy.close(); return@setAnalyzer }
            if (m == ScanMode.QR) {
                val media = proxy.image
                if (media == null || qrShowing) { proxy.close(); return@setAnalyzer }
                barcodes.value.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
                    .addOnSuccessListener { codes ->
                        val v = codes.firstOrNull { !it.rawValue.isNullOrEmpty() }?.rawValue
                        if (v != null) qrValue = v
                    }
                    .addOnCompleteListener { proxy.close() }
                return@setAnalyzer
            }
            // A frame that cannot be read must still be closed, or the camera stops delivering frames.
            val frame = try { smallUprightLuma(proxy) } catch (t: Throwable) {
                android.util.Log.w("DocScan", "analysis frame unreadable", t)
                proxy.close()
                return@setAnalyzer
            }
            // The page's edges, from the corner model (the same one the taken photo goes through).
            // The rule-based finder only stands in when the model cannot load.
            val model = PageModel.get(context)
            val live = finder ?: model?.let { PageSearch.Live(it) }.also { finder = it }
            var edges: Quad? = null
            if (live != null) {
                runCatching {
                    val picture = uprightBitmap(proxy)
                    try { edges = live.find(picture) } finally { picture.recycle() }
                }.onFailure { android.util.Log.w("DocScan", "live page search failed", it) }
            } else edges = Geometry.detectLuma(frame.luma, frame.w, frame.h)
            proxy.close()
            val q = edges
            val held = live?.held == true // the outline is the previous frame's, not a new look
            // Sharpness of the page area, change since the last frame, and (Book) a small picture of the spread.
            val sharp = if (q != null) Sharpness.laplacianVariance(frame.luma, frame.w, frame.h, q) else 0.0
            val prev = prevLuma
            val motion = if (prev != null && prev.size == frame.luma.size) Sharpness.meanAbsDiff(prev, frame.luma, 2) else 0.0
            prevLuma = frame.luma
            val signs = q?.let { AutoShutter.signatures(frame.luma, frame.w, frame.h, it) }
            mainExecutor.execute {
                // The mode was changed or something covered the camera while this frame was looked at.
                if (blocked() || mode != m) return@execute
                val w = watch
                quad = q
                frameAspect = frame.w.toFloat() / frame.h
                shutter.autoChanged(autoOn())
                shutter.modeChanged(m)
                val now = SystemClock.uptimeMillis()
                val out = shutter.frame(AutoShutter.Seen(q, held, sharp, motion, signs, m, now, w.focused(now)))
                steady = out.level
                nextPage = out.hint == AutoShutter.Hint.NEXT_PAGE
                out.difference?.let {
                    if (abs(it - w.logged) >= 1.0) {
                        w.logged = it
                        android.util.Log.i("DocScan", "auto: page differs from the one shot by $it (new above ${Sharpness.PAGE_CHANGED})")
                    }
                }
                // Focus and exposure on the page's centre once the outline settles; again when it moves.
                var aiming = false
                val fq = w.focusQuad
                if (q != null && shutter.stable >= AutoWatch.FOCUS_STABLE && now >= w.focusHoldUntil &&
                    now - w.focusTime >= AutoWatch.FOCUS_GAP_MS && (fq == null || maxDelta(q, fq) > AutoWatch.FOCUS_MOVE)
                ) {
                    val cx = (q.c[0] + q.c[2] + q.c[4] + q.c[6]) / 4f
                    val cy = (q.c[1] + q.c[3] + q.c[5] + q.c[7]) / 4f
                    w.focusQuad = q; w.focusTime = now
                    aiming = true
                    focusAt(frameToView(cx, cy))
                }
                if (out.fire && !aiming && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) captureNow()
                bookWaiting = autoOn() && shutter.waitingForTurn
            }
        }
        val future = ProcessCameraProvider.getInstance(context)
        var left = false
        future.addListener({
            if (left) return@addListener // the screen closed first: the camera must not start after it
            val provider = runCatching { future.get() }.getOrNull()
            if (provider == null) {
                Toast.makeText(context, R.string.camera_error, Toast.LENGTH_LONG).show()
                return@addListener
            }
            val preview = Preview.Builder().setResolutionSelector(ratio).build()
            preview.setSurfaceProvider(previewView.surfaceProvider)
            provider.unbindAll()
            camera = runCatching {
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture, analysis)
            }.getOrNull()
            if (camera == null && switches.isNotEmpty()) {
                android.util.Log.w("DocScan", "camera would not start with the detail switches: once more without them")
                noSwitches = true; return@addListener
            }
            if (camera == null && usual != null) {
                android.util.Log.w("DocScan", "camera would not start at ${usual.width} x ${usual.height}: using the plain size")
                plain = true; return@addListener // once more with the plain size
            }
            if (camera == null) Toast.makeText(context, R.string.camera_error, Toast.LENGTH_LONG).show()
        }, mainExecutor)
        onDispose {
            left = true
            analysis.clearAnalyzer()
            // Never wait on the main thread for a camera service that has not answered yet.
            if (future.isDone) runCatching { future.get().unbindAll() }
        }
    }
    // Starting is not the end of it: a setting or size the phone lists but then refuses stops the camera with an
    // error a moment later (seen with makers' detail settings on Xiaomi and MediaTek phones). Then the camera
    // starts once more in the usual way: first without the detail settings, then at the plain size.
    DisposableEffect(camera, imageCapture) {
        val cam = camera ?: return@DisposableEffect onDispose { }
        val state = cam.cameraInfo.cameraState
        // A state kept from before this start may still carry the old error: only errors after a clean state count.
        var clean = false
        val observer = androidx.lifecycle.Observer<CameraState> { s ->
            val code = s.error?.code
            if (code == null) { clean = true; return@Observer }
            if (!clean) return@Observer
            when (CameraFallback.next(code, switches.isNotEmpty(), usual != null)) {
                CameraFallback.Step.NO_SWITCHES -> { android.util.Log.w("DocScan", "camera error $code with the detail switches: once more without them"); noSwitches = true }
                CameraFallback.Step.PLAIN -> { android.util.Log.w("DocScan", "camera error $code at ${usual?.key}: using the plain size"); plain = true }
                CameraFallback.Step.NONE -> {}
            }
        }
        state.observe(lifecycleOwner, observer)
        onDispose { state.removeObserver(observer) }
    }
    DisposableEffect(Unit) { onDispose { executor.shutdown(); if (barcodes.isInitialized()) barcodes.value.close() } }
    // Turning the phone does not restart the screen (captured pages stay), so tell the camera which way is up.
    LaunchedEffect(LocalConfiguration.current.orientation, imageCapture) {
        view.display?.rotation?.let { imageCapture.targetRotation = it; analysis.targetRotation = it }
    }
    // From one side straight to the other (landscape to reverse landscape) the orientation stays the same.
    DisposableEffect(imageCapture) {
        val displays = context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) {
                view.display?.rotation?.let { imageCapture.targetRotation = it; analysis.targetRotation = it }
            }
        }
        displays.registerDisplayListener(listener, null)
        onDispose { displays.unregisterDisplayListener(listener) }
    }
    LaunchedEffect(torch, camera) { camera?.cameraControl?.enableTorch(torch) }
    LaunchedEffect(mode) { shutter.modeChanged(mode); quad = null; steady = 0; nextPage = false }
    // The focus ring shows briefly where focus was set.
    LaunchedEffect(focusTick) { if (focusTick > 0) { delay(1200); focusRing = null } }

    // ---- Layout (design/prototype/new-flow.html): the camera picture in a card, everything else around it.

    // With a shot on screen the controls are covered: a screen reader must not find them either.
    val covered = if (stage != null) Modifier.clearAndSetSemantics { } else Modifier

    val topBar: @Composable (Modifier) -> Unit = { modifier ->
        Row(modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TouchTarget(CircleShape, Modifier.testTag("camera_close"), onClick = { cancel() }) { Icon(Icons.Outlined.Close, stringResource(R.string.close), tint = Color.White) }
            Spacer(Modifier.weight(1f))
            TouchTarget(CircleShape, Modifier.semantics { toggleableState = ToggleableState(torch) }, onClick = { torch = !torch }) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(if (torch) Color.White else Color.Transparent), contentAlignment = Alignment.Center) {
                    Icon(if (torch) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff, stringResource(R.string.flash), tint = if (torch) Ink else Color.White)
                }
            }
            Spacer(Modifier.width(4.dp))
            if (photoSize != null || phoneCamera()) {
                val now = if (phoneCamera() || photoSize == null) stringResource(R.string.photo_phone_now) else stringResource(R.string.photo_size_now, localMegapixels(photoSize))
                TouchTarget(CircleShape, Modifier.testTag("camera_hd"), enabled = !capturing, onClick = { sizesShown = true }) { Icon(Icons.Outlined.Hd, now, Modifier.size(28.dp), tint = Color.White) }
                Spacer(Modifier.width(4.dp))
            }
            val autoLabel = stringResource(R.string.auto_capture)
            // Read out as an on/off switch for automatic capture, not as the word on the pill.
            // Long page shots are taken by hand, and a code is read without a shot.
            if (!phoneCamera() && mode != ScanMode.LONG && mode != ScanMode.QR) TouchTarget(
                RoundedCornerShape(50),
                Modifier.testTag("camera_auto").semantics { contentDescription = autoLabel; toggleableState = ToggleableState(auto) },
                onClick = { auto = !auto; repo.settings.autoCapture = auto },
            ) {
                Box(
                    Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(if (auto) Color.White else DarkNeutral).padding(horizontal = 16.dp)
                        .clearAndSetSemantics { },
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(if (auto) R.string.auto else R.string.manual), style = txt(14, FontWeight.SemiBold, if (auto) Ink else Color.White)) }
            }
            Spacer(Modifier.width(4.dp))
            TouchTarget(CircleShape, Modifier.testTag("camera_modes"), enabled = !capturing, onClick = { allModes = true }) { Icon(Icons.Outlined.Apps, stringResource(R.string.cam_all_modes), tint = Color.White) }
        }
    }

    val picture: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.onGloballyPositioned { card = it.boundsInRoot() }, contentAlignment = Alignment.Center) {
            if (granted && !(screen.sample && stage != null)) {
                AndroidView({ previewView }, Modifier.fillMaxSize())
                Canvas(Modifier.fillMaxSize()) {
                    val q = quad
                    if (q != null && mode != ScanMode.QR) {
                        val p = CaptureStage.corners(q, frameAspect, size)
                        val path = CaptureStage.outline(p)
                        // White under blue, so the outline reads on a light and on a dark desk.
                        drawPath(path, OutlineBlue.copy(alpha = 0.14f))
                        drawPath(path, Color.White, style = Stroke(5.dp.toPx(), join = StrokeJoin.Round))
                        drawPath(path, OutlineBlue, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
                        if (mode == ScanMode.BOOK) {
                            // The spine guide, dashed (design 4.4).
                            val dash = 6.dp.toPx()
                            drawLine(
                                OutlineBlue, Offset((p[0] + p[2]) / 2, (p[1] + p[3]) / 2), Offset((p[6] + p[4]) / 2, (p[7] + p[5]) / 2), 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)),
                            )
                        }
                        handles(p)
                    }
                }
                // Tap to focus; the focus ring (design 4.3) where focus was last set.
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures { p ->
                            watch.focusHoldUntil = SystemClock.uptimeMillis() + AutoWatch.TAP_HOLD_MS
                            watch.focusQuad = null
                            watch.tapped = p
                            focusAt(p)
                        }
                    },
                ) {
                    val p = focusRing
                    if (p != null && mode != ScanMode.QR) {
                        drawCircle(Color.White, 34.dp.toPx(), p, style = Stroke(2.dp.toPx()))
                        drawCircle(Color.White, 3.dp.toPx(), p)
                    }
                    // Round corners, drawn over the camera picture: the picture itself cannot be clipped.
                    val around = Path().apply {
                        addRect(Rect(Offset.Zero, size))
                        addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(CaptureStage.PREVIEW_RADIUS.dp.toPx())))
                        fillType = PathFillType.EvenOdd
                    }
                    drawPath(around, Night)
                }
            } else {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(CaptureStage.PREVIEW_RADIUS.dp)).background(DarkTile))
                if (!granted && stage == null && !(screen.sample && capturing)) Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(stringResource(R.string.camera_permission), style = txt(16, color = Color.White), textAlign = TextAlign.Center)
                    PillButton(stringResource(R.string.allow_camera)) { askPermission.launch(Manifest.permission.CAMERA) }
                }
            }

            // What the camera sees; with a page in view, the steadiness meter (design 4.3) or the page-turn hint (4.4).
            if (granted) {
                val pageModes = mode != ScanMode.QR && mode != ScanMode.LONG
                val turnHint = bookWaiting && mode == ScanMode.BOOK
                val meter = pageModes && autoOn() && (quad != null || turnHint)
                val hint = when {
                    mode == ScanMode.QR -> stringResource(R.string.hint_qr)
                    mode == ScanMode.ID -> stringResource(if ((scan.slot?.takeIf { it.kind == Held.ID }?.at ?: idShots.size) % 2 == 0) R.string.hint_id_front else R.string.hint_id_back)
                    mode == ScanMode.LONG -> stringResource(R.string.hint_long, (scan.slot?.takeIf { it.kind == Held.LONG }?.at ?: longShots.size) + 1)
                    turnHint -> stringResource(R.string.cam_turn_page)
                    quad == null -> stringResource(R.string.hint_searching)
                    autoOn() && nextPage -> stringResource(R.string.cam_next_page)
                    autoOn() -> stringResource(R.string.cam_hold_steady)
                    else -> stringResource(R.string.cam_found)
                }
                // Said aloud only after the page has stayed in view a second, so a flicker does not repeat it.
                val found = stringResource(R.string.cam_found)
                var announce by remember { mutableStateOf("") }
                LaunchedEffect(hint) { if (hint == found) { kotlinx.coroutines.delay(1_000); announce = found } else announce = "" }
                Box(Modifier.size(1.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite; if (announce.isNotEmpty()) contentDescription = announce })
                val hintSub = when {
                    turnHint -> stringResource(R.string.cam_turn_page_sub)
                    meter && waitSharp && !nextPage -> stringResource(R.string.cam_steady_sub)
                    quad == null && mode != ScanMode.DOCUMENT -> stringResource(mode.help)
                    else -> null
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 14.dp).clip(RoundedCornerShape(20.dp)).background(CameraPill)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        Modifier.testTag("hint_pill"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (meter) 10.dp else 8.dp),
                    ) {
                        if (meter) SteadyMeter(if (turnHint && quad == null) 0 else steady)
                        else Box(Modifier.size(8.dp).clip(CircleShape).background(if (quad != null || mode == ScanMode.LONG || mode == ScanMode.QR) OnDarkSuccess else Faint))
                        Text(hint, style = txt(14, FontWeight.Medium, Color.White), textAlign = TextAlign.Center)
                    }
                    if (hintSub != null) Text(hintSub, style = txt(12, color = Color(0xFFC3CCD2)), textAlign = TextAlign.Center)
                }
            }
        }
    }

    val shutterRow: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            // The count in this language's digits (Arabic-Indic in Arabic).
            val shotsText = remember(shots, locale) { NumberFormat.getIntegerInstance(locale).format(shots) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                Box(
                    Modifier.size(60.dp, 76.dp).onGloballyPositioned { stackPlace = it.boundsInRoot() }
                        .testTag("camera_review")
                        .clickable(enabled = shots > 0 && stage == null && !capturing && !editing && !finishing, role = Role.Button) { openShot(scan.items().lastIndex) },
                ) {
                    // Like a stack of photos: a new page flies onto it.
                    if (shots > 0) {
                        Box(Modifier.offset(6.dp, 4.dp).size(48.dp, 64.dp).rotate(6f).clip(RoundedCornerShape(RadiusInner)).background(Color(0xFFDADDE3)))
                        Box(Modifier.offset(2.dp, 8.dp).size(48.dp, 64.dp).rotate(-3f).clip(RoundedCornerShape(RadiusInner)).background(Color(0xFFECEEF1)))
                        Box(Modifier.offset(4.dp, 10.dp).size(48.dp, 64.dp).clip(RoundedCornerShape(RadiusInner)).background(Color.White)) {
                            lastThumb?.let { Image(it, pluralStringResource(R.plurals.captured_review, shots, shotsText), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                        Box(Modifier.align(Alignment.TopEnd).size(24.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                            Text(shotsText, style = txt(12, FontWeight.Bold, Color.White), modifier = Modifier.testTag("shot_count"))
                        }
                    }
                }
            }
            val shutterLabel = stringResource(if (mode == ScanMode.BOOK) R.string.capture_spread else R.string.capture_page)
            Box(
                Modifier.testTag("shutter").size(76.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape)
                    .semantics { contentDescription = shutterLabel }
                    .clickable(enabled = mode != ScanMode.QR && !capturing && granted, role = Role.Button) { capture() }.padding(8.dp),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.fillMaxSize().clip(CircleShape).background(if (mode == ScanMode.QR || !granted) Color(0x55FFFFFF) else Color.White)) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (shots > 0) TouchTarget(RoundedCornerShape(RadiusContainer), Modifier.testTag("camera_done"), enabled = !capturing, onClick = { finish() }) {
                    Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(RadiusContainer)).background(Accent).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.done), style = txt(16, FontWeight.SemiBold, Color.White))
                    }
                } else Column(
                    Modifier.widthIn(min = 56.dp).heightIn(min = 56.dp).clip(RoundedCornerShape(RadiusElement)).clickable(enabled = !capturing, role = Role.Button, onClick = onPhotos)
                        .testTag("camera_photos").padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, null, tint = Color.White)
                    Text(stringResource(R.string.cam_photos), style = txt(12, FontWeight.Medium, Color.White), maxLines = 1)
                }
            }
        }
    }

    // On a phone held sideways the controls stand beside the picture: under it they would leave it no room.
    // Presses show as a light tint: the default one is black, which cannot be seen on the camera's ink.
    CompositionLocalProvider(LocalContentColor provides Color.White) {
    Box(Modifier.fillMaxSize().background(Night)) {
        if (shortWindow()) Row(covered.fillMaxSize().navigationBarsPadding().displayCutoutPadding()) {
            picture(Modifier.weight(1f).fillMaxHeight().padding(8.dp))
            Column(Modifier.width(SidePanel).fillMaxHeight().statusBarsPadding().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                topBar(Modifier.fillMaxWidth())
                ModeRow(mode, enabled = !capturing) { mode = it }
                shutterRow()
            }
        } else Column(covered.fillMaxSize().navigationBarsPadding()) {
            topBar(Modifier.fillMaxWidth().statusBarsPadding())
            picture(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp))
            Spacer(Modifier.height(8.dp))
            ModeRow(mode, enabled = !capturing) { mode = it }
            Spacer(Modifier.height(10.dp))
            shutterRow()
            Spacer(Modifier.height(20.dp))
        }
    }
    }

    // ---- The shot in front of the person: frozen, scanned, straightened, then its result (capture-flow.html).
    val shot = stage
    if (shot != null) BoxWithConstraints(
        // Takes the touches: the camera is still underneath.
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } },
    ) {
        val density = LocalDensity.current
        val least = WindowInsets.statusBars.getTop(density) + with(density) { 72.dp.toPx() }
        // Until the title is measured: its two lines in the 1.6 em of Arabic, over the 72 dp left for them.
        val guess = least + with(density) { max(0f, (16.sp.toPx() + 12.sp.toPx()) * 1.6f + 24.dp.toPx() - 72.dp.toPx()) }
        // Then the title's real height and 8 dp under it: in large text the line under the name wraps, and must not touch the page.
        val top by animateFloatAsState(if (topHeight > 0) max(least, topHeight + with(density) { 8.dp.toPx() }) else guess, tween(Motion.MEDIUM, easing = Motion.Move), label = "top")
        val bottomSafe = WindowInsets.navigationBars.getBottom(density) + with(density) { 220.dp.toPx() }
        val panel by animateFloatAsState(if (panelHeight > 0) panelHeight.toFloat() else bottomSafe, tween(Motion.MEDIUM, easing = Motion.Move), label = "panel")
        val side = with(density) { 20.dp.toPx() }
        val area = Rect(side, top, constraints.maxWidth - side, max(top + 1f, constraints.maxHeight - panel - side))
        val label = stringResource(R.string.review_title)
        StagePicture(shot, area, stackPlace, Modifier.fillMaxSize().semantics { if (shot.settled) contentDescription = label })
        (shot.note ?: shot.status)?.let { text ->
            StageStatus(text, still, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (shortWindow()) 24.dp else 150.dp))
        }
        val r = review
        if (r != null && shot.settled && !cropping && !naming) {
            val looks by produceState(emptyList<Pair<ScanFilter, ImageBitmap>>(), r.clean) {
                value = attempt {
                    val small = ImageProcessor.capSize(r.clean, 280)
                    ScanFilter.entries.map { it to dressed(it, small, false).asImageBitmap() }
                }.orEmpty()
            }
            val edges = r.quad != null
            val viewed = scan.viewing
            val item = viewed?.let { scan.items().getOrNull(it) }
            val number = NumberFormat.getIntegerInstance(locale).format(
                if (viewed == null || item == null) (scan.slot?.takeIf { it.kind == Held.PAGES }?.at ?: shots) + 1 else if (item.kind == Held.PAGES) item.from + 1 else viewed + 1,
            )
            ResultControls(
                ResultInfo(
                    title = if (docId == null) scan.name ?: autoName else stringResource(R.string.cap_page_n, number), nameable = docId == null,
                    subtitle = stringResource(
                        when { !edges -> R.string.cap_whole; r.look == ScanFilter.MAGIC || r.look == ScanFilter.BW -> R.string.cap_fixed; else -> R.string.cap_fixed_plain }
                    ),
                    problem = when {
                        r.blurry -> ShotProblem.BLURRY
                        !edges && !r.placed && repo.settings.autoCrop -> ShotProblem.NO_EDGES
                        else -> ShotProblem.NONE
                    },
                    look = r.look, looks = looks, editable = r.mode != ScanMode.BOOK, textMode = r.mode == ScanMode.TEXT,
                    comparing = shot.compare != null, batch = r.mode == ScanMode.BATCH,
                    held = r.mode == ScanMode.ID || r.mode == ScanMode.LONG,
                    pager = viewed?.let { it + 1 to scan.items().size },
                    saveLabel = if (docId != null) stringResource(R.string.save)
                    else pluralStringResource(R.plurals.cap_save_pages, total, NumberFormat.getIntegerInstance(locale).format(total)),
                ),
                ResultActions(
                    close = { if (idle()) { if (scan.viewing != null) closeView() else askDrop = true } }, retake = { if (idle()) drop() }, crop = { if (idle()) cropping = true },
                    rotate = { if (idle()) rotatePage() else if (!finishing) turnsWanted = (turnsWanted + 1) % 4 },
                    text = { if (idle()) finish(After.TEXT) }, sign = { if (idle()) finish(After.SIGN) }, add = { if (idle()) addPage() },
                    save = { if (idle()) finish(After.DOCUMENT) }, look = { if (idle()) setLook(it) }, rename = { if (idle()) naming = true },
                    gallery = { if (idle()) toGallery() },
                    compare = { shot.compare = if (shot.compare == null) r.raw else null },
                    previous = { if (idle()) scan.viewing?.let { openShot(it - 1) } },
                    next = { if (idle()) scan.viewing?.let { openShot(it + 1) } },
                    remove = { if (idle()) askDrop = true },
                ),
                onTopHeight = { topHeight = it },
            ) { panelHeight = it }
        }
    }
    // Short work on the page (new corners, leaving for the text): the app's spinner.
    ProgressOverlay(editing || finishing)
    setting?.let { (found, answer) ->
        CornerEditor(
            found.file.path, found.quad, 0, load = { found.view ?: ImageProcessor.capSize(found.photo, EDITOR_SIDE) }, first = true, noneFound = found.quad == null,
            onCancel = { answer.complete(null); if (screen.sample && total == 0) vm.back() }, onApply = { answer.complete(it) },
        )
    }
    if (cropping) review?.let { r ->
        CornerEditor(
            r.pages.first().photo.path, r.quad, r.turns,
            load = { ImageProcessor.decodeUpright(context, Uri.fromFile(r.pages.first().photo), 1600) },
            onCancel = { cropping = false }, onApply = { setCorners(it) },
        )
    }
    AnimatedVisibility(
        addedShown, Modifier.fillMaxWidth().statusBarsPadding().padding(top = 64.dp),
        enter = fadeIn(tween(Motion.FAST)), exit = fadeOut(tween(Motion.FAST)),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.cap_added), style = txt(14, FontWeight.Medium, Color.White),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(DarkTile).padding(horizontal = 16.dp, vertical = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
    if (askDiscard) PickerSheet(
        pluralStringResource(R.plurals.cap_discard_q, total, NumberFormat.getIntegerInstance(locale).format(total)),
        onDismiss = { askDiscard = false },
        buttons = {
            SheetButton(stringResource(R.string.cap_discard)) { if (idle()) { askDiscard = false; leave() } }
            SheetButton(stringResource(R.string.cap_keep), primary = true) { askDiscard = false }
        },
    ) { Text(stringResource(R.string.cap_discard_body), style = txt(16, color = Sub)) }
    if (askDrop) PickerSheet(
        stringResource(R.string.drop_page_q), onDismiss = { askDrop = false },
        buttons = {
            SheetButton(stringResource(R.string.cap_discard)) {
                if (idle()) { askDrop = false; if (scan.viewing != null) removeViewed(retake = false) else drop() }
            }
            SheetButton(stringResource(R.string.drop_page_keep), primary = true) { askDrop = false }
        },
    ) { Text(stringResource(R.string.drop_page_body), style = txt(16, color = Sub)) }
    if (naming) NameDialog(stringResource(R.string.name_document), scan.name ?: autoName, { naming = false }) { scan.name = it; naming = false }
    if (allModes) PickerSheet(stringResource(R.string.cam_all_modes), onDismiss = { allModes = false }) {
        Column(Modifier.selectableGroup()) {
            for (m in ScanMode.entries) Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(RadiusElement))
                    .selectable(m == mode, role = Role.RadioButton) { mode = m; allModes = false }.padding(vertical = 8.dp).testTag("all_${m.name}"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(m.icon, null, tint = if (m == mode) Accent else Ink)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(m.label), style = txt(16, FontWeight.SemiBold, if (m == mode) Accent else Ink))
                    Text(stringResource(m.help), style = txt(14, color = Sub))
                }
                if (m == mode) Icon(Icons.Outlined.Check, null, tint = Accent)
            }
        }
    }

    if (sizesShown) PhotoSizeSheet(
        photoSizes, photoSize, phoneCamera(), onDismiss = { sizesShown = false },
        onPhone = { phoneChosen = true; repo.settings.phoneCamera = true; sizesShown = false },
    ) {
        // The largest is kept as "the largest", so it stays right on another phone.
        photoKey = if (it == photoSizes.first()) null else it.key
        repo.settings.photoSize = photoKey
        phoneChosen = false
        repo.settings.phoneCamera = false
        plain = false
        sizesShown = false
    }

    val code = qrValue
    if (code != null) {
        ModalBottomSheet(onDismissRequest = { qrValue = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card) {
            Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.code_found), style = txt(19, FontWeight.SemiBold))
                Text(code, style = txt(16).copy(textDirection = TextDirection.Content),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(RadiusContainer)).background(Ground).padding(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(stringResource(R.string.copy), Modifier.weight(1f)) {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("DocScan", code).apply {
                            // Android 13+ then shows no preview of the copied code (a Wi-Fi password, for example) on screen.
                            description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                        })
                        Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
                    }
                    SecondaryButton(stringResource(R.string.share), Modifier.weight(1f)) {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code), null))
                    }
                }
                PrimaryButton(stringResource(R.string.scan_another), Modifier.fillMaxWidth()) { qrValue = null }
            }
        }
    }
}

@Composable
private fun localMegapixels(size: PhotoSize): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale, size) { NumberFormat.getIntegerInstance(locale).format(size.megapixels) }
}

/** The HD button's list: the photo sizes this phone's camera has, the largest first. */
@Composable
internal fun PhotoSizeSheet(sizes: List<PhotoSize>, chosen: PhotoSize?, phone: Boolean, onDismiss: () -> Unit, onPhone: () -> Unit, onPick: (PhotoSize) -> Unit) =
    PickerSheet(stringResource(R.string.photo_quality), onDismiss = onDismiss) {
        // With large text the list is taller than a small phone.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PhotoSizeList(sizes, chosen, phone, onPhone, onPick)
            Text(stringResource(R.string.photo_quality_note), style = txt(14, color = Sub))
        }
    }

/** [phone]: the phone's own camera app is chosen, the last line of the list. */
@Composable
internal fun PhotoSizeList(sizes: List<PhotoSize>, chosen: PhotoSize?, phone: Boolean, onPhone: () -> Unit, onPick: (PhotoSize) -> Unit) {
    Column(Modifier.selectableGroup()) {
        sizes.forEachIndexed { i, s ->
            val name = stringResource(R.string.photo_mp, localMegapixels(s))
            PhotoSizeLine(
                if (i == 0) stringResource(R.string.photo_best, name) else name, if (s.full) stringResource(R.string.photo_full_sub) else null,
                !phone && s == chosen, Modifier.testTag("photo_size_$i"),
            ) { onPick(s) }
        }
        PhotoSizeLine(stringResource(R.string.photo_phone), stringResource(R.string.photo_phone_sub), phone, Modifier.testTag("photo_phone"), onPhone)
    }
}

@Composable
private fun PhotoSizeLine(name: String, about: String?, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Row(
    modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(RadiusElement))
        .selectable(on, role = Role.RadioButton, onClick = onClick).padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    Column(Modifier.weight(1f)) {
        Text(name, style = txt(16, FontWeight.SemiBold, if (on) Accent else Ink))
        if (about != null) Text(about, style = txt(14, color = Sub))
    }
    if (on) Icon(Icons.Outlined.Check, null, tint = Accent)
}

/** The modes in a row, the chosen one in the middle: a tap or a swipe along the row changes it. */
@Composable
internal fun ModeRow(mode: ScanMode, enabled: Boolean = true, onMode: (ScanMode) -> Unit) {
    val context = LocalContext.current
    val scroll = rememberScrollState()
    val widths = remember { mutableStateMapOf<ScanMode, Int>() }
    val gap = with(LocalDensity.current) { 2.dp.roundToPx() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // From the widths alone, so it holds while the row moves and in both directions. The empty half
        // screen before the first mode puts that one in the middle when nothing is scrolled.
        val before = ScanMode.entries.take(mode.ordinal)
        val to = if (ScanMode.entries.all { it in widths }) before.sumOf { widths.getValue(it) + gap } + widths.getValue(mode) / 2 else null
        LaunchedEffect(to, constraints.maxWidth) {
            if (to == null) return@LaunchedEffect
            if (Motion.reduced(context)) scroll.scrollTo(to) else scroll.animateScrollTo(to)
        }
        Row(
            Modifier.horizontalScroll(scroll).padding(horizontal = maxWidth / 2).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (m in ScanMode.entries) {
                val on = m == mode
                // Drawn 36 dp tall, touched over 48 dp; read out as tabs, the current one selected.
                Box(
                    Modifier.height(48.dp).clip(RoundedCornerShape(50)).testTag("mode_${m.name}")
                        .onSizeChanged { widths[m] = it.width }
                        .selectable(selected = on, enabled = enabled, role = Role.Tab) { onMode(m) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.Transparent).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(stringResource(m.label), style = txt(14, FontWeight.SemiBold, if (on) Ink else Color(0xFFC3CCD2)), maxLines = 1) }
                }
            }
        }
    }
}

/** Steadiness meter (design 4.3): five rising bars, [level] of them lit. */
@Composable
private fun SteadyMeter(level: Int) {
    val label = stringResource(R.string.cam_steadiness, level, 5)
    Row(
        Modifier.height(20.dp).semantics { contentDescription = label }.testTag("steady_meter"),
        verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (i in 0 until 5) {
            Box(
                Modifier.width(6.dp).height((8 + i * 3).dp).clip(RoundedCornerShape(2.dp))
                    .background(if (i < level) OnDarkSuccess else Color(0x4DFFFFFF)),
            )
        }
    }
}

/** A control drawn smaller than a finger whose touch area is still at least 48 dp. */
@Composable
private fun TouchTarget(
    shape: Shape, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(shape).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center, content = content,
    )
}
