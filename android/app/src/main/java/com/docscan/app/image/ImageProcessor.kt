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
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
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
    /** Longest side of a page kept at full quality on this phone; less on phones with a small heap. */
    val fullSide: Int = fullSideFor(Runtime.getRuntime().maxMemory())

    /** The longest side that fits a heap of [maxMemory] bytes (a page passes through one array of all its pixels). */
    internal fun fullSideFor(maxMemory: Long): Int {
        val mb = maxMemory / (1024 * 1024)
        return when {
            mb >= 384 -> 4096
            mb >= 256 -> 3400
            mb >= 192 -> 3000
            else -> 2600
        }
    }

    /** Width a long, narrow page (Long page mode joins shots at this width) is never shrunk below. */
    private const val STRIP_WIDTH = 1240

    /** Decodes a picture upright (EXIF applied) with its longest side capped. */
    fun decodeUpright(context: Context, uri: Uri, maxSide: Int = fullSide): Bitmap? =
        decode(maxSide, keepStrips = false) { context.contentResolver.openInputStream(uri) }

    /**
     * Decodes a picture file upright with its longest side capped, or null when it is missing or
     * not a picture. A page's source.jpg can be the camera's own file, which is turned by its EXIF
     * orientation; files the app wrote have none. At full size a long, narrow page keeps its width.
     */
    fun decodeFile(file: File, maxSide: Int = fullSide): Bitmap? =
        if (!file.isFile) null else decode(maxSide, keepStrips = maxSide >= fullSide) { FileInputStream(file) }

    /** A page's source photo, upright and capped (see [decodeFile]). */
    fun decodeSource(file: File, maxSide: Int = fullSide): Bitmap? = decodeFile(file, maxSide)

    private fun decode(maxSide: Int, keepStrips: Boolean, open: () -> InputStream?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val long = max(bounds.outWidth, bounds.outHeight)
        val short = min(bounds.outWidth, bounds.outHeight)
        var cap = maxSide
        if (keepStrips && long > 2 * short) {
            cap = max(maxSide, (long * min(1f, STRIP_WIDTH.toFloat() / short)).roundToInt())
        }
        // Halved while decoding as long as nearly the full cap is left: a 50 MP photo is never decoded whole.
        var sample = 1
        while (long / (2 * sample) >= cap * 0.9f) sample *= 2
        val bitmap = open()?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val orientation = runCatching {
            open()?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        // Free each full-size copy as soon as the next one exists: on a small phone the decoded photo,
        // its capped copy and the turned copy would otherwise all be alive at once.
        val capped = capSize(bitmap, cap)
        if (capped !== bitmap) bitmap.recycle()
        val turned = rotate(capped, degrees)
        if (turned !== capped) capped.recycle()
        return turned
    }

    /** False when the file could not be written whole: with no free space compress() does not throw. */
    fun save(bitmap: Bitmap, file: File, quality: Int = 94): Boolean =
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }

    /**
     * source -> crop -> clean-up -> rotation -> filter -> redactions/signatures, written to rendered.jpg and thumb.jpg.
     * Clean-up follows the page's own choice (PageEntity.cleanup); a page without one is cleaned when [clean] is on.
     * False when the photo could not be read or a file could not be written.
     */
    fun renderFiles(store: PageStore, page: PageEntity, clean: Boolean = true): Boolean {
        val source = decodeSource(store.source(page.id)) ?: return false
        // Every step may hand back its input unchanged, so the pictures are collected without
        // duplicates and freed together once the files are written (one page = several full-size copies).
        val made = java.util.IdentityHashMap<Bitmap, Boolean>()
        fun <T : Bitmap> T.kept(): T { made[this] = true; return this }
        // A full-size copy is about 50 MB, so each one goes as soon as the next step has its own.
        fun Bitmap.after(previous: Bitmap): Bitmap { if (previous !== this) previous.recycle(); return this }
        try {
            source.kept()
            val warped = Geometry.warp(source, Quad.fromJson(page.quad)).kept().after(source)
            val options = Cleanup.Options.decode(page.cleanup) ?: if (clean) Cleanup.Options.ALL else Cleanup.Options.NONE
            val cropped = Cleanup.clean(warped, options).bitmap.kept().after(warped)
            val rotated = rotate(cropped, page.rotation * 90f).kept().after(cropped)
            val filtered = adjust(apply(page.scanFilter, rotated, page.soft), page.brightness, page.contrast).kept().after(rotated)
            val output = Composer.applyMarks(filtered, Mark.listFromJson(page.markup), store).kept().after(filtered)
            val written = save(output, store.rendered(page.id))
            val scale = 640f / max(output.width, output.height)
            val thumb = if (scale < 1f) Bitmap.createScaledBitmap(
                output, (output.width * scale).roundToInt(), (output.height * scale).roundToInt(), true
            ).kept() else output
            return save(thumb, store.thumb(page.id), 85) && written
        } finally {
            made.keys.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    /**
     * The finished page without redactions and signatures (for editing them), longest side capped.
     * A page without its own clean-up choice is cleaned when [clean] is on, as in [renderFiles].
     */
    fun renderBase(store: PageStore, page: PageEntity, maxSide: Int = 1800, clean: Boolean = true): Bitmap? {
        val source = decodeSource(store.source(page.id)) ?: return null
        val warped = Geometry.warp(source, Quad.fromJson(page.quad), maxSide)
        val options = Cleanup.Options.decode(page.cleanup) ?: if (clean) Cleanup.Options.ALL else Cleanup.Options.NONE
        val cropped = Cleanup.clean(warped, options).bitmap
        return adjust(apply(page.scanFilter, rotate(cropped, page.rotation * 90f), page.soft), page.brightness, page.contrast)
    }

    /** What the clean-up checks find on the cut-out page (before any clean-up), for the clean-up sheet. */
    fun cleanupReport(store: PageStore, page: PageEntity): Cleanup.Report? {
        val source = decodeSource(store.source(page.id)) ?: return null
        return Cleanup.report(Geometry.warp(source, Quad.fromJson(page.quad), 1600))
    }

    /** The look for a new page: black and white for text pages, Magic colour for pages with pictures. */
    fun autoLook(store: PageStore, pageId: String, quad: Quad?): ScanFilter {
        val source = decodeSource(store.source(pageId)) ?: return ScanFilter.MAGIC
        return if (Cleanup.isMostlyText(Geometry.warp(source, quad, 800))) ScanFilter.BW else ScanFilter.MAGIC
    }

    /** Source photo for the corner editor, longest side capped. */
    fun sourcePreview(store: PageStore, id: String, maxSide: Int = 1600): Bitmap? =
        decodeSource(store.source(id), maxSide)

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
        ScanFilter.MAGIC -> sharpened(magic(input, grayscale = false), if (soft) SOFT_SHARPEN_MAGIC else 0.4f)
        ScanFilter.GRAY -> gray(input)
        ScanFilter.BW -> sharpened(magic(input, grayscale = true), if (soft) SOFT_SHARPEN_BW else 0.5f)
    }

    /** Sharpens [page] and frees it (it is this look's own copy). */
    private fun sharpened(page: Bitmap, amount: Float): Bitmap =
        Cleanup.sharpen(page, amount).also { if (it !== page) page.recycle() }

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
     * Shadow-safe "Magic" look: each pixel is divided by the light falling on the paper there
     * ([paperLight]), which whitens the paper and removes shadows while dark headers, logos, stamps
     * and pictures keep their own colours. Black and white ([grayscale]) then runs a soft levels
     * curve, so thin and faint writing turns grey instead of vanishing.
     */
    private fun magic(input: Bitmap, grayscale: Boolean): Bitmap {
        val w = input.width
        val h = input.height
        val px = IntArray(w * h).also { input.getPixels(it, 0, w, 0, 0, w, h) }
        val light = paperLight(px, w, h, keepTint = !grayscale)
        val sw = light.w
        val sh = light.h
        val bgR = light.r
        val bgG = light.g
        val bgB = light.b
        val tone = if (grayscale) BW_TONE else MAGIC_TONE
        // Where each column falls between the columns of the small copy (pixel centres lined up).
        val colAt = IntArray(w)
        val colT = FloatArray(w)
        for (x in 0 until w) {
            val f = ((x + 0.5f) * sw / w - 0.5f).coerceIn(0f, (sw - 1).toFloat())
            colAt[x] = f.toInt()
            colT[x] = f - f.toInt()
        }
        Bands.rows(h) { band -> for (y in band) {
            val syf = ((y + 0.5f) * sh / h - 0.5f).coerceIn(0f, (sh - 1).toFloat())
            val sy0 = syf.toInt()
            val sy1 = min(sy0 + 1, sh - 1)
            val ty = syf - sy0
            for (x in 0 until w) {
                val sx0 = colAt[x]
                val sx1 = min(sx0 + 1, sw - 1)
                val tx = colT[x]
                val i00 = sy0 * sw + sx0
                val i01 = sy0 * sw + sx1
                val i10 = sy1 * sw + sx0
                val i11 = sy1 * sw + sx1
                val p = px[y * w + x]
                val r = (p shr 16 and 0xFF) / bilinear(bgR, i00, i01, i10, i11, tx, ty)
                val g = (p shr 8 and 0xFF) / bilinear(bgG, i00, i01, i10, i11, tx, ty)
                val b = (p and 0xFF) / bilinear(bgB, i00, i01, i10, i11, tx, ty)
                px[y * w + x] = if (grayscale) {
                    val l = toned(tone, 0.299f * r + 0.587f * g + 0.114f * b)
                    (0xFF shl 24) or (l shl 16) or (l shl 8) or l
                } else {
                    (0xFF shl 24) or (toned(tone, r) shl 16) or (toned(tone, g) shl 8) or toned(tone, b)
                }
            }
        } }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun bilinear(a: FloatArray, i00: Int, i01: Int, i10: Int, i11: Int, tx: Float, ty: Float): Float {
        val top = a[i00] * (1 - tx) + a[i01] * tx
        val bot = a[i10] * (1 - tx) + a[i11] * tx
        return max(1f, top * (1 - ty) + bot * ty)
    }

    /** Output levels for a pixel's share of the paper's light, in steps of 1/TONE_STEPS. */
    private const val TONE_STEPS = 800
    private const val TONE_SIZE = 1024

    /** Magic: close to unchanged up to light grey, then steeper, so paper (with its wrinkles) reaches white. */
    private val MAGIC_TONE = IntArray(TONE_SIZE) {
        val v = it / TONE_STEPS.toFloat()
        to8(0.7f + (v - 0.7f) * (if (v < 0.7f) 1.08f else 1.3f))
    }

    /** Black and white: levels from 0.25 to 0.93 with a bend that holds light greys down. */
    private val BW_TONE = IntArray(TONE_SIZE) {
        val v = it / TONE_STEPS.toFloat()
        to8(((v - 0.25f) / 0.68f).coerceIn(0f, 1f).pow(1.3f))
    }

    private fun toned(tone: IntArray, v: Float): Int = tone[min(TONE_SIZE - 1, (v * TONE_STEPS + 0.5f).toInt())]

    private fun to8(v: Float): Int = (v * 255f).roundToInt().coerceIn(0, 255)

    /** The light on the paper, per colour, on a small copy of the page. */
    private class Light(val w: Int, val h: Int, val r: FloatArray, val g: FloatArray, val b: FloatArray)

    /**
     * Estimates the paper's light on a copy of about 256 px. A closing (max, then min filter) takes
     * the text away but leaves shadow edges where they are. Only places that look like paper count:
     * bright enough for their surroundings and the page, and of the paper's own tint. Everything
     * else (headers, logos, pictures) takes the light of the paper around it.
     *
     * A page that is mostly a picture, or a picture with a paper margin all round, gets one even
     * light instead, and the paper's light never counts as darker than [DARKEST_PAPER], so dark pages
     * stay dark. With [keepTint], strongly coloured paper keeps its colour.
     */
    private fun paperLight(px: IntArray, w: Int, h: Int, keepTint: Boolean): Light {
        val scale = min(1f, 256f / max(w, h))
        val sw = (w * scale).roundToInt().coerceIn(1, w)
        val sh = (h * scale).roundToInt().coerceIn(1, h)
        val n = sw * sh
        val r = FloatArray(n)
        val g = FloatArray(n)
        val b = FloatArray(n)
        shrink(px, w, h, sw, sh, r, g, b)
        val side = min(sw, sh)
        val radius = max(2, side / 24)
        for (ch in arrayOf(r, g, b)) {
            maxFilter(ch, sw, sh, radius)
            minFilter(ch, sw, sh, radius)
        }
        val luma = FloatArray(n) { 0.299f * r[it] + 0.587f * g[it] + 0.114f * b[it] }
        val sorted = luma.copyOf().also { it.sort() }
        val bright = sorted[n * 3 / 4]
        val top = sorted[min(n - 1, (n * 0.98f).toInt())]

        // The paper's tint: the colour of the page's brightest quarter.
        var sumR = 0.0; var sumG = 0.0; var sumB = 0.0; var sumL = 0.0
        for (i in 0 until n) if (luma[i] >= bright) { sumR += r[i]; sumG += g[i]; sumB += b[i]; sumL += luma[i] }
        val total = max(1.0, sumL)
        val tintR = (sumR / total).toFloat()
        val tintG = (sumG / total).toFloat()
        val tintB = (sumB / total).toFloat()

        // Light of the brightest things around each place.
        val near = luma.copyOf()
        val reach = max(4, side / 5)
        maxFilter(near, sw, sh, reach)
        boxBlur(near, sw, sh, reach)

        // How far each place is from the paper's tint; too dark to be paper: far off.
        val off = FloatArray(n)
        var likely = 0
        for (i in 0 until n) {
            val l = max(1f, luma[i])
            off[i] = if (luma[i] <= 0.5f * near[i] || luma[i] <= 0.25f * top) Float.MAX_VALUE
            else max(abs(r[i] / l - tintR), max(abs(g[i] / l - tintG), abs(b[i] / l - tintB)))
            if (off[i] < 0.15f) likely++
        }
        // With little paper in sight the tint must match closely, or a pale sky would pass for paper.
        val limit = 0.06f + 0.09f * ((likely / n.toFloat() - 0.4f) / 0.25f).coerceIn(0f, 1f)
        val paper = FloatArray(n) { if (off[it] < limit) 1f else 0f }
        minFilter(paper, sw, sh, 2) // clear of the mixed pixels along dark areas
        var count = 0
        for (v in paper) if (v > 0f) count++

        if (count < n / 4 || framed(luma, sw, sh)) {
            val even = max(top, DARKEST_PAPER)
            for (ch in arrayOf(r, g, b)) ch.fill(even)
            return Light(sw, sh, r, g, b)
        }

        var meanR = 0f; var meanG = 0f; var meanB = 0f
        for (ch in arrayOf(r, g, b)) {
            var sum = 0.0
            for (i in 0 until n) { ch[i] *= paper[i]; sum += ch[i] }
            val mean = (sum / count).toFloat()
            if (ch === r) meanR = mean else if (ch === g) meanG = mean else meanB = mean
        }
        spread(r, g, b, paper, sw, sh)

        val hi = max(1f, max(meanR, max(meanG, meanB)))
        val saturation = (hi - min(meanR, min(meanG, meanB))) / hi
        val keep = if (keepTint) ((saturation - 0.35f) / 0.15f).coerceIn(0f, 1f) else 0f
        val lift = max(1f, DARKEST_PAPER / hi)
        for (i in 0 until n) {
            val m = max(r[i], max(g[i], b[i]))
            r[i] = (r[i] * (1 - keep) + m * keep) * lift
            g[i] = (g[i] * (1 - keep) + m * keep) * lift
            b[i] = (b[i] * (1 - keep) + m * keep) * lift
        }
        return Light(sw, sh, r, g, b)
    }

    /** Paper darker than this in the photo is taken to be dark paper, not white paper in poor light. */
    private const val DARKEST_PAPER = 100f

    /** The page averaged down to [sw] x [sh]. */
    private fun shrink(px: IntArray, w: Int, h: Int, sw: Int, sh: Int, r: FloatArray, g: FloatArray, b: FloatArray) {
        Bands.rows(sh) { band -> for (sy in band) {
            val y0 = (sy.toLong() * h / sh).toInt()
            val y1 = ((sy + 1).toLong() * h / sh).toInt()
            for (sx in 0 until sw) {
                val x0 = (sx.toLong() * w / sw).toInt()
                val x1 = ((sx + 1).toLong() * w / sw).toInt()
                var sr = 0; var sg = 0; var sb = 0
                for (y in y0 until y1) for (i in y * w + x0 until y * w + x1) {
                    val p = px[i]
                    sr += p shr 16 and 0xFF; sg += p shr 8 and 0xFF; sb += p and 0xFF
                }
                val k = 1f / ((y1 - y0) * (x1 - x0))
                val o = sy * sw + sx
                r[o] = sr * k; g[o] = sg * k; b[o] = sb * k
            }
        } }
    }

    /** True for a picture with a lighter margin on all four sides (a shadow always reaches some edge). */
    private fun framed(luma: FloatArray, w: Int, h: Int): Boolean {
        val side = min(w, h)
        if (side < 32) return false
        val edge = max(2, side / 50)
        val inAt = side / 8
        val inner = max(2, side / 24)
        val buffer = FloatArray(max(w, h) * max(edge, inner))
        // Middle value of the strip [from, from + size), counted inwards from side 0 top, 1 bottom, 2 left, 3 right.
        fun middle(which: Int, from: Int, size: Int): Float {
            val length = if (which < 2) w else h
            var k = 0
            for (d in from until from + size) for (t in 0 until length) {
                buffer[k++] = luma[when (which) {
                    0 -> d * w + t
                    1 -> (h - 1 - d) * w + t
                    2 -> t * w + d
                    else -> t * w + w - 1 - d
                }]
            }
            java.util.Arrays.sort(buffer, 0, k)
            return buffer[k / 2]
        }
        for (which in 0 until 4) {
            if (middle(which, 1, edge) <= 1.25f * max(1f, middle(which, inAt, inner))) return false
        }
        return true
    }

    /**
     * Fills the places without paper from the paper around them: averages over ever wider squares,
     * each counting far less than the one before, so the nearest paper decides and no seams show.
     * [r], [g], [b] come in already multiplied by [paper] (1 = paper, 0 = not).
     */
    private fun spread(r: FloatArray, g: FloatArray, b: FloatArray, paper: FloatArray, w: Int, h: Int) {
        val n = w * h
        val outR = FloatArray(n); val outG = FloatArray(n); val outB = FloatArray(n); val weight = FloatArray(n)
        val tr = FloatArray(n); val tg = FloatArray(n); val tb = FloatArray(n); val tp = FloatArray(n)
        var k = 1f
        var radius = 2
        while (true) {
            System.arraycopy(r, 0, tr, 0, n); boxBlur(tr, w, h, radius)
            System.arraycopy(g, 0, tg, 0, n); boxBlur(tg, w, h, radius)
            System.arraycopy(b, 0, tb, 0, n); boxBlur(tb, w, h, radius)
            System.arraycopy(paper, 0, tp, 0, n); boxBlur(tp, w, h, radius)
            for (i in 0 until n) if (tp[i] > 1e-6f) { // below that only rounding is left
                outR[i] += k * tr[i]; outG[i] += k * tg[i]; outB[i] += k * tb[i]; weight[i] += k * tp[i]
            }
            if (radius >= max(w, h)) break
            k *= 0.02f
            radius *= 2
        }
        for (i in 0 until n) {
            val d = max(weight[i], 1e-30f)
            r[i] = outR[i] / d; g[i] = outG[i] / d; b[i] = outB[i] / d
        }
        boxBlur(r, w, h, 2); boxBlur(g, w, h, 2); boxBlur(b, w, h, 2)
    }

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
            var m = Float.NEGATIVE_INFINITY
            for (k in max(0, x - r)..min(w - 1, x + r)) m = max(m, a[y * w + k])
            tmp[y * w + x] = m
        }
        for (y in 0 until h) for (x in 0 until w) {
            var m = Float.NEGATIVE_INFINITY
            for (k in max(0, y - r)..min(h - 1, y + r)) m = max(m, tmp[k * w + x])
            a[y * w + x] = m
        }
    }

    private fun minFilter(a: FloatArray, w: Int, h: Int, r: Int) {
        for (i in a.indices) a[i] = -a[i]
        maxFilter(a, w, h, r)
        for (i in a.indices) a[i] = -a[i]
    }

    /** Mean over a square of side 2r + 1, cut off at the edges. The sums slide along, so any radius costs the same. */
    private fun boxBlur(a: FloatArray, w: Int, h: Int, r: Int) {
        val tmp = FloatArray(a.size)
        for (y in 0 until h) slide(a, tmp, y * w, 1, w, r)
        for (x in 0 until w) slide(tmp, a, x, w, h, r)
    }

    private fun slide(from: FloatArray, to: FloatArray, start: Int, step: Int, n: Int, r: Int) {
        var sum = 0.0
        for (i in 0 until min(r, n)) sum += from[start + i * step]
        for (i in 0 until n) {
            if (i + r < n) sum += from[start + (i + r) * step]
            if (i - r - 1 >= 0) sum -= from[start + (i - r - 1) * step]
            to[start + i * step] = (sum / (min(n - 1, i + r) - max(0, i - r) + 1)).toFloat()
        }
    }
}
