package com.docscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.test.platform.app.InstrumentationRegistry
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.NewPage
import com.docscan.app.data.Repository
import com.docscan.app.image.Quad
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.random.Random

/** The welcome slides are over ([seen]), or still to come. Runs before the app starts. */
class Welcome(private val seen: Boolean = true) : org.junit.rules.ExternalResource() {
    override fun before() { TestData.repo.settings.welcomeSeen = seen }
}

/** Pictures and documents made inside the tests, so no files are needed on the device. */
object TestData {
    val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    val repo: Repository get() = Repository.get(context)

    /** Corners of the paper in [photo], normalized: TL, TR, BR, BL. */
    val PAPER = floatArrayOf(0.14f, 0.10f, 0.88f, 0.13f, 0.84f, 0.90f, 0.10f, 0.86f)

    val ENGLISH = listOf("INVOICE 4471", "TOTAL 1250", "VAT 175")
    val ARABIC = listOf("فاتورة رقم ٤٤٧١", "المجموع ١٢٥٠", "ضريبة ١٧٥")

    /** Text written on white, like a scanned page. */
    fun textPage(lines: List<String>, width: Int = 1400, height: Int = 1000, rtl: Boolean = false): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 72f }
        var y = 80f
        for (line in lines) {
            val layout = StaticLayout.Builder.obtain(line, 0, line.length, paint, width - 160)
                .setAlignment(if (rtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
                .build()
            canvas.save(); canvas.translate(80f, y); layout.draw(canvas); canvas.restore()
            y += layout.height + 60f
        }
        return bmp
    }

    /** A phone photo: white paper with text, a little tilted, on a dark table. */
    fun photo(width: Int = 1500, height: Int = 2000, lines: List<String> = ENGLISH + ARABIC): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(52, 46, 40))
        val p = PAPER
        val paper = Path().apply {
            moveTo(p[0] * width, p[1] * height)
            for (i in 1 until 4) lineTo(p[i * 2] * width, p[i * 2 + 1] * height)
            close()
        }
        canvas.drawPath(paper, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(246, 244, 238) })
        // Text in the middle of the paper.
        val text = textPage(lines, 900, 1100)
        val textPaint = Paint().apply { isFilterBitmap = true }
        canvas.drawBitmap(text, null, android.graphics.RectF(0.24f * width, 0.25f * height, 0.76f * width, 0.72f * height), textPaint)
        return bmp
    }

    /** A long, non-repeating picture for the Long page stitcher. */
    fun tallPattern(width: Int = 1240, height: Int = 3000): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val r = Random(7)
        val paint = Paint()
        repeat(500) {
            paint.color = Color.rgb(r.nextInt(256), r.nextInt(256), r.nextInt(256))
            val x = r.nextInt(width).toFloat(); val y = r.nextInt(height).toFloat()
            canvas.drawRect(x, y, x + 20 + r.nextInt(200), y + 10 + r.nextInt(60), paint)
        }
        return bmp
    }

    /** Adds a one-page document straight through the repository; returns its id. */
    fun addDocument(tags: List<String> = emptyList(), withQuad: Boolean = true): Long = runBlocking {
        val file = repo.saveCapture(photo())
        repo.addPages(null, listOf(NewPage(file, if (withQuad) Quad(PAPER.copyOf()) else null)), tags)!!
    }

    fun document(id: Long): DocumentWithPages? = runBlocking { repo.document(id) }

    /** Waits until [check] passes, or fails with [what] after [seconds]. */
    fun waitFor(what: String, seconds: Int = 60, explain: (() -> String)? = null, check: () -> Boolean) = runBlocking {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (System.currentTimeMillis() < end) {
            if (runCatching(check).getOrDefault(false)) return@runBlocking
            delay(250)
        }
        val more = explain?.let { "; " + runCatching(it).getOrElse { e -> "($e)" } } ?: ""
        throw AssertionError("Timed out after $seconds s waiting for: $what$more")
    }

    /** Waits for text recognition of every page of the document. */
    fun waitForOcr(id: Long, seconds: Int = 300): DocumentWithPages {
        waitFor("text recognition", seconds) { document(id)!!.pages.all { it.ocrJson != null } }
        return document(id)!!
    }

    /** 0..1 similarity (1 = same) between two strings. */
    fun similarity(a: String, b: String): Float {
        if (a.isEmpty() && b.isEmpty()) return 1f
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        return 1f - d[a.length][b.length].toFloat() / maxOf(a.length, b.length)
    }

    /** Best match of [word] inside any line of [text] (sliding window), both ways round for RTL. */
    fun bestMatch(text: String, word: String): Float {
        var best = 0f
        for (line in text.lines()) for (candidate in listOf(line, line.reversed())) {
            if (candidate.length < word.length) { best = maxOf(best, similarity(candidate, word)); continue }
            for (s in 0..candidate.length - word.length) best = maxOf(best, similarity(candidate.substring(s, s + word.length), word))
        }
        return best
    }

    /** Lets the app write to the gallery on Android 8-9 (Android 10+ needs no permission). */
    fun allowGalleryWrites() {
        if (android.os.Build.VERSION.SDK_INT < 29) {
            // grantRuntimePermission(String, String) only exists from Android 9; "pm grant" works on 8 too.
            // Read the output to the end so the command has finished before the test goes on.
            for (p in listOf(android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                InstrumentationRegistry.getInstrumentation().uiAutomation
                    .executeShellCommand("pm grant ${context.packageName} $p")
                    .use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { s -> s.readBytes() } }
            }
            // Android 8-9 may apply the grant only to new processes (the app then saves through the
            // media store); give it a moment in case this process does pick it up. Wait until
            // shared storage is writable, as it is by the time a person has tapped Allow.
            @Suppress("DEPRECATION")
            val pictures = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES)
            val probe = java.io.File(pictures, ".docscan-probe")
            val end = System.currentTimeMillis() + 3_000
            while (System.currentTimeMillis() < end) {
                if (runCatching { pictures.mkdirs(); probe.writeText("ok"); probe.delete() }.getOrDefault(false)) break
                Thread.sleep(300)
            }
        }
    }

    // Android 8-9 may name the row after the file path only, so match the name or the path.
    @Suppress("DEPRECATION")
    private val GALLERY_MATCH = "${android.provider.MediaStore.Images.Media.DISPLAY_NAME} LIKE ? OR ${android.provider.MediaStore.Images.Media.DATA} LIKE ?"
    private fun galleryArgs(prefix: String) = arrayOf("$prefix%", "%/$prefix%")

    /** Pictures in the gallery whose file name starts with [prefix]. */
    fun galleryCount(prefix: String): Int {
        val images = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        return context.contentResolver.query(images, arrayOf(android.provider.MediaStore.Images.Media._ID), GALLERY_MATCH, galleryArgs(prefix), null)?.use { it.count } ?: 0
    }

    /** What the gallery holds for [prefix] plus the newest pictures, for failure messages. */
    fun galleryDump(prefix: String): String {
        val m = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val cols = arrayOf(android.provider.MediaStore.Images.Media.DISPLAY_NAME, android.provider.MediaStore.Images.Media.DATA, android.provider.MediaStore.Images.Media.SIZE)
        fun rows(sel: String?, args: Array<String>?) = context.contentResolver.query(m, cols, sel, args, "${android.provider.MediaStore.Images.Media._ID} DESC")?.use { c ->
            buildList { while (c.moveToNext() && size < 5) add("${c.getString(0)} @ ${c.getString(1)} (${c.getLong(2)} B)") }
        }
        @Suppress("DEPRECATION")
        val files = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES).path)
            .listFiles()?.filter { it.name.startsWith(prefix) }?.map { "${it.name} ${it.length()} B" }
        return "matching rows ${rows(GALLERY_MATCH, galleryArgs(prefix))}, newest rows ${rows(null, null)}, files in Pictures $files"
    }

    /** Removes the test pictures again. */
    fun galleryDelete(prefix: String) {
        val images = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        runCatching { context.contentResolver.delete(images, GALLERY_MATCH, galleryArgs(prefix)) }
    }
}
