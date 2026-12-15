package com.docscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.data.PageEntity
import com.docscan.app.data.ScanFilter
import com.docscan.app.image.Bands
import com.docscan.app.image.Cleanup
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.PageStore
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.util.UUID
import kotlin.random.Random

/**
 * How long saving a page takes on a big photo (3000 x 4000, a 12 MP phone). The numbers are the
 * GitHub runner's, not a phone's, so only generous limits are asserted; they are printed (and as a
 * GitHub Actions notice) for the owner to compare before and after a change.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderSpeedTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val w = 3000
    private val h = 4000

    /** Paper with a lighting gradient, lines of text-like dark strokes, and a little noise. */
    private fun testPage(): Bitmap {
        val px = IntArray(w * h)
        val rnd = Random(7)
        for (y in 0 until h) {
            val line = (y / 56) % 2 == 0 && y > 300 && y < h - 300 && (y % 56) in 14..38
            for (x in 0 until w) {
                val light = 232 - (x * 30 / w) - (y * 24 / h)
                var v = light + rnd.nextInt(-3, 4)
                if (line && x in 300 until w - 300 && (x / 22) % 5 != 4 && (x / 22 + y / 56) % 7 != 0) v = 55 + rnd.nextInt(0, 30)
                val c = v.coerceIn(0, 255)
                px[y * w + x] = Color.rgb(c, c - 4, (c - 14).coerceAtLeast(0))
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun ms(block: () -> Unit): Long {
        val t = System.nanoTime(); block(); return (System.nanoTime() - t) / 1_000_000
    }

    @Test fun savingABigPageIsNotSlow() {
        val store = PageStore(context)
        val src = testPage()
        val results = mutableListOf<String>()
        fun render(name: String, filter: ScanFilter, cleanup: String) {
            val id = UUID.randomUUID().toString()
            ImageProcessor.save(src, store.source(id), 90)
            val page = PageEntity(id = id, documentId = 1, position = 0, filter = filter.name, cleanup = cleanup)
            val first = ms { ImageProcessor.renderFiles(store, page) }   // includes warming up
            val second = ms { ImageProcessor.renderFiles(store, page) }
            assertTrue("$name wrote nothing", store.rendered(id).length() > 0)
            assertTrue("$name took $second ms", second < 60_000)
            results += "$name ${second} ms (first run $first ms)"
        }
        render("original", ScanFilter.ORIGINAL, "none")
        render("bw", ScanFilter.BW, "none")
        render("magic", ScanFilter.MAGIC, "none")
        render("magic+cleanup", ScanFilter.MAGIC, "fingers,edges,moire")

        // The unsharp pass alone: all bands against one band (same result, see below).
        val cores = Runtime.getRuntime().availableProcessors()
        val banded = ms { Cleanup.sharpen(src, 0.6f).recycle() }
        val bandedAgain = ms { Cleanup.sharpen(src, 0.6f).recycle() }
        val one: Long
        val oneAgain: Long
        Bands.limit = 1
        try {
            one = ms { Cleanup.sharpen(src, 0.6f).recycle() }
            oneAgain = ms { Cleanup.sharpen(src, 0.6f).recycle() }
        } finally { Bands.limit = Int.MAX_VALUE }
        results += "unsharp banded ${bandedAgain} ms (first $banded) vs one band ${oneAgain} ms (first $one) on $cores cores"
        assertTrue("unsharp took $bandedAgain ms", bandedAgain < 60_000 && oneAgain < 60_000)

        val line = "Render speed 3000x4000: " + results.joinToString("; ")
        println(line)
        println("::notice::$line")
    }

    @Test fun oneBandGivesTheSamePixelsAsMany() {
        val p = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        val rnd = Random(3)
        p.setPixels(IntArray(300 * 200) { Color.rgb(rnd.nextInt(256), rnd.nextInt(256), rnd.nextInt(256)) }, 0, 300, 0, 0, 300, 200)
        val many = Cleanup.sharpen(p, 0.6f)
        Bands.limit = 1
        val single = try { Cleanup.sharpen(p, 0.6f) } finally { Bands.limit = Int.MAX_VALUE }
        val a = IntArray(300 * 200).also { many.getPixels(it, 0, 300, 0, 0, 300, 200) }
        val b = IntArray(300 * 200).also { single.getPixels(it, 0, 300, 0, 0, 300, 200) }
        assertTrue("banded and single-band pictures differ", a.contentEquals(b))
    }
}
