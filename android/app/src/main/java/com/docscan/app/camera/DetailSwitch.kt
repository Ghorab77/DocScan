package com.docscan.app.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.util.Log

/**
 * Some phones list 48 or 64 megapixels but only enlarge a 12 or 16 megapixel photo, unless the app turns the
 * maker's own setting for single pixels on. Used only where the phone itself says it has the setting.
 *
 * A maker's setting carries the type the phone gives it (bytes on one phone, whole numbers on another). A value
 * of the wrong type is not refused politely: Android throws while CameraX builds the request on its own thread,
 * and that ends the app. So a setting is only used with a value of exactly its own type, else it is left out.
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

    /** "On" in each type a maker's setting may have. */
    private val onIn: List<Any> = listOf(byteArrayOf(1), intArrayOf(1), longArrayOf(1))

    /**
     * The value that turns [key] on, in [key]'s own type; null when the setting is not a known one or its type is
     * not one "on" can be written in. A key's type is not readable, but two keys are equal only with the same
     * name and type (Android 10 and newer let apps make keys to compare with).
     */
    internal fun valueFor(key: CaptureRequest.Key<*>): Any? {
        val name = key.name
        val usual = valueFor(name) ?: return null
        if (Build.VERSION.SDK_INT < 29) return null // no way to check the type: left out
        return (listOf(usual) + onIn).firstOrNull { v -> runCatching { key == CaptureRequest.Key(name, v.javaClass) }.getOrDefault(false) }
    }

    @Suppress("UNCHECKED_CAST")
    fun of(about: CameraCharacteristics): List<Pair<CaptureRequest.Key<Any>, Any>> = runCatching {
        about.availableCaptureRequestKeys.mapNotNull { key ->
            val on = valueFor(key)
            if (on == null && valueFor(key.name) != null) Log.w("DocScan", "detail switch ${key.name} has another type: left out")
            on?.let { (key as CaptureRequest.Key<Any>) to it }
        }
    }.getOrDefault(emptyList())

    /** Those of the usual back camera. */
    fun of(context: Context): List<Pair<CaptureRequest.Key<Any>, Any>> = runCatching {
        val manager = context.getSystemService(CameraManager::class.java)
        of(manager.getCameraCharacteristics(PhotoSizes.backCamera(manager)!!))
    }.getOrDefault(emptyList())
}
