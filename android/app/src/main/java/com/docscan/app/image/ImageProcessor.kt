package com.docscan.app.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.docscan.app.data.PageEntity
import com.docscan.app.data.ScanFilter
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Page images on disk, one folder per page: source.jpg (never modified), rendered.jpg, thumb.jpg. */
class PageStore(context: Context) {
    private val root = File(context.filesDir, "pages").apply { mkdirs() }
    fun folder(id: String) = File(root, id).apply { mkdirs() }
    fun source(id: String) = File(folder(id), "source.jpg")
    fun rendered(id: String) = File(folder(id), "rendered.jpg")
    fun thumb(id: String) = File(folder(id), "thumb.jpg")
    fun delete(id: String) { File(root, id).deleteRecursively() }

    private val signatures = File(context.filesDir, "signatures").apply { mkdirs() }
    fun signature(id: String) = File(signatures, "$id.png")
    fun signatureIds(): List<String> =
        signatures.listFiles()?.sortedByDescending { it.lastModified() }?.map { it.nameWithoutExtension } ?: emptyList()
}

object ImageProcessor {
    private const val MAX_SIDE = 2600

    /** Decodes a picture upright (EXIF applied) with its longest side capped. */
    fun decodeUpright(context: Context, uri: Uri, maxSide: Int = MAX_SIDE): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        // Free each full-size copy as soon as the next one exists: on a small phone the decoded photo,
        // its turned copy and the capped copy would otherwise all be alive at once.
        val turned = rotate(bitmap, degrees)
        if (turned !== bitmap) bitmap.recycle()
        val capped = capSize(turned, maxSide)
        if (capped !== turned) turned.recycle()
        return capped
    }

    fun decodeFile(file: File): Bitmap? = BitmapFactory.decodeFile(file.path)

    fun save(bitmap: Bitmap, file: File, quality: Int = 88) {
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
    }

    /**
     * source -> crop -> clean-up -> rotation -> filter -> redactions/signatures, written to rendered.jpg and thumb.jpg.
     * Clean-up follows the page's own choice (PageEntity.cleanup); a page without one is cleaned when [clean] is on.
     */
    fun renderFiles(store: PageStore, page: PageEntity, clean: Boolean = true) {
        val source = decodeFile(store.source(page.id)) ?: return
        // Every step may hand back its input unchanged, so the pictures are collected without
        // duplicates and freed together once the files are written (one page = several full-size copies).
        val made = java.util.IdentityHashMap<Bitmap, Boolean>()
        fun <T : Bitmap> T.kept(): T { made[this] = true; return this }
        try {
            source.kept()
            val warped = Geometry.warp(source, Quad.fromJson(page.quad)).kept()
            val options = Cleanup.Options.decode(page.cleanup) ?: if (clean) Cleanup.Options.ALL else Cleanup.Options.NONE
            val cropped = Cleanup.clean(warped, options).bitmap.kept()
            val rotated = rotate(cropped, page.rotation * 90f).kept()
            val filtered = adjust(apply(page.scanFilter, rotated, page.soft), page.brightness, page.contrast).kept()
            val output = Composer.applyMarks(filtered, Mark.listFromJson(page.markup), store).kept()
            save(output, store.rendered(page.id))
            val scale = 480f / max(output.width, output.height)
            val thumb = if (scale < 1f) Bitmap.createScaledBitmap(
                output, (output.width * scale).roundToInt(), (output.height * scale).roundToInt(), true
            ).kept() else output
            save(thumb, store.thumb(page.id), 80)
        } finally {
            made.keys.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    /**
     * The finished page without redactions and signatures (for editing them), longest side capped.
     * A page without its own clean-up choice is cleaned when [clean] is on, as in [renderFiles].
     */
    fun renderBase(store: PageStore, page: PageEntity, maxSide: Int = 1800, clean: Boolean = true): Bitmap? {
        val source = decodeFile(store.source(page.id)) ?: return null
        val warped = Geometry.warp(source, Quad.fromJson(page.quad), maxSide)
        val options = Cleanup.Options.decode(page.cleanup) ?: if (clean) Cleanup.Options.ALL else Cleanup.Options.NONE
        val cropped = Cleanup.clean(warped, options).bitmap
        return adjust(apply(page.scanFilter, rotate(cropped, page.rotation * 90f), page.soft), page.brightness, page.contrast)
    }

    /** What the clean-up checks find on the cut-out page (before any clean-up), for the clean-up sheet. */
    fun cleanupReport(store: PageStore, page: PageEntity): Cleanup.Report? {
        val source = decodeFile(store.source(page.id)) ?: return null
        return Cleanup.report(Geometry.warp(source, Quad.fromJson(page.quad), 1600))
    }

    /** The look for a new page: black and white for text pages, Magic colour for pages with pictures. */
    fun autoLook(store: PageStore, pageId: String, quad: Quad?): ScanFilter {
        val source = decodeFile(store.source(pageId)) ?: return ScanFilter.MAGIC
        return if (Cleanup.isMostlyText(Geometry.warp(source, quad, 800))) ScanFilter.BW else ScanFilter.MAGIC
    }

    /** Source photo for the corner editor, longest side capped. */
    fun sourcePreview(store: PageStore, id: String, maxSide: Int = 1600): Bitmap? =
        decodeFile(store.source(id))?.let { capSize(it, maxSide) }

    fun rotate(bitmap: Bitmap, degrees: Float): Bitmap {
        if (degrees % 360f == 0f) return bitmap
        val m = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
    }

    fun capSize(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val s = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * s).roundToInt(), (bitmap.height * s).roundToInt(), true)
    }

    /**
     * The page's look. A mild unsharp mask keeps letters crisp after the background division
     * (plan step 16); a page taken [soft] (the blur check at capture) gets a stronger one.
     */
    fun apply(filter: ScanFilter, input: Bitmap, soft: Boolean = false): Bitmap = when (filter) {
        ScanFilter.ORIGINAL -> input
        ScanFilter.MAGIC -> Cleanup.sharpen(magic(input, grayscale = false, contrast = 1.15f), if (soft) SOFT_SHARPEN_MAGIC else 0.4f)
        ScanFilter.GRAY -> gray(input)
        ScanFilter.BW -> Cleanup.sharpen(magic(input, grayscale = true, contrast = 1.8f), if (soft) SOFT_SHARPEN_BW else 0.6f)
    }

    /** Unsharp amounts for soft pages (plan step 16). */
    const val SOFT_SHARPEN_MAGIC = 0.9f
    const val SOFT_SHARPEN_BW = 1.0f

    /** Brightness and contrast, each -100..100 (0 = unchanged). */
    fun adjust(input: Bitmap, brightness: Int, contrast: Int): Bitmap {
        if (brightness == 0 && contrast == 0) return input
        val c = 1f + contrast.coerceIn(-100, 100) / 100f          // 0..2
        val b = brightness.coerceIn(-100, 100) * 1.28f            // about -128..128
        val lut = IntArray(256) { v -> ((v - 128) * c + 128 + b).roundToInt().coerceIn(0, 255) }
        val w = input.width
        val h = input.height
        val px = IntArray(w * h).also { input.getPixels(it, 0, w, 0, 0, w, h) }
        Bands.rows(h) { band -> for (i in band.first * w until (band.last + 1) * w) {
            val p = px[i]
            px[i] = (p and 0xFF000000.toInt()) or (lut[p shr 16 and 0xFF] shl 16) or (lut[p shr 8 and 0xFF] shl 8) or lut[p and 0xFF]
        } }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Shadow-safe "Magic" look: divide each pixel by a heavily blurred copy of the page
     * (the paper's lighting), which whitens the paper and removes shadows while keeping
     * thin strokes such as Arabic dots. Then a gentle contrast boost.
     */
    private fun magic(input: Bitmap, grayscale: Boolean, contrast: Float): Bitmap {
        val w = input.width
        val h = input.height
        // Background estimate on a small copy, blurred, then sampled back up.
        val smallScale = 64f / max(w, h).coerceAtLeast(1)
        val sw = max(8, (w * smallScale * 4).roundToInt())
        val sh = max(8, (h * smallScale * 4).roundToInt())
        val small = Bitmap.createScaledBitmap(input, sw, sh, true)
        val sp = IntArray(sw * sh).also { small.getPixels(it, 0, sw, 0, 0, sw, sh) }
        val bgR = FloatArray(sw * sh)
        val bgG = FloatArray(sw * sh)
        val bgB = FloatArray(sw * sh)
        for (i in sp.indices) {
            bgR[i] = (sp[i] shr 16 and 0xFF).toFloat()
            bgG[i] = (sp[i] shr 8 and 0xFF).toFloat()
            bgB[i] = (sp[i] and 0xFF).toFloat()
        }
        // Text is darker than paper: a max filter first removes it from the background.
        val radius = max(2, min(sw, sh) / 12)
        for (ch in listOf(bgR, bgG, bgB)) {
            maxFilter(ch, sw, sh, radius)
            repeat(2) { boxBlur(ch, sw, sh, radius) }
        }

        val px = IntArray(w * h).also { input.getPixels(it, 0, w, 0, 0, w, h) }
        val fx = (sw - 1).toFloat() / max(1, w - 1)
        val fy = (sh - 1).toFloat() / max(1, h - 1)
        Bands.rows(h) { band -> for (y in band) {
            val syf = y * fy
            val sy0 = syf.toInt().coerceIn(0, sh - 1)
            val sy1 = min(sy0 + 1, sh - 1)
            val ty = syf - sy0
            for (x in 0 until w) {
                val sxf = x * fx
                val sx0 = sxf.toInt().coerceIn(0, sw - 1)
                val sx1 = min(sx0 + 1, sw - 1)
                val tx = sxf - sx0
                val i00 = sy0 * sw + sx0
                val i01 = sy0 * sw + sx1
                val i10 = sy1 * sw + sx0
                val i11 = sy1 * sw + sx1
                val p = px[y * w + x]
                var r = (p shr 16 and 0xFF) / bilinear(bgR, i00, i01, i10, i11, tx, ty)
                var g = (p shr 8 and 0xFF) / bilinear(bgG, i00, i01, i10, i11, tx, ty)
                var b = (p and 0xFF) / bilinear(bgB, i00, i01, i10, i11, tx, ty)
                if (grayscale) {
                    val l = 0.299f * r + 0.587f * g + 0.114f * b
                    r = l; g = l; b = l
                }
                r = curve(r, contrast); g = curve(g, contrast); b = curve(b, contrast)
                px[y * w + x] = (0xFF shl 24) or (to8(r) shl 16) or (to8(g) shl 8) or to8(b)
            }
        } }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun bilinear(a: FloatArray, i00: Int, i01: Int, i10: Int, i11: Int, tx: Float, ty: Float): Float {
        val top = a[i00] * (1 - tx) + a[i01] * tx
        val bot = a[i10] * (1 - tx) + a[i11] * tx
        return max(1f, top * (1 - ty) + bot * ty)
    }

    /** Contrast around 0.6 so paper stays white and ink gets darker. */
    private fun curve(v: Float, contrast: Float): Float = ((v - 0.6f) * contrast + 0.6f + (contrast - 1f) * 0.25f)

    private fun to8(v: Float): Int = (v * 255f).roundToInt().coerceIn(0, 255)

    private fun luma(r: Int, g: Int, b: Int): Int = (0.299 * r + 0.587 * g + 0.114 * b).roundToInt().coerceIn(0, 255)

    private fun gray(input: Bitmap): Bitmap {
        val w = input.width
        val h = input.height
        val px = IntArray(w * h).also { input.getPixels(it, 0, w, 0, 0, w, h) }
        Bands.rows(h) { band -> for (i in band.first * w until (band.last + 1) * w) {
            val p = px[i]
            val l = luma(p shr 16 and 0xFF, p shr 8 and 0xFF, p and 0xFF)
            px[i] = (0xFF shl 24) or (l shl 16) or (l shl 8) or l
        } }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun maxFilter(a: FloatArray, w: Int, h: Int, r: Int) {
        val tmp = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            var m = 0f
            for (k in max(0, x - r)..min(w - 1, x + r)) m = max(m, a[y * w + k])
            tmp[y * w + x] = m
        }
        for (y in 0 until h) for (x in 0 until w) {
            var m = 0f
            for (k in max(0, y - r)..min(h - 1, y + r)) m = max(m, tmp[k * w + x])
            a[y * w + x] = m
        }
    }

    private fun boxBlur(a: FloatArray, w: Int, h: Int, r: Int) {
        val tmp = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f; var n = 0
            for (k in max(0, x - r)..min(w - 1, x + r)) { s += a[y * w + k]; n++ }
            tmp[y * w + x] = s / n
        }
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f; var n = 0
            for (k in max(0, y - r)..min(h - 1, y + r)) { s += tmp[k * w + x]; n++ }
            a[y * w + x] = s / n
        }
    }
}
