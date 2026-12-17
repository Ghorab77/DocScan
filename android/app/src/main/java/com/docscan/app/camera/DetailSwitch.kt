package com.docscan.app.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest

/**
 * Some phones list 48 or 64 megapixels but only enlarge a 12 or 16 megapixel photo, unless the app turns the
 * maker's own setting for single pixels on. Used only where the phone itself says it has the setting.
 */
object DetailSwitch {
    /** From this many pixels on a photo is made of single pixels. */
    const val FROM = 24_000_000L

    private val byName: Map<String, Any> = mapOf(
        "xiaomi.remosaic.enabled" to byteArrayOf(1),
        "xiaomi.quadcfa.enabled" to byteArrayOf(1),
        "com.xiaomi.remosaic" to byteArrayOf(1),
        "com.mediatek.control.capture.remosaicenable" to intArrayOf(1),
    )

    /** The value that turns the setting called [name] on, or null when it is another one. */
    internal fun valueFor(name: String): Any? = byName[name]

    @Suppress("UNCHECKED_CAST")
    fun of(about: CameraCharacteristics): List<Pair<CaptureRequest.Key<Any>, Any>> = runCatching {
        about.availableCaptureRequestKeys.mapNotNull { key -> valueFor(key.name)?.let { (key as CaptureRequest.Key<Any>) to it } }
    }.getOrDefault(emptyList())

    /** Those of the usual back camera. */
    fun of(context: Context): List<Pair<CaptureRequest.Key<Any>, Any>> = runCatching {
        val manager = context.getSystemService(CameraManager::class.java)
        of(manager.getCameraCharacteristics(PhotoSizes.backCamera(manager)!!))
    }.getOrDefault(emptyList())
}
