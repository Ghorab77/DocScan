package com.docscan.app.camera

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.params.StreamConfigurationMap
import android.os.Build
import android.util.Log
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A photo size the back camera offers. [full]: every pixel of the sensor, which phones only give in a
 * special mode (Android 12 and newer) that CameraX cannot use, so [FullSensor] takes it. So it does with
 * the sizes a phone lists only as slow high-resolution ones: CameraX would quietly take a smaller photo.
 * [camera]: the size belongs to another entry for the same lens. [special]: it needs that special mode.
 */
data class PhotoSize(val width: Int, val height: Int, val full: Boolean = false, val camera: String? = null, val special: Boolean = full) {
    val pixels: Long get() = width.toLong() * height
    val megapixels: Int get() = (pixels / 1_000_000f).roundToInt()
    val key: String get() = "${width}x$height"
}

object PhotoSizes {
    /** The back camera CameraX opens by default: the first one the phone lists. */
    fun backCamera(manager: CameraManager): String? = manager.cameraIdList.firstOrNull {
        manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
    }

    /** What this phone lets apps use, largest first; empty without a back camera. */
    fun of(context: Context): List<PhotoSize> = runCatching {
        val manager = context.getSystemService(CameraManager::class.java)
        val about = manager.getCameraCharacteristics(backCamera(manager) ?: return emptyList())
        val usual = jpegs(about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP))
        val full = if (Build.VERSION.SDK_INT < 31) emptyList()
        else jpegs(about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION))
        val quick = about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.JPEG).orEmpty().map { it.width to it.height }.toSet()
        // Only where FullSensor works (Android 12 and newer).
        val slow = if (Build.VERSION.SDK_INT < 31 || quick.isEmpty()) emptySet() else usual.toSet() - quick
        val sizes = choose(usual, full, slow)
        val most = sizes.firstOrNull()
        // Asked only when the usual entry keeps the whole sensor to itself.
        val other = if (Build.VERSION.SDK_INT < 31 || most == null || most.special) null else otherEntry(manager, about, most)
        val switches = DetailSwitch.of(about).map { it.first.name }
        (listOfNotNull(other) + sizes).also { Log.i("DocScan", "photo sizes: $it; usual: $usual; slow: $slow; full sensor: $full; detail switches: $switches") }
    }.onFailure { Log.w("DocScan", "photo sizes unknown", it) }.getOrDefault(emptyList())

    /**
     * Some phones list the main lens more than once, and only one of the entries gives every pixel. The same
     * focal length means the same lens; the ids past the listed ones are those makers use for such entries.
     */
    private fun otherEntry(manager: CameraManager, about: CameraCharacteristics, most: PhotoSize): PhotoSize? {
        val usualId = backCamera(manager)
        val lens = about.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return null
        val listed = manager.cameraIdList.toList()
        // Lenses behind a listed camera can only be used through it: opening one by itself fails.
        val behind = listed.flatMap { runCatching { manager.getCameraCharacteristics(it).physicalCameraIds }.getOrDefault(emptySet()) }.toSet()
        val ids = listed + ((2..9) + (20..25)).map { it.toString() }.filter { it !in behind }
        return ids.distinct().filter { it != usualId }.mapNotNull { id ->
            runCatching {
                val it = manager.getCameraCharacteristics(id)
                val focal = it.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return@runCatching null
                if (it.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK || abs(focal / lens - 1f) > 0.03f) return@runCatching null
                val plain = choose(jpegs(it.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)), emptyList()).firstOrNull()
                val special = if (Build.VERSION.SDK_INT < 31) null
                else choose(jpegs(it.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION)), emptyList()).firstOrNull()
                listOfNotNull(plain?.copy(full = true, camera = id, special = false), special?.copy(full = true, camera = id, special = true)).maxByOrNull { s -> s.pixels }
            }.getOrNull()
        }.filter { it.pixels > most.pixels * 1.2 }.maxByOrNull { it.pixels }
    }

    private fun jpegs(map: StreamConfigurationMap?): List<Pair<Int, Int>> = if (map == null) emptyList() else
        (map.getOutputSizes(ImageFormat.JPEG).orEmpty().toList() + map.getHighResolutionOutputSizes(ImageFormat.JPEG).orEmpty())
            .map { it.width to it.height }.distinct()

    /**
     * A short list to pick from, largest first: the sensor's own 4:3 shape (a wider photo is a cut one),
     * at least 2 megapixels, and each clearly smaller than the one before.
     */
    internal fun choose(usual: List<Pair<Int, Int>>, full: List<Pair<Int, Int>>, slow: Set<Pair<Int, Int>> = emptySet()): List<PhotoSize> {
        fun shaped(sizes: List<Pair<Int, Int>>) = sizes.filter { abs(it.first * 3f / (it.second * 4f) - 1f) < 0.03f }.ifEmpty { sizes }
        val normal = shaped(usual).map { PhotoSize(it.first, it.second, full = it in slow, special = false) }.sortedByDescending { it.pixels }
        val most = normal.firstOrNull()?.pixels ?: return emptyList()
        // Only worth its longer wait when it has clearly more pixels.
        val whole = shaped(full).map { PhotoSize(it.first, it.second, full = true) }.filter { it.pixels > most * 1.2 }.maxByOrNull { it.pixels }
        val list = ArrayList<PhotoSize>()
        for (s in listOfNotNull(whole) + normal) {
            if (list.isEmpty() || s.pixels >= 2_000_000 && s.pixels <= list.last().pixels * 0.8) list += s
        }
        return list.take(5)
    }
}
