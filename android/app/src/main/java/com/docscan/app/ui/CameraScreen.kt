package com.docscan.app.ui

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
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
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
import androidx.compose.material3.CircularProgressIndicator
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
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.io.File
import java.text.NumberFormat
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class ScanMode(val label: Int, val help: Int) {
    DOCUMENT(R.string.mode_document, R.string.help_document),
    TEXT(R.string.mode_text, R.string.help_text),
    BOOK(R.string.mode_book, R.string.help_book),
    ID(R.string.mode_id, R.string.help_id),
    QR(R.string.mode_qr, R.string.help_qr),
    LONG(R.string.mode_long, R.string.help_long),
}

private class Frame(val luma: IntArray, val w: Int, val h: Int)

/**
 * A finished shot waiting for the person. [clean]: the page straightened, cleaned and upright, before
 * any look. [quad] and [turns]: where the page is on the photo and how it was turned.
 */
internal class Review(
    val pages: List<NewPage>,
    val clean: Bitmap,
    val quad: Quad?,
    val turns: Int,
    val look: ScanFilter,
    val blurry: Boolean,
    val mode: ScanMode,
    /** The person set the corners themselves, the whole photo included: no warning about edges then. */
    val placed: Boolean = false,
) {
    fun with(
        pages: List<NewPage> = this.pages, clean: Bitmap = this.clean, quad: Quad? = this.quad,
        turns: Int = this.turns, look: ScanFilter = this.look,
        placed: Boolean = this.placed,
    ) = Review(pages, clean, quad, turns, look, blurry, mode, placed)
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
    /** The look picked on one page is used for the next ones too. */
    var chosenLook by mutableStateOf<ScanFilter?>(null)
    /** The pages are on their way into the open document, or to their text. */
    var finishing by mutableStateOf(false)

    /** Puts the page of the result screen with the kept ones. */
    fun keepReview() {
        val r = review ?: return
        review = null
        pages += r.pages
        used(r.mode)
    }

    fun used(mode: ScanMode) { if (mode !in usedModes) usedModes += mode }
}

/** The page cut out of the photo [file], the camera's own file. The photo itself is not held: it can be 50 MB. */
private class Cut(
    val file: File, override val photoAspect: Float, override val quad: Quad?, override val page: Bitmap, val blurry: Boolean,
) : CutPage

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
private const val PHOTO_WAIT_MS = 20_000L
/** Behind the controls on the camera picture: white text stays readable (7:1) even over white paper. */
private val CameraPill = Color(0xA6000000)

/**
 * What the live analyser remembers between frames (main thread only), and what a shot resets.
 * Thresholds are for the small grey frame (about 240 px on the long side), grey levels 0..255.
 */
private class AutoWatch {
    var last: Quad? = null
    var stable = 0
    var lost = 0
    var armed = true
    var lastShot: Quad? = null
    /** Sharpness of the scene: the best recent Laplacian variance, decaying so a new scene takes over. */
    var best = 0.0
    // Book page turns: motion (a hand turning the page), then stillness, then a page different from the last shot.
    var motionSeen = false
    var still = 0
    var sig: IntArray? = null
    var shotSig: IntArray? = null
    var mode: ScanMode? = null
    // Focus and exposure on the page.
    var focusQuad: Quad? = null
    var focusTime = 0L
    var focusHoldUntil = 0L

    /** A shot was taken (by hand or by itself): remember this page so a book spread is never shot twice. */
    fun shot(q: Quad?, m: ScanMode) {
        armed = false; lastShot = q; stable = 0; motionSeen = false; still = 0
        if (m == ScanMode.BOOK) shotSig = sig
    }

    companion object {
        /** Outline settled enough to aim focus at it. */
        const val FOCUS_STABLE = 3
        /** Re-aim focus when a corner moved more than this (share of the frame), at most once per [FOCUS_GAP_MS]. */
        const val FOCUS_MOVE = 0.10f
        const val FOCUS_GAP_MS = 1000L
        /** A tap on the preview keeps its focus point this long before the page takes over again. */
        const val TAP_HOLD_MS = 3000L
        /** Frames of a still outline before auto-capture (the model runs a few frames a second). */
        const val STABLE_FRAMES = 4
        /** Per-frame decay of the scene's best sharpness (about half in 1.5 s at 15 frames a second). */
        const val BEST_DECAY = 0.97
        /** Auto-capture with "wait for sharp": this share of the scene's best sharpness, or more. */
        const val SHARP_ENOUGH = 0.8
        /** Mean grey change between frames: above this something moved (a page turning). */
        const val MOTION_DIFF = 16.0
        /** Below this the picture is still; [STILL_FRAMES] such frames in a row before a book shot. */
        const val STILL_DIFF = 7.0
        const val STILL_FRAMES = 4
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


@OptIn(ExperimentalGetImage::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CameraScreen(docId: Long?, vm: AppViewModel) {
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
    LaunchedEffect(Unit) { if (!granted) askPermission.launch(Manifest.permission.CAMERA) }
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
        if (old == null) CameraScan(vm.screen).also { vm.scan = it; vm.saveSession = null }
        else old.also {
            it.review?.let { r -> it.lastThumb = ImageProcessor.capSize(r.clean, 200).asImageBitmap() }
            it.keepReview()
        }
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
            KeptScan(docId, (scan.usedModes + listOfNotNull(r?.mode)).distinct().map { it.name }, scan.pages + r?.pages.orEmpty())
        }.collect { kept -> withContext(Dispatchers.IO) { runCatching { KeptScan.write(repo.captureDir(), kept) } } }
    }

    var mode by remember { mutableStateOf(ScanMode.DOCUMENT) }
    var auto by remember { mutableStateOf(repo.settings.autoCapture) }
    var torch by remember { mutableStateOf(false) }
    var quad by remember { mutableStateOf<Quad?>(null) }
    var frameAspect by remember { mutableStateOf(0.75f) }
    var capturing by remember { mutableStateOf(false) }
    var finishing by scan::finishing
    // The shot on screen: its animation, then its result (CaptureStage, CaptureResult).
    val still = remember { Motion.reduced(context) }
    var stage by remember { mutableStateOf<CaptureStage?>(null) }
    var shotJob by remember { mutableStateOf<Job?>(null) }
    var lookJob by remember { mutableStateOf<Job?>(null) }
    var cropping by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    // A save that was already running when this screen was built again goes on in its sheet.
    var saving by remember { mutableStateOf(vm.saveSession?.let { it.working || it.docId != null } == true) }
    var chosenLook by scan::chosenLook
    var stackPlace by remember { mutableStateOf<Rect?>(null) }
    var panelHeight by remember { mutableIntStateOf(0) }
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
    val total = pages.size + (review?.pages?.size ?: 0) + (idShots.size + 1) / 2 + (if (longShots.isEmpty()) 0 else 1)
    // Capture quality (design 4.3, 4.4): steadiness meter, focus ring, book page-turn hint.
    val waitSharp = remember { repo.settings.waitForSharp }
    val bookTurn = remember { repo.settings.bookAutoTurn }
    val watch = remember { AutoWatch() }
    var steady by remember { mutableIntStateOf(0) }
    var bookWaiting by remember { mutableStateOf(false) }
    var focusRing by remember { mutableStateOf<Offset?>(null) }
    var focusTick by remember { mutableIntStateOf(0) }

    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val ratio = remember { ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build() }
    val imageCapture = remember {
        // About 12 million pixels: all the detail paper has, without the long wait of a 50 MP photo.
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setJpegQuality(95)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(ResolutionStrategy(Size(4160, 3120), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                    .build()
            ).build()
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
    val executor = remember { Executors.newSingleThreadExecutor() }
    val barcodes = remember { BarcodeScanning.getClient() }
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }

    // ---- Capture and processing

    /** Finds the page on the photo and cuts it out. Quick, so the straightened page shows early. */
    fun cutOut(file: File, liveQuad: Quad?, shotMode: ScanMode): Cut? {
        val settings = repo.settings
        val side = when (shotMode) {
            ScanMode.DOCUMENT, ScanMode.TEXT -> VIEW_PHOTO_SIDE
            // The cut-out page itself is what gets saved. Cards and long pages keep several at once in memory.
            ScanMode.BOOK -> ImageProcessor.fullSide
            else -> min(2600, ImageProcessor.fullSide)
        }
        val photo = ImageProcessor.decodeUpright(context, Uri.fromFile(file), side) ?: return null
        // The page outline only with Auto-crop on, like imported photos: the corner model first
        // (when sure), else the live outline. Off: the whole photo is the page.
        val q = if (settings.autoCrop) PageModel.detect(context, photo, liveQuad) else null
        val blurry = runCatching { Sharpness.isBlurry(photo, q) }.getOrDefault(false)
        val page = when (shotMode) {
            ScanMode.DOCUMENT, ScanMode.TEXT -> ImageProcessor.capSize(Geometry.warp(photo, q, VIEW_SIDE), VIEW_SIDE)
            else -> Geometry.warp(photo, q)
        }
        val aspect = photo.width.toFloat() / photo.height
        if (page !== photo) photo.recycle()
        return Cut(file, aspect, q, page, blurry)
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

    /** Cleans the page, turns it upright and gives it its look. The slow part, done behind the light. */
    fun finishPage(cut: Cut, shotMode: ScanMode): Finished {
        val settings = repo.settings
        fun small(b: Bitmap) = ImageProcessor.capSize(b, 200)
        when (shotMode) {
            ScanMode.DOCUMENT, ScanMode.TEXT -> {
                var clean = cleaned(cut.page)
                // Upright now, so the result shows it upright. The page is saved with this turn and is
                // never turned again by itself.
                val t = if (settings.autoRotate) runCatching { OcrEngine.get(context).uprightTurns(clean) }.getOrNull() else null
                val turns = (t ?: 0) % 4
                if (turns != 0) clean = ImageProcessor.rotate(clean, turns * 90f)
                val look = startLook(clean)
                val shown = dressed(look, clean, cut.blurry)
                val page = NewPage(cut.file, cut.quad, rotation = turns, soft = cut.blurry, look = look, placed = t != null)
                return Finished(
                    turns, if (turns == 0) cut.page else ImageProcessor.rotate(cut.page, turns * 90f), shown,
                    Review(listOf(page), clean, cut.quad, turns, look, cut.blurry, shotMode), null, small(shown),
                )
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
                    Review(ordered.map { NewPage(photo, it, soft = cut.blurry, look = look) }, clean, cut.quad, 0, look, cut.blurry, shotMode), null, small(shown),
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

    fun capture() {
        if (capturing || finishing || saving || stage != null || mode == ScanMode.QR || camera == null) return
        capturing = true
        val shotMode = mode
        val liveQuad = quad
        // Auto-capture and the sides of an ID card or long page go on by themselves; a page taken by hand waits.
        val stays = !auto && shotMode != ScanMode.ID && shotMode != ScanMode.LONG
        watch.shot(liveQuad, shotMode)
        tick()
        val s = CaptureStage(still).also {
            it.frozen = runCatching { previewView.bitmap }.getOrNull()
            it.live = liveQuad
            it.frameAspect = frameAspect
        }
        stage = s
        val file = File(repo.captureDir(), UUID.randomUUID().toString() + "-raw.jpg")
        val photo = CompletableDeferred<File?>()
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(), mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) { if (!photo.complete(file)) file.delete() }
                override fun onError(exception: ImageCaptureException) { photo.complete(null) }
            },
        )
        shotJob = scope.launch {
            var kept = false
            var made: Finished? = null
            try {
                val cut = async {
                    // A camera that never answers (another app took it) must not keep the light running.
                    val taken = withTimeoutOrNull(PHOTO_WAIT_MS) { photo.await() }
                    if (taken == null) photo.complete(null) // a photo that still comes is deleted above
                    taken?.let { f -> attempt { cutOut(f, liveQuad, shotMode) } }
                }
                val done = async { cut.await()?.let { c -> attempt { finishPage(c, shotMode) } } }
                val shown = s.play(cut, done)
                val result = if (shown) done.await() else null
                if (result == null) {
                    tick(ok = false)
                    Toast.makeText(context, R.string.camera_error, Toast.LENGTH_SHORT).show()
                    stage = null
                    return@launch
                }
                made = result
                val r = result.review
                if (stays && r != null) {
                    kept = true
                    review = r
                    s.settle()
                } else {
                    // It lands on the stack by itself and the camera goes on.
                    delay(if (auto) 650 else 250)
                    s.flyAway()
                    kept = true
                    scan.used(shotMode)
                    lastThumb = result.thumb.asImageBitmap()
                    if (r != null) pages += r.pages
                    result.single?.let { if (shotMode == ScanMode.ID) idShots.add(it) else longShots.add(it) }
                    stage = null
                    added++
                }
            } finally {
                photo.cancel()
                if (!kept) { file.delete(); made?.review?.pages?.forEach { it.photo.delete() } }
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

    /** Focus and exposure on a view point (design 4.3), with the focus ring shown there briefly. */
    fun focusAt(p: Offset) {
        val cam = camera ?: return
        if (previewView.width == 0 || previewView.height == 0) return
        val point = previewView.meteringPointFactory.createPoint(p.x, p.y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(5, TimeUnit.SECONDS).build()
        runCatching { cam.cameraControl.startFocusAndMetering(action) }
        focusRing = p
        focusTick++
    }

    /** [mode] was used for a kept page or the one on the result screen. */
    fun used(mode: ScanMode) = mode in usedModes || review?.mode == mode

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
    suspend fun allPages(): List<NewPage> = pages.toList() + review?.pages.orEmpty() + joined()

    /** Leaves the camera with everything captured: into the open document, or on to the text. A failed save stays here. */
    fun finish(openText: Boolean = used(ScanMode.TEXT)) {
        if (finishing) return
        finishing = true
        vm.addCaptured(
            docId, capturedTags(), openText,
            onFailed = { scan.finishing = false; Toast.makeText(context, R.string.save_sheet_failed, Toast.LENGTH_LONG).show() },
        ) { allPages() }
    }

    /** False while the page is worked on or saved: its photo and corners must not change or go away then. */
    fun idle() = !editing && !finishing && !saving

    /** New documents are named and saved in the Save sheet; pages for an open document go straight into it. */
    fun save() { if (docId != null) finish() else saving = true }

    fun drop() {
        lookJob?.cancel()
        review?.pages?.map { it.photo }?.distinct()?.forEach { it.delete() }
        review = null
        stage = null
    }

    /** Keeps the page and goes back to the camera: it flies onto the stack. */
    fun addPage() {
        if (review == null) return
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
        review = r.with(look = look, pages = r.pages.map { it.copy(look = look) })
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
        scope.launch {
            try {
                lookJob?.cancelAndJoin()
                val turned = attempt { ImageProcessor.rotate(r.clean, 90f).let { it to dressed(r.look, it, r.blurry) } }
                if (turned == null) { editFailed(); return@launch }
                stage?.turn(turned.second)
                val turns = (r.turns + 1) % 4
                review = r.with(clean = turned.first, turns = turns, pages = r.pages.map { it.copy(rotation = turns, placed = true) })
            } finally { editing = false }
        }
    }

    fun setCorners(q: Quad?) {
        val r = review ?: return
        cropping = false
        editing = true
        scope.launch {
            try {
                lookJob?.cancelAndJoin()
                val next = attempt {
                    val photo = ImageProcessor.decodeUpright(context, Uri.fromFile(r.pages.first().photo), VIEW_PHOTO_SIDE) ?: return@attempt null
                    val clean = ImageProcessor.rotate(cleaned(ImageProcessor.capSize(Geometry.warp(photo, q, VIEW_SIDE), VIEW_SIDE)), r.turns * 90f)
                    clean to dressed(r.look, clean, r.blurry)
                }
                if (next == null) { editFailed(); return@launch }
                review = r.with(clean = next.first, quad = q, placed = true, pages = r.pages.map { it.copy(quad = q) })
                stage?.show(next.second)
            } finally { editing = false }
        }
    }

    var askDiscard by remember { mutableStateOf(false) }
    fun leave() {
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
            review != null -> drop()
            stage != null -> { shotJob?.cancel(); stage = null }
            else -> cancel()
        }
    }
    LaunchedEffect(added) { if (added > 0) { addedShown = true; delay(1700); addedShown = false } }

    // ID card mode finishes by itself after the back side, of every card.
    LaunchedEffect(idShots.size) { if (idShots.isNotEmpty() && idShots.size % 2 == 0 && mode == ScanMode.ID) save() }
    // Text mode: one shot, then straight to its text.
    LaunchedEffect(usedModes.size, pages.size, stage == null) { if (mode == ScanMode.TEXT && ScanMode.TEXT in usedModes && pages.isNotEmpty() && stage == null) finish() }

    // ---- Live analysis: page outline + auto capture, or QR codes

    val modeNow by rememberUpdatedState(mode)
    val autoNow by rememberUpdatedState(auto)
    val qrShowing by rememberUpdatedState(qrValue != null)
    val captureNow by rememberUpdatedState({ capture() })
    val reviewing by rememberUpdatedState(stage != null || saving || finishing || askDiscard)
    // While a shot is being processed the analyser stands aside: the photo's own work (decode, corner model,
    // clean-up) needs the memory and the model, and a frame analysed meanwhile is never used.
    val busyShooting by rememberUpdatedState(capturing)
    DisposableEffect(granted) {
        if (!granted) return@DisposableEffect onDispose { }
        var prevLuma: IntArray? = null // analyser thread only
        var finder: PageSearch.Live? = null // analyser thread only
        analysis.setAnalyzer(executor) { proxy ->
            val m = modeNow
            if (reviewing || busyShooting) { proxy.close(); return@setAnalyzer }
            if (m == ScanMode.QR) {
                val media = proxy.image
                if (media == null || qrShowing) { proxy.close(); return@setAnalyzer }
                barcodes.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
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
            val sig = if (q != null && m == ScanMode.BOOK) Sharpness.pageSignature(frame.luma, frame.w, frame.h, q) else null
            mainExecutor.execute {
                val w = watch
                quad = q
                frameAspect = frame.w.toFloat() / frame.h
                if (w.mode != m) { w.mode = m; w.shotSig = null; w.motionSeen = false; w.best = 0.0 }
                w.still = if (motion < AutoWatch.STILL_DIFF) w.still + 1 else 0
                if (motion > AutoWatch.MOTION_DIFF) w.motionSeen = true
                w.sig = sig
                if (q == null) {
                    w.stable = 0
                    if (++w.lost >= 2) w.motionSeen = true
                    if (w.lost >= 3) { w.armed = true; w.best = 0.0 }
                    steady = 0
                } else {
                    w.lost = 0
                    val prevQ = w.last
                    // A held outline is not a new look, so it does not count towards auto-capture.
                    w.stable = if (prevQ != null && maxDelta(q, prevQ) < 0.03f) w.stable + (if (held) 0 else 1) else 0
                    val shotQ = w.lastShot
                    if (shotQ != null && maxDelta(q, shotQ) > 0.12f) w.armed = true
                    // Sharpness against this scene's recent best, so it compares across phones and pages.
                    w.best = if (prevQ == null || maxDelta(q, prevQ) > 0.10f) sharp else max(sharp, w.best * AutoWatch.BEST_DECAY)
                    val ratio = if (w.best > 0) sharp / w.best else 0.0
                    val sharpOk = !waitSharp || ratio >= AutoWatch.SHARP_ENOUGH
                    val stableLevel = min(5, w.stable * 5 / AutoWatch.STABLE_FRAMES)
                    val sharpLevel = if (waitSharp) ((ratio - 0.4) / 0.4 * 5).toInt().coerceIn(0, 5) else 5
                    steady = min(stableLevel, sharpLevel)
                    // Focus and exposure on the page's centre once the outline settles; again when it moves.
                    val now = SystemClock.uptimeMillis()
                    val fq = w.focusQuad
                    if (w.stable >= AutoWatch.FOCUS_STABLE && now >= w.focusHoldUntil &&
                        now - w.focusTime >= AutoWatch.FOCUS_GAP_MS && (fq == null || maxDelta(q, fq) > AutoWatch.FOCUS_MOVE)
                    ) {
                        val cx = (q.c[0] + q.c[2] + q.c[4] + q.c[6]) / 4f
                        val cy = (q.c[1] + q.c[3] + q.c[5] + q.c[7]) / 4f
                        w.focusQuad = q; w.focusTime = now
                        focusAt(frameToView(cx, cy))
                    }
                    // Book with page turns: after a shot, wait for motion, then stillness, then a different spread.
                    val bookAuto = m == ScanMode.BOOK && bookTurn
                    val ready = if (bookAuto && w.shotSig != null) {
                        sig != null && w.motionSeen && w.still >= AutoWatch.STILL_FRAMES && Sharpness.pageChanged(w.shotSig, sig)
                    } else w.armed
                    if (autoNow && ready && w.stable >= AutoWatch.STABLE_FRAMES && sharpOk && m != ScanMode.LONG && !capturing) {
                        captureNow()
                    }
                }
                bookWaiting = autoNow && m == ScanMode.BOOK && bookTurn && w.shotSig != null
                w.last = q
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
            if (camera == null) Toast.makeText(context, R.string.camera_error, Toast.LENGTH_LONG).show()
        }, mainExecutor)
        onDispose {
            left = true
            analysis.clearAnalyzer()
            runCatching { future.get().unbindAll() }
        }
    }
    DisposableEffect(Unit) { onDispose { executor.shutdown(); barcodes.close() } }
    // Turning the phone does not restart the screen (captured pages stay), so tell the camera which way is up.
    LaunchedEffect(LocalConfiguration.current.orientation) {
        view.display?.rotation?.let { imageCapture.targetRotation = it; analysis.targetRotation = it }
    }
    // From one side straight to the other (landscape to reverse landscape) the orientation stays the same.
    DisposableEffect(Unit) {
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
    LaunchedEffect(mode) { quad = null; steady = 0 }
    // The focus ring shows briefly where focus was set.
    LaunchedEffect(focusTick) { if (focusTick > 0) { delay(1200); focusRing = null } }

    // ---- Layout (design: Scanner.dc.html)

    Box(Modifier.fillMaxSize().background(Night)) {
        if (granted) {
            AndroidView({ previewView }, Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                val q = quad ?: return@Canvas
                if (mode == ScanMode.QR) return@Canvas
                val vw = size.width; val vh = size.height
                val dw: Float; val dh: Float
                if (vw / vh > frameAspect) { dw = vw; dh = vw / frameAspect } else { dh = vh; dw = vh * frameAspect }
                val ox = (vw - dw) / 2; val oy = (vh - dh) / 2
                val pts = (0 until 4).map { Offset(ox + q.c[it * 2] * dw, oy + q.c[it * 2 + 1] * dh) }
                val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                // White under blue, so the outline reads on a light and on a dark desk.
                drawPath(path, OutlineBlue.copy(alpha = 0.18f))
                drawPath(path, Color.White, style = Stroke(6.dp.toPx(), join = StrokeJoin.Round))
                drawPath(path, OutlineBlue, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
                if (mode == ScanMode.BOOK) {
                    val top = Offset((pts[0].x + pts[1].x) / 2, (pts[0].y + pts[1].y) / 2)
                    val bottom = Offset((pts[3].x + pts[2].x) / 2, (pts[3].y + pts[2].y) / 2)
                    // The spine guide, dashed (design 4.4).
                    val dash = 6.dp.toPx()
                    drawLine(Accent, top, bottom, 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
                }
                handles(FloatArray(8) { if (it % 2 == 0) pts[it / 2].x else pts[it / 2].y })
            }
            // Tap to focus; the focus ring (design 4.3) where focus was last set.
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTapGestures { p ->
                        watch.focusHoldUntil = SystemClock.uptimeMillis() + AutoWatch.TAP_HOLD_MS
                        watch.focusQuad = null
                        focusAt(p)
                    }
                },
            ) {
                val p = focusRing ?: return@Canvas
                if (mode == ScanMode.QR) return@Canvas
                drawCircle(Color.White, 34.dp.toPx(), p, style = Stroke(2.dp.toPx()))
                drawCircle(Color.White, 3.dp.toPx(), p)
            }
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.camera_permission), style = txt(15, color = Color.White), textAlign = TextAlign.Center)
                PillButton(stringResource(R.string.allow_camera)) { askPermission.launch(Manifest.permission.CAMERA) }
            }
        }

        // With a shot on screen the controls are covered: a screen reader must not find them either.
        val covered = if (stage != null) Modifier.clearAndSetSemantics { } else Modifier
        // On a phone held sideways the panel stands at the side: along the bottom it would hide the page.
        val short = shortWindow()
        // Top bar
        Row(
            covered.padding(end = if (short) SidePanel else 0.dp).fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Drawn at the design's sizes (40 and 44 dp); each one is touched over 48 dp.
            TouchTarget(RoundedCornerShape(50), onClick = { cancel() }) {
                Box(
                    Modifier.height(40.dp).clip(RoundedCornerShape(50)).background(CameraPill).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.cancel), style = txt(15, FontWeight.Medium, Color.White)) }
            }
            Spacer(Modifier.weight(1f))
            TouchTarget(CircleShape, Modifier.semantics { toggleableState = ToggleableState(torch) }, onClick = { torch = !torch }) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(if (torch) Color.White else CameraPill),
                    contentAlignment = Alignment.Center,
                ) { Icon(if (torch) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff, stringResource(R.string.flash), tint = if (torch) Ink else Color.White) }
            }
            Spacer(Modifier.width(6.dp))
            TouchTarget(RoundedCornerShape(50), onClick = { auto = !auto; repo.settings.autoCapture = auto }) {
                Box(
                    Modifier.height(44.dp).clip(RoundedCornerShape(50)).background(if (auto) Color.White else CameraPill).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(if (auto) R.string.auto else R.string.manual), style = txt(14, FontWeight.SemiBold, if (auto) Ink else Color.White)) }
            }
        }

        // Bottom panel
        Column(
            (if (short) covered.align(Alignment.CenterEnd).width(SidePanel).fillMaxHeight() else covered.align(Alignment.BottomCenter).fillMaxWidth())
                .background(Color(0xEB0B0D10)).navigationBarsPadding()
                .then(if (short) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(top = 18.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
        ) {
            // Hint pill; with a page in view, the steadiness meter (design 4.3) or the page-turn hint (design 4.4).
            val pageModes = mode == ScanMode.DOCUMENT || mode == ScanMode.TEXT || mode == ScanMode.BOOK
            val turnHint = pageModes && bookWaiting && mode == ScanMode.BOOK
            val meter = pageModes && (quad != null || turnHint)
            val hint = when {
                mode == ScanMode.QR -> stringResource(R.string.hint_qr)
                mode == ScanMode.ID -> stringResource(if (idShots.size % 2 == 0) R.string.hint_id_front else R.string.hint_id_back)
                mode == ScanMode.LONG -> stringResource(R.string.hint_long, longShots.size + 1)
                turnHint -> stringResource(R.string.cam_turn_page)
                quad == null -> stringResource(R.string.hint_searching)
                auto -> stringResource(R.string.cam_hold_steady)
                else -> stringResource(R.string.hint_tap)
            }
            val hintSub = when {
                turnHint -> stringResource(R.string.cam_turn_page_sub)
                meter && auto && waitSharp -> stringResource(R.string.cam_steady_sub)
                else -> null
            }
            Column(
                Modifier.offset(y = (-6).dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("hint_pill"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (meter) 10.dp else 8.dp),
                ) {
                    if (meter) SteadyMeter(if (turnHint && quad == null) 0 else steady)
                    else Box(Modifier.size(8.dp).clip(CircleShape).background(if (quad != null || mode == ScanMode.LONG || mode == ScanMode.QR) Color(0xFF4ADE80) else Faint))
                    Text(hint, style = txt(13, FontWeight.Medium, Color.White))
                }
                if (hintSub != null) Text(hintSub, style = txt(12, color = Color(0xFFC7CBD3)), textAlign = TextAlign.Center)
            }
            // Mode tabs: drawn 34 dp tall, touched over 48 dp; read out as tabs, the current one selected.
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (m in ScanMode.entries) {
                    val on = m == mode
                    Box(
                        Modifier.height(48.dp).clip(RoundedCornerShape(50)).testTag("mode_${m.name}")
                            .selectable(selected = on, role = Role.Tab) { mode = m },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.height(34.dp).clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.Transparent)
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(stringResource(m.label), style = txt(13, FontWeight.SemiBold, if (on) Ink else Color(0xFFC7CBD3))) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                // Captured stack
                // The count in this language's digits (Arabic-Indic in Arabic).
                val shotsText = remember(shots, locale) { NumberFormat.getIntegerInstance(locale).format(shots) }
                Box(
                    Modifier.size(56.dp, 72.dp).onGloballyPositioned { stackPlace = it.boundsInRoot() }
                        .clickable(enabled = shots > 0 && stage == null, role = Role.Button) { save() },
                ) {
                    // Like a stack of photos: a new page flies onto it.
                    if (shots > 0) {
                        Box(Modifier.offset(6.dp, 0.dp).size(48.dp, 64.dp).rotate(6f).clip(RoundedCornerShape(RadiusInner)).background(Color(0xFFDADDE3)))
                        Box(Modifier.offset(2.dp, 4.dp).size(48.dp, 64.dp).rotate(-3f).clip(RoundedCornerShape(RadiusInner)).background(Color(0xFFECEEF1)))
                        Box(Modifier.offset(4.dp, 6.dp).size(48.dp, 64.dp).clip(RoundedCornerShape(RadiusInner)).background(Color.White)) {
                            lastThumb?.let { Image(it, pluralStringResource(R.plurals.captured_review, shots, shotsText), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(6.dp, (-8).dp).size(22.dp).clip(CircleShape).background(Accent),
                            contentAlignment = Alignment.Center,
                        ) { Text(shotsText, style = txt(12, FontWeight.Bold, Color.White), modifier = Modifier.testTag("shot_count")) }
                    }
                }
                Spacer(Modifier.weight(1f))
                // Shutter
                val shutterLabel = stringResource(if (mode == ScanMode.BOOK) R.string.capture_spread else R.string.capture_page)
                Box(
                    Modifier.testTag("shutter").size(78.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape)
                        .semantics { contentDescription = shutterLabel }
                        .clickable(enabled = mode != ScanMode.QR && !capturing, role = Role.Button) { capture() }.padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(if (mode == ScanMode.QR) Color(0x55FFFFFF) else Color.White))
                }
                Spacer(Modifier.weight(1f))
                TouchTarget(RoundedCornerShape(50), Modifier.testTag("camera_done"), enabled = shots > 0 && !capturing, onClick = { if (used(ScanMode.TEXT)) finish() else save() }) {
                    Box(
                        Modifier.size(64.dp, 44.dp).clip(RoundedCornerShape(50)).background(if (shots > 0) Accent else Color(0x33FFFFFF)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (finishing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text(stringResource(R.string.done), style = txt(15, FontWeight.SemiBold, Color.White))
                    }
                }
            }
            Text(stringResource(mode.help), style = txt(12, color = Faint), textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
        }
    }

    // ---- The shot in front of the person: frozen, scanned, straightened, then its result (capture-flow.html).
    val shot = stage
    if (shot != null) BoxWithConstraints(
        // Takes the touches: the camera is still underneath.
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } },
    ) {
        val density = LocalDensity.current
        val top = WindowInsets.statusBars.getTop(density) + with(density) { 72.dp.toPx() }
        val bottomSafe = WindowInsets.navigationBars.getBottom(density) + with(density) { 220.dp.toPx() }
        val panel by animateFloatAsState(if (panelHeight > 0) panelHeight.toFloat() else bottomSafe, tween(Motion.MEDIUM, easing = Motion.Move), label = "panel")
        val side = with(density) { 20.dp.toPx() }
        val area = Rect(side, top, constraints.maxWidth - side, max(top + 1f, constraints.maxHeight - panel - side))
        val label = stringResource(R.string.review_title)
        StagePicture(shot, area, stackPlace, Modifier.fillMaxSize().semantics { if (shot.settled) contentDescription = label })
        shot.status?.let { text ->
            StageStatus(text, still, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (shortWindow()) 24.dp else 150.dp))
        }
        val r = review
        if (r != null && shot.settled && !cropping) {
            val looks by produceState(emptyList<Pair<ScanFilter, ImageBitmap>>(), r.clean) {
                value = attempt {
                    val small = ImageProcessor.capSize(r.clean, 280)
                    ScanFilter.entries.map { it to dressed(it, small, false).asImageBitmap() }
                }.orEmpty()
            }
            val edges = r.quad != null
            val number = remember(shots, locale) { NumberFormat.getIntegerInstance(locale).format(shots + 1) }
            ResultControls(
                ResultInfo(
                    title = stringResource(R.string.cap_page_n, number),
                    subtitle = stringResource(
                        when { !edges -> R.string.cap_whole; r.look == ScanFilter.MAGIC || r.look == ScanFilter.BW -> R.string.cap_fixed; else -> R.string.cap_fixed_plain }
                    ),
                    problem = when {
                        r.blurry -> ShotProblem.BLURRY
                        !edges && !r.placed && repo.settings.autoCrop -> ShotProblem.NO_EDGES
                        else -> ShotProblem.NONE
                    },
                    look = r.look, looks = looks, editable = r.mode != ScanMode.BOOK, textMode = r.mode == ScanMode.TEXT,
                    saveLabel = if (docId != null) stringResource(R.string.save)
                    else pluralStringResource(R.plurals.cap_save_pages, total, NumberFormat.getIntegerInstance(locale).format(total)),
                ),
                ResultActions(
                    close = { if (idle()) drop() }, retake = { if (idle()) drop() }, crop = { if (idle()) cropping = true }, rotate = { if (idle()) rotatePage() },
                    text = { if (idle()) finish(openText = true) }, add = { if (idle()) addPage() }, save = { if (idle()) save() }, look = { if (idle()) setLook(it) },
                ),
            ) { panelHeight = it }
        }
    }
    // Short work on the page (new corners, leaving for the text): the app's spinner.
    ProgressOverlay(editing || finishing)
    if (cropping) review?.let { r ->
        CornerEditor(
            r.pages.first().photo.path, r.quad,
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
    ) { Text(stringResource(R.string.cap_discard_body), style = txt(15, color = Sub)) }
    if (saving) {
        val name = remember { repo.defaultTitle() }
        SaveSheet(
            vm, total, name,
            commit = { title -> vm.commitCaptured(null, allPages(), capturedTags(), title) },
            // Closed before anything was saved: back to the page. After: the document is there, so show it.
            onDismiss = { id -> saving = false; if (id != null) vm.replace(Screen.Document(id)) },
            onDone = { id -> saving = false; vm.replace(Screen.Document(id)) },
            onMore = { id -> saving = false; vm.replace(Screen.Document(id)); vm.open(Screen.Export(id)) },
        )
    }

    val code = qrValue
    if (code != null) {
        ModalBottomSheet(onDismissRequest = { qrValue = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card) {
            Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.code_found), style = txt(17, FontWeight.SemiBold))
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

/** Steadiness meter (design 4.3): five rising bars, [level] of them lit. */
@Composable
private fun SteadyMeter(level: Int) {
    val label = stringResource(R.string.cam_steadiness, level)
    Row(
        Modifier.height(20.dp).semantics { contentDescription = label }.testTag("steady_meter"),
        verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (i in 0 until 5) {
            Box(
                Modifier.width(6.dp).height((8 + i * 3).dp).clip(RoundedCornerShape(2.dp))
                    .background(if (i < level) Color(0xFF26A756) else Color(0x4DFFFFFF)),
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
