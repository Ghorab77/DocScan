package com.docscan.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.docscan.app.image.Composer
import com.docscan.app.image.Geometry
import com.docscan.app.image.PageShape
import com.docscan.app.image.Quad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Capture geometry (docs/capture-quality-plan.md steps 10 and 20): a page's true proportions from
 * its four corners, and long pages joined when a shot was taken a little to one side.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CaptureGeometryTest {
    private val photoW = 3000f
    private val photoH = 4000f

    /**
     * Corners (TL, TR, BR, BL, pixels) of a [pw] x [ph] mm page seen by a pinhole camera with focal
     * length [focal] (share of the photo's long side), tilted [ax] degrees about the page's
     * horizontal axis, [ay] about its vertical axis and [az] in its plane, [z] mm away.
     */
    private fun seen(ax: Double, ay: Double, az: Double = 0.0, focal: Double = PageShape.DEFAULT_FOCAL,
                     pw: Double = 210.0, ph: Double = 297.0, z: Double = 600.0): FloatArray {
        val a = Math.toRadians(ax); val b = Math.toRadians(ay); val c = Math.toRadians(az)
        val f = focal * maxOf(photoW, photoH)
        val corners = listOf(-pw / 2 to -ph / 2, pw / 2 to -ph / 2, pw / 2 to ph / 2, -pw / 2 to ph / 2)
        val out = FloatArray(8)
        corners.forEachIndexed { i, (x0, y0) ->
            // Rx, then Ry, then Rz, then move away from the camera (slightly off centre).
            val y1 = y0 * cos(a); val z1 = y0 * sin(a)
            val x2 = x0 * cos(b) + z1 * sin(b); val z2 = -x0 * sin(b) + z1 * cos(b)
            val x3 = x2 * cos(c) - y1 * sin(c); val y3 = x2 * sin(c) + y1 * cos(c)
            val zz = z2 + z
            out[i * 2] = (f * (x3 + 30) / zz + photoW / 2).toFloat()
            out[i * 2 + 1] = (f * (y3 - 20) / zz + photoH / 2).toFloat()
        }
        return out
    }

    private val a4 = 210f / 297f

    @Test fun a4SeenAtAnAngleKeepsItsShape() {
        // Tilted one way (the typical lens is assumed) and two ways at once (the lens is measured,
        // here a longer one than typical).
        val views = listOf(
            seen(20.0, 0.0), seen(-30.0, 0.0), seen(0.0, 25.0), seen(10.0, 5.0),
            seen(25.0, 15.0, focal = 1.1), seen(-20.0, -20.0, 8.0, focal = 1.1), seen(35.0, 10.0, focal = 0.65),
        )
        for (c in views) {
            val r = PageShape.aspect(c, photoW, photoH)
            assertTrue("recovered ${r}, page is $a4 (side lengths say ${PageShape.naive(c)})", abs(r / a4 - 1f) < 0.02f)
            assertEquals(a4, PageShape.snap(r), 1e-3f)
        }
        // The side lengths alone would be far off.
        assertTrue(abs(PageShape.naive(seen(35.0, 10.0, focal = 0.65)) / a4 - 1f) > 0.1f)
    }

    @Test fun knownFocalLengthIsUsed() {
        // A long lens tilted one way only: the corners cannot measure it, the lens data can.
        val focal = 1.6
        val c = seen(40.0, 0.0, focal = focal)
        val r = PageShape.aspect(c, photoW, photoH, focalPx = (focal * maxOf(photoW, photoH)).toFloat())
        assertTrue("recovered $r, page is $a4", abs(r / a4 - 1f) < 0.01f)
    }

    @Test fun squareSeenHeadOnStaysSquare() {
        val c = seen(0.0, 0.0, pw = 200.0, ph = 200.0)
        assertEquals(1f, PageShape.aspect(c, photoW, photoH), 0.005f)
        assertEquals(1f, PageShape.snap(1f), 1e-6f) // nothing to snap to
    }

    @Test fun snapsToKnownShapesEitherWayUp() {
        assertEquals(1.4142f, PageShape.snap(1.40f), 1e-4f)
        assertEquals(1f / 1.4142f, PageShape.snap(1f / 1.43f), 1e-4f)
        assertEquals(1.2941f, PageShape.snap(1.31f), 1e-4f)
        assertEquals(1.5858f, PageShape.snap(1.56f), 1e-4f)
        assertEquals(1.2f, PageShape.snap(1.2f), 1e-6f) // more than 3 % from any
    }

    @Test fun warpGivesTheTruePageShape() {
        val c = seen(30.0, 12.0, focal = 0.9)
        val src = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
        val quad = Quad(FloatArray(8) { if (it % 2 == 0) c[it] / photoW else c[it] / photoH })
        val out = Geometry.warp(src, quad)
        assertEquals(a4, out.width.toFloat() / out.height, 0.01f)
    }

    /** A tall page with rows of word-like blocks. */
    private fun tallPage(w: Int, h: Int, seed: Int = 3): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val ink = Paint().apply { color = Color.rgb(40, 40, 40) }
        val rnd = Random(seed)
        var y = 60
        while (y < h - 60) {
            var x = 80
            while (x < w - 120) {
                val ww = rnd.nextInt(20, 90)
                canvas.drawRect(x.toFloat(), y.toFloat(), (x + ww).toFloat(), (y + 18).toFloat(), ink)
                x += ww + rnd.nextInt(12, 30)
            }
            y += rnd.nextInt(36, 52)
        }
        return bmp
    }

    @Test fun longPageShotsLineUpWhenTakenToOneSide() {
        val w = 1240
        val page = tallPage(w, 3000)
        val first = Bitmap.createBitmap(page, 0, 0, w, 1600)
        // The second shot starts 1000 rows down and 20 px to the right (white beyond the page).
        val second = Bitmap.createBitmap(w, 1600, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(Bitmap.createBitmap(page, 20, 1000, w - 20, 1600), 0f, 0f, null) }
        }
        val match = Composer.overlap(first, second)
        assertTrue("overlap ${match.rows} rows, expected 600", abs(match.rows - 600) <= 4)
        assertTrue("shift ${match.shift} px, expected 20", abs(match.shift - 20) <= 4)

        val joined = Composer.stitch(listOf(first, second), width = w)
        assertTrue("height ${joined.height}, expected 2600", abs(joined.height - 2600) <= 4)
        // The second shot's part lines up with the page.
        var diff = 0L; var n = 0
        for (y in 1700 until 2500 step 3) for (x in 60 until w - 60 step 3) {
            diff += abs((joined.getPixel(x, y) and 0xFF) - (page.getPixel(x, y) and 0xFF)); n++
        }
        assertTrue("mean difference ${diff / n.toFloat()}", diff / n.toFloat() < 20f)
    }

    @Test fun aVeryLongPageGoesOnOverMorePagesAndLosesNothing() {
        val w = 1240
        val page = tallPage(w, 5000)
        val shots = (0..3).map { Bitmap.createBitmap(page, 0, it * 1100, w, 1600) }
        val whole = Composer.stitch(shots, width = w)
        val parts = ArrayList<Bitmap>()
        kotlinx.coroutines.runBlocking { Composer.stitchPages(shots, width = w, maxHeight = 2000) { parts += it } }
        assertTrue("${parts.size} pages", parts.size >= 3)
        assertTrue(parts.all { it.height <= 2000 })
        assertEquals("rows lost", whole.height, parts.sumOf { it.height })
        // The second page starts on the row after the first one's last.
        val y = parts[0].height
        for (x in 0 until w step 7) assertEquals(whole.getPixel(x, y), parts[1].getPixel(x, 0))
    }

    @Test fun straightShotsStayStraight() {
        val w = 1240
        val page = tallPage(w, 3000)
        val match = Composer.overlap(Bitmap.createBitmap(page, 0, 0, w, 1600), Bitmap.createBitmap(page, 0, 1100, w, 1600))
        assertTrue("overlap ${match.rows}, expected 500", abs(match.rows - 500) <= 4)
        assertTrue("shift ${match.shift}, expected 0", abs(match.shift) <= 3)
    }

    @Test fun unrelatedShotsDoNotOverlap() {
        val w = 1240
        val match = Composer.overlap(Bitmap.createBitmap(tallPage(w, 1600), 0, 0, w, 1600), tallPage(w, 1600, seed = 9))
        assertEquals(0, match.rows)
    }
}
