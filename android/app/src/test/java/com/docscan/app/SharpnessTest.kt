package com.docscan.app

import android.graphics.Bitmap
import com.docscan.app.image.Quad
import com.docscan.app.image.Sharpness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

/**
 * The camera's blur check (capture-quality plan step 6) and the book page-turn detector (step 7),
 * on drawn grey pages: a page of text lines, the same page box-blurred, and a different page.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SharpnessTest {
    /** The page's place in the frame (normalised TL, TR, BR, BL). */
    private val pageQuad = Quad(floatArrayOf(0.15f, 0.12f, 0.85f, 0.12f, 0.85f, 0.88f, 0.15f, 0.88f))

    /** A grey frame: dark desk, white page, rows of dark word blocks [lh] px tall with [gap] px between. */
    private fun page(w: Int, h: Int, lh: Int, gap: Int, seed: Int): IntArray {
        val r = Random(seed)
        val img = IntArray(w * h) { 60 }
        val x0 = (w * 0.15).toInt(); val y0 = (h * 0.12).toInt(); val x1 = (w * 0.85).toInt(); val y1 = (h * 0.88).toInt()
        for (y in y0 until y1) for (x in x0 until x1) img[y * w + x] = 235
        var y = y0 + 12
        while (y < y1 - 12) {
            val len = (0.5 + r.nextDouble() * 0.45) * (x1 - x0 - 24)
            var x = x0 + 12
            while (x < x0 + 12 + len) {
                val ww = r.nextInt(2, 7) * lh / 2 + 1
                for (yy in y until minOf(y + lh, h)) for (xx in x until minOf(x + ww, w)) img[yy * w + xx] = 40
                x += ww + gap
            }
            y += lh + gap + r.nextInt(0, 3)
        }
        return img
    }

    /** Box blur of radius [rad] (a (2 rad + 1) square average), edges clamped. */
    private fun boxBlur(src: IntArray, w: Int, h: Int, rad: Int): IntArray {
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0; var n = 0
            for (dy in -rad..rad) for (dx in -rad..rad) {
                val xx = (x + dx).coerceIn(0, w - 1); val yy = (y + dy).coerceIn(0, h - 1)
                s += src[yy * w + xx]; n++
            }
            out[y * w + x] = s / n
        }
        return out
    }

    private fun noisy(src: IntArray, sigma: Double, seed: Int): IntArray {
        val r = java.util.Random(seed.toLong())
        return IntArray(src.size) { (src[it] + r.nextGaussian() * sigma).toInt().coerceIn(0, 255) }
    }

    @Test fun sharpPageHasMoreLaplacianEnergyThanBlurredPage() {
        val w = 960; val h = 720
        val sharp = page(w, h, 6, 6, 1)
        val blurred = boxBlur(sharp, w, h, 2)
        val vs = Sharpness.laplacianVariance(sharp, w, h, pageQuad)
        val vb = Sharpness.laplacianVariance(blurred, w, h, pageQuad)
        assertTrue("sharp $vs vs blurred $vb", vs > vb * 10)
    }

    @Test fun blurCheckTellsSharpFromBlurred() {
        val w = 960; val h = 720
        val sharp = page(w, h, 6, 6, 2)
        val s = Sharpness.judge(sharp, w, h, pageQuad)
        assertFalse("sharp page called blurry (ratio ${s.softRatio}, detail ${s.detail})", s.blurry)
        assertFalse("camera noise made a sharp page blurry", Sharpness.isBlurry(noisy(sharp, 3.0, 1), w, h, pageQuad))
        for (rad in listOf(2, 3, 5)) {
            val b = Sharpness.judge(boxBlur(sharp, w, h, rad), w, h, pageQuad)
            assertTrue("box blur $rad not caught (ratio ${b.softRatio}, detail ${b.detail})", b.blurry)
        }
        // Blank paper has nothing to judge: never blurry.
        assertFalse(Sharpness.isBlurry(IntArray(w * h) { 230 }, w, h, pageQuad))
    }

    @Test fun blurCheckOnAPhoto() {
        val w = 1920; val h = 1440
        val sharp = page(w, h, 12, 12, 3)
        fun bitmap(luma: IntArray) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(IntArray(luma.size) { val v = luma[it]; (0xFF shl 24) or (v shl 16) or (v shl 8) or v }, 0, w, 0, 0, w, h)
        }
        assertFalse("sharp photo called blurry", Sharpness.isBlurry(bitmap(sharp), pageQuad))
        assertTrue("blurred photo not caught", Sharpness.isBlurry(bitmap(boxBlur(sharp, w, h, 5)), pageQuad))
    }

    @Test fun pageChangedDetector() {
        val w = 240; val h = 320
        val a = page(w, h, 2, 2, 10)
        val sigA = Sharpness.pageSignature(a, w, h, pageQuad)
        // Same spread, phone moved 2 px, a little brighter, sensor noise, outline found 1 px off.
        val moved = IntArray(w * h) { i -> val x = i % w; val y = i / w; a[y * w + (x - 2).coerceIn(0, w - 1)] + 10 }
        val movedQuad = Quad(FloatArray(8) { pageQuad.c[it] + if (it % 2 == 0) 3f / w else 0f })
        val sigMoved = Sharpness.pageSignature(noisy(moved, 3.0, 2), w, h, movedQuad)
        assertFalse(
            "same page counted as turned (diff ${Sharpness.meanAbsDiff(sigA, sigMoved)})",
            Sharpness.pageChanged(sigA, sigMoved),
        )
        // The next spread: other text.
        for (seed in 11..13) {
            val sigB = Sharpness.pageSignature(page(w, h, 2, 2, seed), w, h, pageQuad)
            assertTrue("turned page not seen (diff ${Sharpness.meanAbsDiff(sigA, sigB)})", Sharpness.pageChanged(sigA, sigB))
        }
        // Nothing shot yet: any page is new.
        assertTrue(Sharpness.pageChanged(null, sigA))
    }

    @Test fun frameDifference() {
        val a = page(240, 320, 2, 2, 20)
        assertEquals(0.0, Sharpness.meanAbsDiff(a, a, 2), 0.0)
        val b = page(240, 320, 2, 2, 21)
        assertTrue(Sharpness.meanAbsDiff(a, b, 2) > 0.0)
        assertEquals(255.0, Sharpness.meanAbsDiff(a, IntArray(3)), 0.0)
    }
}
