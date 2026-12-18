package com.docscan.app.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.HardwareBuffer
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.annotation.RequiresApi
import com.docscan.app.image.ImageProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executor

/**
 * One photo with every pixel of the sensor. Phones with a 48, 50, 64 or 108 megapixel camera join pixels
 * in groups for usual photos; the single pixels come only from the "maximum resolution" sensor mode of
 * Android 12 and newer. CameraX has no way into it, so the camera is opened here for this one photo.
 * CameraX must have let go of the camera first, and takes it back afterwards.
 */
@RequiresApi(31)
object FullSensor {
    private const val ALL_MS = 14_000L
    private const val LIGHT_MS = 1_500L
    private const val FOCUS_MS = 1_500L

    /**
     * Takes the photo into [file]; false when this phone did not manage. [display]: the screen's turn in
     * degrees. [focus]: where the page is on the upright picture (0..1), or null for the middle.
     */
    suspend fun take(context: Context, size: PhotoSize, display: Int, torch: Boolean, focus: Pair<Float, Float>?, file: File): Boolean =
        withContext(Dispatchers.IO) {
            val started = System.currentTimeMillis()
            try {
                withTimeout(ALL_MS) { shoot(context, size, display, torch, focus, file) }
                Log.i("DocScan", "full sensor photo ${size.key} (camera ${size.camera ?: "usual"}) in ${System.currentTimeMillis() - started} ms, ${file.length() / 1024} KB")
                file.length() > 0
            } catch (t: Throwable) {
                // Running out of time is a failure here; being called off is not.
                if (t is CancellationException && t !is kotlinx.coroutines.TimeoutCancellationException) throw t
                Log.w("DocScan", "full sensor photo failed after ${System.currentTimeMillis() - started} ms", t)
                false
            }
        }

    private suspend fun shoot(context: Context, size: PhotoSize, display: Int, torch: Boolean, focus: Pair<Float, Float>?, file: File) {
        val manager = context.getSystemService(CameraManager::class.java)
        val id = size.camera ?: PhotoSizes.backCamera(manager) ?: error("no back camera")
        val about = manager.getCameraCharacteristics(id)
        val thread = HandlerThread("full-sensor").apply { start() }
        val handler = Handler(thread.looper)
        val executor = Executor { handler.post(it) }
        var device: CameraDevice? = null
        val stills = ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 1)
        // Small pictures nobody sees: focus and exposure are worked out on them.
        val small = about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!.getOutputSizes(ImageFormat.PRIVATE)
            .filter { it.width * 3 == it.height * 4 && it.width <= 1600 }.maxByOrNull { it.width } ?: android.util.Size(640, 480)
        val frames = ImageReader.newInstance(small.width, small.height, ImageFormat.PRIVATE, 3, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        try {
            frames.setOnImageAvailableListener({ r -> runCatching { r.acquireLatestImage()?.close() } }, handler)
            val written = CompletableDeferred<Unit>()
            stills.setOnImageAvailableListener({ r ->
                runCatching {
                    r.acquireNextImage().use { image -> FileOutputStream(file).use { out -> out.channel.write(image.planes[0].buffer) } }
                }.onSuccess { written.complete(Unit) }.onFailure { written.completeExceptionally(it) }
            }, handler)

            val camera = open(manager, id, executor) { written.completeExceptionally(IllegalStateException("the camera was taken away")) }
            device = camera
            val ready = CompletableDeferred<CameraCaptureSession>()
            val outputs = listOf(
                OutputConfiguration(frames.surface),
                OutputConfiguration(stills.surface).apply { if (size.special) addSensorPixelModeUsed(CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION) },
            )
            camera.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, executor, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) { ready.complete(session) }
                override fun onConfigureFailed(session: CameraCaptureSession) { ready.completeExceptionally(IllegalStateException("the camera refused ${size.key}")) }
            }))
            val session = ready.await()

            val orientation = ((about.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90) - display + 360) % 360
            val canFocus = about.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.contains(CameraMetadata.CONTROL_AF_MODE_AUTO) == true
            fun CaptureRequest.Builder.common() = apply {
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                if (canFocus) set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
                if (torch) set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH)
            }
            val look = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(frames.surface)
                common()
                region(about, focus, orientation)?.let { area ->
                    if ((about.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0) > 0) set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(area))
                    if ((about.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0) > 0) set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(area))
                }
            }
            val state = MutableStateFlow<Pair<Int?, Int?>?>(null) // focus, exposure
            val watch = object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(s: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                    state.value = result.get(CaptureResult.CONTROL_AF_STATE) to result.get(CaptureResult.CONTROL_AE_STATE)
                }
            }
            session.setRepeatingRequest(look.build(), watch, handler)
            withTimeoutOrNull(LIGHT_MS) {
                state.first { s ->
                    s != null && (s.second == CameraMetadata.CONTROL_AE_STATE_CONVERGED || s.second == CameraMetadata.CONTROL_AE_STATE_FLASH_REQUIRED)
                }
            }
            if (canFocus) {
                look.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
                session.capture(look.build(), watch, handler)
                look.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
                withTimeoutOrNull(FOCUS_MS) {
                    state.first { s ->
                        s?.first == CameraMetadata.CONTROL_AF_STATE_FOCUSED_LOCKED || s?.first == CameraMetadata.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED
                    }
                }
            }
            val still = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(stills.surface)
                common()
                if (size.special) set(CaptureRequest.SENSOR_PIXEL_MODE, CameraMetadata.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
                else DetailSwitch.of(about).forEach { (key, on) -> runCatching { set(key, on) } }
                set(CaptureRequest.JPEG_QUALITY, 95.toByte())
                set(CaptureRequest.JPEG_ORIENTATION, orientation)
            }
            session.capture(still.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureFailed(s: CameraCaptureSession, request: CaptureRequest, failure: CaptureFailure) {
                    written.completeExceptionally(IllegalStateException("the photo failed (${failure.reason})"))
                }
            }, handler)
            written.await()
        } finally {
            runCatching { device?.close() }
            // On the readers' own thread, after a JPEG still being written there.
            handler.post { runCatching { stills.close() }; runCatching { frames.close() } }
            thread.quitSafely()
        }
    }

    /** CameraX frees the camera a moment after it is told to, so a busy camera is tried again. */
    @SuppressLint("MissingPermission")
    private suspend fun open(manager: CameraManager, id: String, executor: Executor, onLost: () -> Unit): CameraDevice {
        var last: Throwable? = null
        repeat(12) {
            val answer = CompletableDeferred<CameraDevice>()
            try {
                manager.openCamera(id, executor, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) { if (!answer.complete(camera)) camera.close() }
                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                        if (!answer.completeExceptionally(IllegalStateException("the camera is in use"))) onLost()
                    }
                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        if (!answer.completeExceptionally(IllegalStateException("camera error $error"))) onLost()
                    }
                })
                return answer.await()
            } catch (c: CancellationException) {
                answer.cancel() // a late answer is closed, above
                throw c
            } catch (t: Throwable) { last = t }
            delay(200)
        }
        throw last ?: IllegalStateException("the camera did not open")
    }

    /** A fifth of the picture around [focus], in the sensor's own coordinates. */
    private fun region(about: CameraCharacteristics, focus: Pair<Float, Float>?, orientation: Int): MeteringRectangle? {
        val all: Rect = about.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return null
        val (u, v) = focus ?: (0.5f to 0.5f)
        val (x, y) = ImageProcessor.beforeTurn(u, v, orientation)
        val w = all.width() / 5; val h = all.height() / 5
        val left = (x * all.width() - w / 2f).toInt().coerceIn(0, all.width() - w)
        val top = (y * all.height() - h / 2f).toInt().coerceIn(0, all.height() - h)
        return MeteringRectangle(left, top, w, h, MeteringRectangle.METERING_WEIGHT_MAX - 1)
    }
}
