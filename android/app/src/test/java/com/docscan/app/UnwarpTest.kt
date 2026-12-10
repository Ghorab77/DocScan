package com.docscan.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.image.Unwarp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * The curved-page model (UVDoc on ONNX Runtime) on a drawn photo: a page of text lines bowed
 * upwards in the middle (like a bent sheet) on a desk. After flattening, the text lines must be
 * straight again: the rows between lines are blank across the page, which they are not while the
 * lines bow by more than their spacing.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnwarpTest {
    private val w = 600
    private val h = 800

    private val model by lazy {
        Unwarp.get(ApplicationProvider.getApplicationContext())
            ?: error("Unwarp model did not load (assets/${Unwarp.ASSET})")
    }

    /** Flat page: 14 lines of words, dark grey on paper, page from (80, 90) to (520, 710). */
    private fun flatPage(): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(236, 236, 236))
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(40, 40, 40); textSize = 22f; typeface = Typeface.DEFAULT_BOLD
        }
        val words = "the quick brown fox jumps over a lazy dog page scan book light paper".split(" ")
        val rnd = Random(3)
        for (k in 0 until 14) {
            val y = 150f + k * 36
            var x = 110f
            while (true) {
                val word = words[rnd.nextInt(words.size)]
                val tw = ink.measureText(word)
                if (x + tw > 490f) break
                canvas.drawText(word, x, y, ink)
                x += tw + 10f
            }
        }
        return bmp
    }

    /** The page bent: each column of the page lifted by up to [lift] px in the middle, on a desk. */
    private fun bentPhoto(lift: Float): Bitmap {
        val flat = IntArray(w * h).also { flatPage().getPixels(it, 0, w, 0, 0, w, h) }
        val out = IntArray(w * h) { Color.rgb(140, 110, 90) }
        for (x in 80 until 520) {
            val d = -(lift * sin(PI * (x - 80) / 440.0)).roundToInt()
            for (y in 90 until 710) {
                val yy = y + d
                if (yy in 0 until h) out[yy * w + x] = flat[y * w + x]
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Share of rows, in the middle of the picture, with (almost) no ink across the middle 60 % of
     * its width. Straight text lines leave blank rows between them; bowed lines fill every row.
     */
    private fun blankRows(bmp: Bitmap): Double {
        val bw = bmp.width; val bh = bmp.height
        val x0 = (bw * 0.2).toInt(); val x1 = (bw * 0.8).toInt()
        val y0 = (bh * 0.15).toInt(); val y1 = (bh * 0.85).toInt()
        val px = IntArray(bw * bh).also { bmp.getPixels(it, 0, bw, 0, 0, bw, bh) }
        var blank = 0
        for (y in y0 until y1) {
            var ink = 0
            for (x in x0 until x1) {
                val p = px[y * bw + x]
                if (((p shr 16 and 0xFF) + (p shr 8 and 0xFF) + (p and 0xFF)) / 3 < 110) ink++
            }
            if (ink < 0.02 * (x1 - x0)) blank++
        }
        return blank.toDouble() / (y1 - y0)
    }

    @Test fun bentPageComesOutWithStraightLines() {
        val photo = bentPhoto(40f)
        val before = blankRows(photo)
        val flat = model.flatten(photo)
        assertNotNull("model refused a bent page", flat)
        assertEquals(photo.width, flat!!.width)
        assertEquals(photo.height, flat.height)
        val after = blankRows(flat)
        assertTrue("blank rows between lines: before $before, after $after", before < 0.25 && after > 0.35 && after > before + 0.2)
    }

    @Test fun flatPageStaysReadable() {
        // Already flat: lines must stay straight (the model only trims the desk around the page).
        val flat = model.flatten(bentPhoto(0f))
        assertNotNull(flat)
        assertTrue("blank rows after: ${blankRows(flat!!)}", blankRows(flat) > 0.35)
    }

    @Test fun nonsenseGridIsRefused() {
        val n = 2 * 45 * 31
        assertFalse(Unwarp.plausible(FloatArray(n)))                      // everything on one point
        assertFalse(Unwarp.plausible(FloatArray(n) { Float.NaN }))
        // Identity grid (the whole photo, already flat) is fine.
        val identity = FloatArray(n) { i ->
            val k = i % (45 * 31); val r = k / 31; val c = k % 31
            if (i < 45 * 31) -1f + 2f * c / 30 else -1f + 2f * r / 44
        }
        assertTrue(Unwarp.plausible(identity))
        // Through the identity grid the picture comes back unchanged.
        val src = bentPhoto(20f)
        val back = Unwarp.remap(src, identity)
        val a = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
        val b = IntArray(w * h).also { back.getPixels(it, 0, w, 0, 0, w, h) }
        var off = 0
        for (i in a.indices) if (kotlin.math.abs((a[i] and 0xFF) - (b[i] and 0xFF)) > 2) off++
        assertTrue("pixels changed by the identity grid: $off", off < a.size / 1000)
    }
}
