package com.docscan.app

import android.graphics.Bitmap
import com.docscan.app.image.Bands
import com.docscan.app.image.Cleanup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Page clean-up (docs/capture-quality-plan.md, steps 15 to 19) on drawn pages: a desk strip,
 * a finger, a screen pattern, a colour picture, and a soft edge to sharpen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CleanupTest {
    private fun rgb(r: Int, g: Int, b: Int) =
        (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    private fun lum(c: Int) = ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000

    private class Page(val w: Int, val h: Int, val px: IntArray, val ink: BooleanArray) {
        fun bitmap(): Bitmap = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Paper with lines of irregular "words" between [x0] and [x1]; [ink] marks the letter pixels. */
    private fun page(
        w: Int = 400, h: Int = 560, paper: Int = rgb(245, 245, 242), x0: Int = 40, x1: Int = w - 40,
        noise: Int = 3, seed: Int = 1,
    ): Page {
        val rnd = Random(seed)
        val ink = BooleanArray(w * h)
        var y0 = 40
        while (y0 < h - 40) {
            var x = x0
            while (x < x1 - 12) {
                val gw = 4 + rnd.nextInt(7)
                if (rnd.nextFloat() < 0.15f) { x += gw + 6; continue }
                val top = y0 + rnd.nextInt(3)
                for (y in top until y0 + 12) for (xx in x until x + 2) ink[y * w + xx] = true
                for (y in y0 + 5 until y0 + 7) for (xx in x until min(x1, x + gw)) ink[y * w + xx] = true
                x += gw + 3
            }
            y0 += 22
        }
        val px = IntArray(w * h) { i ->
            val n = if (noise > 0) rnd.nextInt(-noise, noise + 1) else 0
            if (ink[i]) rgb(40 + n, 40 + n, 40 + n)
            else rgb((paper shr 16 and 0xFF) + n, (paper shr 8 and 0xFF) + n, (paper and 0xFF) + n)
        }
        return Page(w, h, px, ink)
    }

    private fun pixels(b: Bitmap): IntArray = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    private fun darkCount(px: IntArray, w: Int, xs: IntRange, ys: IntRange): Int {
        var n = 0
        for (y in ys) for (x in xs) if (lum(px[y * w + x]) < 110) n++
        return n
    }

    // ---- Step 19: desk strips

    @Test fun deskStripOnOneSideIsPaintedWithPaper() {
        // Text starts 12 px from the left edge and stops 15 px before a 40 px brown desk strip on the right.
        val p = page(x0 = 12, x1 = 345)
        val rnd = Random(4)
        for (y in 0 until p.h) for (x in 360 until p.w) {
            val n = rnd.nextInt(-8, 9)
            p.px[y * p.w + x] = rgb(120 + n, 82 + n, 50 + n)
        }
        val before = p.bitmap()
        assertTrue(Cleanup.report(before).edges)
        val out = pixels(Cleanup.cleanEdges(before))

        // The strip is now paper-coloured.
        var strip = 0
        for (y in 0 until p.h) for (x in 360 until p.w) if (lum(out[y * p.w + x]) > 220) strip++
        assertTrue("strip cleaned: $strip of ${p.h * 40}", strip >= p.h * 40 * 0.97)
        // The text next to the left edge and next to the strip is untouched.
        val left = 0 until 40
        val right = 300 until 350
        assertEquals(darkCount(p.px, p.w, left, 0 until p.h), darkCount(out, p.w, left, 0 until p.h))
        assertEquals(darkCount(p.px, p.w, right, 0 until p.h), darkCount(out, p.w, right, 0 until p.h))
        assertTrue(darkCount(p.px, p.w, left, 0 until p.h) > 100)
    }

    @Test fun looseSpecksNearTheBorderArePaintedButTextIsKept() {
        // Text from 40 px in; a dark 4 x 4 speck alone in the left margin, another in the bottom margin,
        // and a page number in the bottom margin made of three small marks side by side.
        val p = page()
        fun dot(x0: Int, y0: Int, size: Int) { for (y in y0 until y0 + size) for (x in x0 until x0 + size) p.px[y * p.w + x] = rgb(30, 30, 30) }
        dot(8, 300, 4)
        dot(90, p.h - 10, 4)
        dot(196, p.h - 14, 3); dot(201, p.h - 14, 3); dot(206, p.h - 14, 3)
        val before = p.bitmap()
        assertTrue(Cleanup.report(before).edges)
        val out = pixels(Cleanup.clean(before, Cleanup.Options(fingers = false, edges = true, moire = false)).bitmap)
        assertEquals(0, darkCount(out, p.w, 0 until 20, 290 until 315))
        assertEquals(0, darkCount(out, p.w, 80 until 105, p.h - 20 until p.h))
        // The page number (marks next to each other) and all the text stay.
        assertEquals(darkCount(p.px, p.w, 190 until 215, p.h - 20 until p.h), darkCount(out, p.w, 190 until 215, p.h - 20 until p.h))
        assertTrue(darkCount(out, p.w, 190 until 215, p.h - 20 until p.h) >= 27)
        assertEquals(darkCount(p.px, p.w, 30 until p.w - 30, 30 until p.h - 30), darkCount(out, p.w, 30 until p.w - 30, 30 until p.h - 30))
        // Turned off with the "edges" fix.
        assertSame(before, Cleanup.clean(before, Cleanup.Options(fingers = false, edges = false, moire = false)).bitmap)
    }

    @Test fun cleanPageHasNothingToClean() {
        val p = page(x0 = 12, x1 = 388)
        val report = Cleanup.report(p.bitmap())
        assertFalse(report.toString(), report.any)
        val b = p.bitmap()
        assertSame(b, Cleanup.clean(b).bitmap)
    }

    // ---- Step 17: fingers

    private fun addFinger(p: Page) {
        // Half an ellipse 70 x 22 px coming in from the left edge, about 1 % of the page.
        val skin = rgb(224, 172, 140)
        for (y in 0 until p.h) for (x in 0 until p.w) {
            val dx = x / 70.0; val dy = (y - 300) / 22.0
            if (dx * dx + dy * dy <= 1.0) p.px[y * p.w + x] = skin
        }
    }

    private fun skinCount(px: IntArray, w: Int, h: Int): Int {
        var n = 0
        for (y in 270..330) for (x in 0 until 80) {
            val c = px[y * w + x]
            if (abs((c shr 16 and 0xFF) - 224) < 20 && abs((c shr 8 and 0xFF) - 172) < 20 && abs((c and 0xFF) - 140) < 20) n++
        }
        return n
    }

    private fun abs(v: Int) = if (v < 0) -v else v

    @Test fun fingerOnLeftEdgeIsRemoved() {
        val p = page()
        addFinger(p)
        val before = p.bitmap()
        assertTrue(skinCount(p.px, p.w, p.h) > 1500)
        assertTrue(Cleanup.report(before).fingers)
        val out = pixels(Cleanup.removeFingers(before))
        assertEquals(0, skinCount(out, p.w, p.h))
        // Text away from the finger stays.
        assertEquals(darkCount(p.px, p.w, 100 until 360, 0 until p.h), darkCount(out, p.w, 100 until 360, 0 until p.h))
    }

    @Test fun beigePaperIsLeftAlone() {
        val p = page(paper = rgb(235, 220, 190))
        addFinger(p)
        val before = p.bitmap()
        assertFalse(Cleanup.report(before).fingers)
        val out = Cleanup.removeFingers(before)
        assertSame(before, out)
    }

    // ---- Step 18: screen patterns

    private val period = 6.0
    private val angle = 35.0 * PI / 180
    private val fx = cos(angle) / period
    private val fy = sin(angle) / period

    private fun striped(): Page {
        val p = page(w = 512, h = 512, paper = rgb(215, 215, 215))
        for (y in 0 until p.h) for (x in 0 until p.w) {
            val d = (30 * cos(2 * PI * (x * fx + y * fy))).roundToInt()
            val c = p.px[y * p.w + x]
            p.px[y * p.w + x] = rgb((c shr 16 and 0xFF) + d, (c shr 8 and 0xFF) + d, (c and 0xFF) + d)
        }
        return p
    }

    /** Energy of the pattern's frequency in the middle 256 x 256 of the page. */
    private fun energy(px: IntArray, w: Int): Double {
        var mean = 0.0
        for (y in 128 until 384) for (x in 128 until 384) mean += lum(px[y * w + x])
        mean /= 256 * 256
        var re = 0.0; var im = 0.0
        for (y in 128 until 384) for (x in 128 until 384) {
            val v = lum(px[y * w + x]) - mean
            val a = 2 * PI * (x * fx + y * fy)
            re += v * cos(a); im -= v * sin(a)
        }
        return re * re + im * im
    }

    @Test fun screenPatternLosesMostOfItsEnergyAndTextStays() {
        val p = striped()
        val before = p.bitmap()
        val peak = Cleanup.peakFrequency(before)
        assertNotNull(peak)
        assertTrue("found $peak", hypot(peak!!.first - fx, peak.second - fy) < 0.01 || hypot(peak.first + fx, peak.second + fy) < 0.01)
        assertTrue(Cleanup.report(before).moire)

        val out = pixels(Cleanup.removeMoire(before))
        val e0 = energy(p.px, p.w)
        val e1 = energy(out, p.w)
        assertTrue("energy kept ${e1 / e0}", e1 <= 0.3 * e0)

        var ink = 0.0; var nInk = 0; var paper = 0.0; var nPaper = 0
        for (i in out.indices) if (p.ink[i]) { ink += lum(out[i]); nInk++ } else { paper += lum(out[i]); nPaper++ }
        ink /= nInk; paper /= nPaper
        assertTrue("text $ink, paper $paper", ink < paper - 30)
    }

    @Test fun cleanPageHasNoScreenPattern() {
        val b = page(w = 512, h = 512).bitmap()
        assertNull(Cleanup.peakFrequency(b))
        assertSame(b, Cleanup.removeMoire(b))
    }

    // ---- Step 15: text page or picture page

    @Test fun textPagesAreMostlyTextAndColourPhotosAreNot() {
        assertTrue(Cleanup.isMostlyText(page().bitmap()))
        assertTrue(Cleanup.isMostlyText(page(paper = rgb(235, 220, 190)).bitmap()))
        assertTrue(Cleanup.colourfulness(page().bitmap()) < 10)

        val p = page()
        // A 160 x 160 colour photo: a hue sweep with varying brightness.
        for (y in 100 until 260) for (x in 120 until 280) {
            val hue = (x - 120) / 160.0 * 6
            val k = 0.5 + (y - 100) / 320.0
            val r = (max(0.0, min(1.0, abs1(hue - 3) - 1)) * 255 * k).toInt()
            val g = (max(0.0, min(1.0, 2 - abs1(hue - 2))) * 255 * k).toInt()
            val b = (max(0.0, min(1.0, 2 - abs1(hue - 4))) * 255 * k).toInt()
            p.px[y * p.w + x] = rgb(r, g, b)
        }
        assertFalse(Cleanup.isMostlyText(p.bitmap()))
    }

    private fun abs1(v: Double) = if (v < 0) -v else v

    // ---- Step 16: sharpening

    @Test fun sharpenRaisesEdgeContrast() {
        val w = 100; val h = 40
        val px = IntArray(w * h) { i -> val x = i % w; val v = if (x < 50) 80 else 180; rgb(v, v, v) }
        val b = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val out = pixels(Cleanup.sharpen(b, 1.0f))
        val row = 20 * w
        val before = lum(px[row + 51]) - lum(px[row + 48])
        val after = lum(out[row + 51]) - lum(out[row + 48])
        assertTrue("edge contrast $before -> $after", after > before + 10)
        // Flat areas are unchanged.
        assertEquals(80, lum(out[row + 10]))
        assertEquals(180, lum(out[row + 90]))
    }

    /** Sharpening works in place (no second page-sized array); it must still match the plain unsharp mask. */
    @Test fun sharpenInPlaceMatchesReferenceAndKeepsTheInput() = checkSharpen(37, 23)

    /** A tall page is cut into several row bands that run side by side: the band borders must not show. */
    @Test fun sharpenOnATallImageMatchesReferenceAcrossBands() {
        checkSharpen(29, 200)
        checkSharpen(5, 101)
        checkSharpen(3, 8)
    }

    private fun checkSharpen(w: Int, h: Int) {
        val rnd = Random(7 + h)
        val px = IntArray(w * h) { rgb(rnd.nextInt(256), rnd.nextInt(256), rnd.nextInt(256)) }
        val b = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val amount = 0.6f
        val out = pixels(Cleanup.sharpen(b, amount))
        assertTrue("input bitmap changed", pixels(b).contentEquals(px))
        val k = intArrayOf(1, 2, 3, 2, 1)
        for (y in 0 until h) for (x in 0 until w) {
            val c = px[y * w + x]
            var exp = 0xFF shl 24
            for (s in intArrayOf(16, 8, 0)) {
                var sum = 0
                for (j in 0 until 5) for (i in 0 until 5) {
                    val q = px[(y + j - 2).coerceIn(0, h - 1) * w + (x + i - 2).coerceIn(0, w - 1)]
                    sum += k[j] * k[i] * (q shr s and 0xFF)
                }
                val v = c shr s and 0xFF
                exp = exp or ((v + amount * (v - sum / 81f) + 0.5f).toInt().coerceIn(0, 255) shl s)
            }
            assertEquals("pixel $x,$y of ${w}x$h", exp, out[y * w + x])
        }
    }

    // ---- Speed-ups that must not change the page

    /**
     * The clean-up as it was: every step making its own small copy, one band, the screen-pattern tiles one
     * after the other. The quicker way (small copy kept while the page is unchanged, bands, tiles side by side)
     * must give the same page, pixel for pixel, and the same report.
     */
    private fun assertCleansAsBefore(b: Bitmap) {
        val before = try {
            Cleanup.reuseSmall = false
            Bands.limit = 1
            Cleanup.clean(b)
        } finally {
            Cleanup.reuseSmall = true
            Bands.limit = Int.MAX_VALUE
        }
        val now = Cleanup.clean(b)
        assertEquals(before.report, now.report)
        assertTrue("pages differ (${now.report})", pixels(before.bitmap).contentEquals(pixels(now.bitmap)))
    }

    /** Larger than the 512 px small copy, so the copy is a real one. */
    private fun bigPage(paper: Int = rgb(245, 245, 242)) = page(w = 900, h = 1260, x0 = 60, x1 = 780, paper = paper, seed = 5)

    @Test fun quickerCleanUpGivesTheSamePage() {
        // Nothing to clean.
        assertCleansAsBefore(bigPage().bitmap())

        // A desk strip, loose specks and a finger: each step paints, and the next must see its paint.
        val p = bigPage()
        val rnd = Random(9)
        for (y in 0 until p.h) for (x in 830 until p.w) { val n = rnd.nextInt(-8, 9); p.px[y * p.w + x] = rgb(120 + n, 82 + n, 50 + n) }
        fun dot(x0: Int, y0: Int, size: Int) { for (y in y0 until y0 + size) for (x in x0 until x0 + size) p.px[y * p.w + x] = rgb(30, 30, 30) }
        dot(12, 400, 7); dot(300, p.h - 20, 7)
        val skin = rgb(224, 172, 140)
        for (y in 0 until p.h) for (x in 0 until 200) { val dx = x / 160.0; val dy = (y - 700) / 50.0; if (dx * dx + dy * dy <= 1.0) p.px[y * p.w + x] = skin }
        assertCleansAsBefore(p.bitmap())

        // A screen pattern over the whole page.
        val s = bigPage(paper = rgb(215, 215, 215))
        for (y in 0 until s.h) for (x in 0 until s.w) {
            val d = (30 * cos(2 * PI * (x * fx + y * fy))).roundToInt()
            val c = s.px[y * s.w + x]
            s.px[y * s.w + x] = rgb((c shr 16 and 0xFF) + d, (c shr 8 and 0xFF) + d, (c and 0xFF) + d)
        }
        val striped = s.bitmap()
        assertCleansAsBefore(striped)
        val one = try { Bands.limit = 1; Cleanup.peakFrequency(striped) } finally { Bands.limit = Int.MAX_VALUE }
        assertEquals(one, Cleanup.peakFrequency(striped))
    }

    @Test fun optionsRoundTrip() {
        assertEquals(Cleanup.Options.ALL, Cleanup.Options.decode(Cleanup.Options.ALL.encode()))
        assertEquals(Cleanup.Options.NONE, Cleanup.Options.decode(Cleanup.Options.NONE.encode()))
        val some = Cleanup.Options(fingers = false, edges = true, moire = false)
        assertEquals(some, Cleanup.Options.decode(some.encode()))
        assertNull(Cleanup.Options.decode(null))
    }
}
