package com.docscan.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Size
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.docscan.app.R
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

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
 * A shot waiting for the person: the straightened page, kept or retaken.
 * [blurry]: the page is clearly soft (design 4.2). [chips]: string resources saying what was fixed (design 4.1);
 * each capture step that changes the page adds its own.
 */
private class Review(
    val pages: List<NewPage>,
    val image: ImageBitmap,
    val pageFound: Boolean,
    val blurry: Boolean = false,
    val chips: List<Int> = emptyList(),
)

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
    // Load the page corner model while the camera starts, so the first shot does not wait for it.
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { PageModel.get(context) } }

    var mode by remember { mutableStateOf(ScanMode.DOCUMENT) }
    var auto by remember { mutableStateOf(repo.settings.autoCapture) }
    var torch by remember { mutableStateOf(false) }
    var quad by remember { mutableStateOf<Quad?>(null) }
    var frameAspect by remember { mutableStateOf(0.75f) }
    var capturing by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }
    var qrValue by remember { mutableStateOf<String?>(null) }
    val pages = remember { mutableStateListOf<NewPage>() }
    val idShots = remember { mutableStateListOf<Bitmap>() }
    val longShots = remember { mutableStateListOf<Bitmap>() }
    val usedModes = remember { mutableStateListOf<ScanMode>() }
    var lastThumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var review by remember { mutableStateOf<Review?>(null) }
    val shots = pages.size + idShots.size + longShots.size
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
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setResolutionSelector(ratio).build()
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

    fun processPhoto(file: File, liveQuad: Quad?, shotMode: ScanMode, showResult: Boolean) {
        scope.launch {
            var shown: ImageBitmap? = null
            var found = false
            var blurry = false
            val chips = ArrayList<Int>()
            val settings = repo.settings
            // A failure here (out of memory on a small phone, a damaged photo) must not close the app or
            // leave the shutter stuck: the shot is dropped and the camera goes on.
            val result = try { withContext(Dispatchers.Default) {
                val bmp = ImageProcessor.decodeUpright(context, Uri.fromFile(file)) ?: return@withContext null
                file.delete()
                // The page outline only with Auto-crop on, like imported photos: the corner model first
                // (when sure), else the live outline. Off: the whole photo is the page.
                val q = if (settings.autoCrop) PageModel.detect(context, bmp, liveQuad) else null
                found = q != null
                // Manual shots: is the page clearly soft? Then the review warns and offers Retake first (design 4.2).
                if (showResult) blurry = runCatching { Sharpness.isBlurry(bmp, q) }.getOrDefault(false)
                // The review shows what will be saved (design 4.1): cleaned, upright, in the page's look.
                var preview: Bitmap? = null
                var turns = 0
                fun clean(b: Bitmap): Bitmap {
                    if (!settings.autoClean) return b
                    val r = runCatching { Cleanup.clean(b) }.getOrNull() ?: return b
                    if (r.report.any) chips += R.string.cam_chip_cleaned
                    return r.bitmap
                }
                when (shotMode) {
                    ScanMode.DOCUMENT, ScanMode.TEXT -> {
                        if (found) chips += R.string.cam_chip_flattened
                        if (showResult) {
                            // Capped: with no outline the warp is the whole photo.
                            var big = clean(ImageProcessor.capSize(Geometry.warp(bmp, q, 1600), 1600))
                            // Turn a sideways or upside-down page now, so the review shows it upright. The page is
                            // saved with this turn, and a page with a turn is never turned again automatically.
                            if (settings.autoRotate) {
                                val t = runCatching { OcrEngine.get(context).uprightTurns(big) }.getOrDefault(0)
                                if (t % 4 != 0) runCatching { ImageProcessor.rotate(big, t * 90f) }.getOrNull()?.let {
                                    big = it; turns = t
                                    chips.add(chips.indexOf(R.string.cam_chip_flattened) + 1, R.string.cam_chip_upright)
                                }
                            }
                            preview = big
                        }
                        val thumb = ImageProcessor.capSize(preview ?: Geometry.warp(bmp, q, 400), 200)
                        Triple(listOf(NewPage(repo.saveCapture(bmp), q, rotation = turns, soft = blurry)), null, thumb)
                    }
                    ScanMode.BOOK -> {
                        // Cut the open book out, flatten its curve (UVDoc), keep that as the photo
                        // (no corners), then split it down the middle into two pages.
                        val cut = Geometry.warp(bmp, q)
                        val flat = if (settings.flattenCurves) Unwarp.flatten(context, cut) else null
                        // Say the curve was flattened only when it was; else the page was still straightened.
                        if (flat != null) chips += R.string.cam_chip_curve else if (found) chips += R.string.cam_chip_flattened
                        val spread = flat ?: cut
                        // Cleaned before it is shown, like each of its pages will be when saved.
                        if (showResult) preview = clean(ImageProcessor.capSize(spread, 1600))
                        val thumb = ImageProcessor.capSize(preview ?: spread, 200)
                        val photo = repo.saveCapture(spread)
                        val (left, right) = Quad.FULL.splitVertical()
                        val ordered = if (rtl) listOf(right, left) else listOf(left, right)
                        Triple(ordered.map { NewPage(photo, it, soft = blurry) }, null, thumb)
                    }
                    else -> Triple(emptyList(), Geometry.warp(bmp, q, 1800), ImageProcessor.capSize(Geometry.warp(bmp, q, 400), 200))
                }.also {
                    // The look the saved page gets (Repository.addPages): picked from the page while no
                    // default look was chosen, else the default.
                    preview?.let { p ->
                        val look = if (settings.autoLook && !settings.defaultFilterChosen) {
                            if (Cleanup.isMostlyText(p)) ScanFilter.BW else ScanFilter.MAGIC
                        } else settings.defaultFilter
                        shown = (runCatching { ImageProcessor.apply(look, p, soft = blurry) }.getOrNull() ?: p).asImageBitmap()
                    }
                }
            } } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                android.util.Log.w("DocScan", "shot failed", t)
                file.delete()
                null
            }
            val image = shown
            if (result != null && image != null && result.first.isNotEmpty()) {
                // What was fixed on this shot (design 4.1).
                review = Review(result.first, image, found, blurry, chips.distinct())
                lastThumb = result.third.asImageBitmap()
                if (shotMode !in usedModes) usedModes += shotMode
            } else if (result != null) {
                pages += result.first
                val warped = result.second
                if (warped != null) {
                    if (shotMode == ScanMode.ID) idShots.add(warped) else longShots.add(warped)
                }
                lastThumb = result.third.asImageBitmap()
                if (shotMode !in usedModes) usedModes += shotMode
            }
            capturing = false
        }
    }

    fun capture() {
        if (capturing || mode == ScanMode.QR || camera == null) return
        capturing = true
        val shotMode = mode
        val liveQuad = quad
        val showResult = !auto
        watch.shot(liveQuad, shotMode)
        val file = File(repo.captureDir(), UUID.randomUUID().toString() + "-raw.jpg")
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(), mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = processPhoto(file, liveQuad, shotMode, showResult)
                override fun onError(exception: ImageCaptureException) {
                    capturing = false
                    Toast.makeText(context, R.string.camera_error, Toast.LENGTH_SHORT).show()
                }
            },
        )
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

    fun finish() {
        if (finishing) return
        finishing = true
        scope.launch {
            val extra = withContext(Dispatchers.Default) {
                buildList {
                    if (idShots.isNotEmpty()) add(NewPage(repo.saveCapture(Composer.idCardPage(idShots[0], idShots.getOrNull(1))), null))
                    if (longShots.isNotEmpty()) add(NewPage(repo.saveCapture(Composer.stitch(longShots.toList())), null))
                }
            }
            val tags = buildList {
                if (ScanMode.BOOK in usedModes) add(Tags.BOOKS)
                if (ScanMode.ID in usedModes) add(Tags.IDS)
            }
            vm.addCaptured(docId, pages.toList() + extra, tags, openText = ScanMode.TEXT in usedModes)
        }
    }

    fun retake() {
        review?.pages?.map { it.photo }?.distinct()?.forEach { it.delete() }
        review = null
    }

    fun keep() {
        review?.let { pages += it.pages }
        review = null
    }

    fun cancel() {
        retake()
        pages.forEach { it.photo.delete() }
        vm.back()
    }
    BackHandler { if (review != null) retake() else cancel() }

    // ID card mode finishes by itself after the back side.
    LaunchedEffect(idShots.size) { if (idShots.size == 2 && mode == ScanMode.ID) finish() }
    // Text mode: one shot, then straight to its text.
    LaunchedEffect(usedModes.size, pages.size) { if (mode == ScanMode.TEXT && ScanMode.TEXT in usedModes && pages.isNotEmpty()) finish() }

    // ---- Live analysis: page outline + auto capture, or QR codes

    val modeNow by rememberUpdatedState(mode)
    val autoNow by rememberUpdatedState(auto)
    val qrShowing by rememberUpdatedState(qrValue != null)
    val captureNow by rememberUpdatedState({ capture() })
    val reviewing by rememberUpdatedState(review != null)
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
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().setResolutionSelector(ratio).build()
            preview.setSurfaceProvider(previewView.surfaceProvider)
            provider.unbindAll()
            camera = runCatching {
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture, analysis)
            }.getOrNull()
        }, mainExecutor)
        onDispose {
            analysis.clearAnalyzer()
            runCatching { future.get().unbindAll() }
        }
    }
    DisposableEffect(Unit) { onDispose { executor.shutdown(); barcodes.close() } }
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
                drawPath(path, Accent.copy(alpha = 0.18f))
                drawPath(path, Accent, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
                if (mode == ScanMode.BOOK) {
                    val top = Offset((pts[0].x + pts[1].x) / 2, (pts[0].y + pts[1].y) / 2)
                    val bottom = Offset((pts[3].x + pts[2].x) / 2, (pts[3].y + pts[2].y) / 2)
                    // The spine guide, dashed (design 4.4).
                    val dash = 6.dp.toPx()
                    drawLine(Accent, top, bottom, 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
                }
                for (p in pts) {
                    drawCircle(Color.White, 7.dp.toPx(), p)
                    drawCircle(Accent, 7.dp.toPx(), p, style = Stroke(3.dp.toPx()))
                }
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

        // Top bar
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Drawn at the design's sizes (40 and 44 dp); each one is touched over 48 dp.
            TouchTarget(RoundedCornerShape(50), onClick = { cancel() }) {
                Box(
                    Modifier.height(40.dp).clip(RoundedCornerShape(50)).background(Color(0x73000000)).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.cancel), style = txt(15, FontWeight.Medium, Color.White)) }
            }
            Spacer(Modifier.weight(1f))
            TouchTarget(CircleShape, onClick = { torch = !torch }) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(if (torch) Color.White else Color(0x73000000)),
                    contentAlignment = Alignment.Center,
                ) { Icon(if (torch) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff, stringResource(R.string.flash), tint = if (torch) Ink else Color.White) }
            }
            Spacer(Modifier.width(6.dp))
            TouchTarget(RoundedCornerShape(50), onClick = { auto = !auto; repo.settings.autoCapture = auto }) {
                Box(
                    Modifier.height(44.dp).clip(RoundedCornerShape(50)).background(if (auto) Color.White else Color(0x73000000)).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(if (auto) R.string.auto else R.string.manual), style = txt(14, FontWeight.SemiBold, if (auto) Ink else Color.White)) }
            }
        }

        // Bottom panel
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xEB0B0D10)).navigationBarsPadding().padding(top = 18.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Hint pill; with a page in view, the steadiness meter (design 4.3) or the page-turn hint (design 4.4).
            val pageModes = mode == ScanMode.DOCUMENT || mode == ScanMode.TEXT || mode == ScanMode.BOOK
            val turnHint = pageModes && bookWaiting && mode == ScanMode.BOOK
            val meter = pageModes && (quad != null || turnHint)
            val hint = when {
                mode == ScanMode.QR -> stringResource(R.string.hint_qr)
                mode == ScanMode.ID -> stringResource(if (idShots.isEmpty()) R.string.hint_id_front else R.string.hint_id_back)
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
                Box(Modifier.size(56.dp, 72.dp).clickable(enabled = shots > 0) { finish() }) {
                    // Like a stack of photos: a new shot lands on it with a spinner until the page is ready.
                    if (shots > 0 || capturing) {
                        Box(Modifier.offset(6.dp, 0.dp).size(48.dp, 64.dp).rotate(6f).clip(RoundedCornerShape(RadiusInner)).background(Color(0xFFDADDE3)))
                        Box(Modifier.offset(2.dp, 4.dp).size(48.dp, 64.dp).rotate(-3f).clip(RoundedCornerShape(RadiusInner)).background(Color(0xFFECEEF1)))
                        Box(Modifier.offset(4.dp, 6.dp).size(48.dp, 64.dp).clip(RoundedCornerShape(RadiusInner)).background(Color.White)) {
                            if (shots > 0) lastThumb?.let { Image(it, pluralStringResource(R.plurals.captured_review, shots, shotsText), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            if (capturing) Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
                            }
                        }
                        if (shots > 0) Box(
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
                    if (capturing) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp, color = Accent)
                }
                Spacer(Modifier.weight(1f))
                TouchTarget(RoundedCornerShape(50), Modifier.testTag("camera_done"), enabled = shots > 0 && !capturing, onClick = { finish() }) {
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

    // ---- The shot, straightened, in front of the person: keep it, take another, or finish.
    review?.let { r ->
        Box(Modifier.fillMaxSize().background(Night).testTag("review")) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                // Title and a line under it (design 4.1); a blurry shot has the title alone (design 4.2).
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
                    Text(
                        stringResource(if (r.pageFound) R.string.review_title else R.string.review_no_edges_title),
                        style = txt(22, FontWeight.SemiBold, OnDark), modifier = Modifier.semantics { heading() },
                    )
                    if (!r.blurry) Text(
                        stringResource(if (r.pageFound) R.string.review_sub else R.string.review_no_edges_sub),
                        style = txt(14, color = Faint), modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Image(
                    r.image, stringResource(R.string.review_title),
                    Modifier.weight(1f).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp), contentScale = ContentScale.Fit,
                )
                // What was fixed (design 4.1), wrapping onto a second line when it does not fit. Not on a blurry shot.
                if (r.chips.isNotEmpty() && !r.blurry) {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp).testTag("review_chips"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) { for (c in r.chips) FixedChip(stringResource(c)) }
                }
                // Blurry shot (design 4.2): a warning, read out when it appears, and Retake becomes the main button.
                if (r.blurry) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp)
                            .clip(RoundedCornerShape(RadiusContainer)).background(DarkTile)
                            .border(1.dp, DarkLine, RoundedCornerShape(RadiusContainer))
                            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                            .padding(horizontal = 14.dp, vertical = 12.dp).testTag("review_blurry"),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Outlined.WarningAmber, null, Modifier.size(20.dp), tint = Color(0xFFF5B53D))
                        Column {
                            Text(stringResource(R.string.cam_blurry_title), style = txt(16, FontWeight.SemiBold, OnDark))
                            Text(stringResource(R.string.cam_blurry_body), style = txt(14, color = Faint), modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (r.blurry) {
                        // Exactly two: keep it anyway, or (the main button) take it again.
                        ReviewButton(stringResource(R.string.cam_keep_anyway), false, Modifier.weight(1f).testTag("review_keep")) { keep() }
                        ReviewButton(
                            stringResource(R.string.retake), true, Modifier.weight(1f).testTag("review_retake"), icon = Icons.Outlined.RestartAlt,
                        ) { retake() }
                    } else {
                        ReviewButton(stringResource(R.string.retake), false, Modifier.weight(1f).testTag("review_retake")) { retake() }
                        ReviewButton(stringResource(R.string.review_next), false, Modifier.weight(1f).testTag("review_keep")) { keep() }
                        ReviewButton(stringResource(R.string.done), true, Modifier.weight(1f).testTag("review_done")) { keep(); finish() }
                    }
                }
            }
        }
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
                        cm.setPrimaryClip(ClipData.newPlainText("DocScan", code))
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

/** A "what was fixed" chip on the review (design 4.1). */
@Composable
private fun FixedChip(label: String) {
    Row(
        Modifier.height(32.dp).clip(RoundedCornerShape(50)).background(DarkTile).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = Color(0xFF26A756))
        Text(label, style = txt(14, FontWeight.Medium, OnDark), maxLines = 1)
    }
}

/** A review button (designs 4.1, 4.2): 52 dp tall, the accent for the main one, the dark surface for the others. */
@Composable
private fun ReviewButton(label: String, primary: Boolean, modifier: Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.height(52.dp).clip(RoundedCornerShape(RadiusContainer)).background(if (primary) Accent else DarkTile)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = Color.White)
        Text(label, style = txt(15, FontWeight.SemiBold, if (primary) Color.White else OnDark), maxLines = 1)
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
