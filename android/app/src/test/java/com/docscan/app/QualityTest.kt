package com.docscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.data.ScanFilter
import com.docscan.app.image.ImageProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID

/** What a saved page looks like: white paper, dark headers kept, faint writing readable, full size, upright. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QualityTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val w = 900
    private val h = 1200

    /** Dark header, bars of writing in black, grey 150 and grey 195, under light that falls off to the right and down. */
    private fun page(lit: Boolean = true): Bitmap {
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val writing = y in 300 until 1100 && (y - 300) % 40 < 6 && x in 100 until 700 && x % 30 < 22
            val light = if (lit) (1f - 0.3f * x / w - 0.15f * y / h) * 0.9f else 1f
            val r: Int; val g: Int; val b: Int
            if (y < 160) { r = 15; g = 76; b = 92 }
            else {
                val v = if (!writing) 255 else when ((y - 300) / 40 % 3) { 0 -> 25; 1 -> 150; else -> 195 }
                r = v; g = v; b = v
            }
            px[y * w + x] = Color.rgb((r * light).toInt(), (g * light).toInt(), (b * light).toInt())
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun luma(c: Int) = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)

    private fun mean(b: Bitmap, xs: IntProgression, ys: IntProgression): Double {
        var sum = 0.0; var n = 0
        for (y in ys) for (x in xs) { sum += luma(b.getPixel(x, y)); n++ }
        return sum / n
    }

    /** Mean of the writing bars of one shade (0 black, 1 grey 150, 2 grey 195), inside the strokes. */
    private fun writing(b: Bitmap, shade: Int): Double {
        var sum = 0.0; var n = 0
        for (line in shade until 20 step 3) for (x in 130 until 680 step 30) {
            // x starts on a multiple of 10: move to the middle of a bar.
            sum += luma(b.getPixel(x / 30 * 30 + 10, 300 + line * 40 + 3)); n++
        }
        return sum / n
    }

    @Test fun biggerHeapsKeepMorePixels() {
        val mb = 1024L * 1024L
        assertEquals(2600, ImageProcessor.fullSideFor(128 * mb))
        assertEquals(2600, ImageProcessor.fullSideFor(191 * mb))
        assertEquals(3000, ImageProcessor.fullSideFor(192 * mb))
        assertEquals(3400, ImageProcessor.fullSideFor(256 * mb))
        assertEquals(3400, ImageProcessor.fullSideFor(383 * mb))
        assertEquals(4096, ImageProcessor.fullSideFor(384 * mb))
        assertEquals(4096, ImageProcessor.fullSideFor(511 * mb))
        assertEquals(5600, ImageProcessor.fullSideFor(512 * mb))
        assertEquals(5600, ImageProcessor.fullSideFor(Long.MAX_VALUE))
    }

    @Test fun magicKeepsTheHeaderDarkAndThePaperWhite() {
        val out = ImageProcessor.apply(ScanFilter.MAGIC, page())
        // The header's true brightness is 59; all along it, also in the dim corner.
        for (x in 50 until 850 step 100) {
            val header = mean(out, x until x + 40, 20 until 140 step 4)
            assertTrue("Header at $x is $header", header in 20.0..85.0)
        }
        val c = out.getPixel(450, 80)
        assertTrue("Header lost its colour", Color.blue(c) > Color.red(c) + 30)
        for ((x, y) in listOf(20 to 200, 860 to 200, 20 to 1150, 860 to 1150, 800 to 600)) {
            val paper = mean(out, x until x + 20, y until y + 20)
            assertTrue("Paper at $x,$y is $paper", paper > 248)
        }
    }

    @Test fun faintWritingStaysReadable() {
        for (look in listOf(ScanFilter.BW, ScanFilter.MAGIC)) {
            val out = ImageProcessor.apply(look, page())
            val paper = mean(out, 760 until 860 step 4, 300 until 1100 step 4)
            val black = writing(out, 0)
            val grey = writing(out, 1)
            val faint = writing(out, 2)
            assertTrue("$look: paper $paper", paper > 248)
            assertTrue("$look: black $black", black < 40)
            assertTrue("$look: grey 150 came out at $grey", grey < 165)
            assertTrue("$look: grey 195 came out at $faint", faint < 215)
            assertTrue("$look: shades out of order $black $grey $faint", black < grey && grey < faint)
        }
    }

    @Test fun aDarkPageStaysDark() {
        val px = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            if (y in 300 until 900 && y % 40 < 6 && x in 100 until 600 && x % 30 < 22) Color.rgb(230, 230, 230) else Color.rgb(34, 35, 38)
        }
        val out = ImageProcessor.apply(ScanFilter.MAGIC, Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888))
        val ground = mean(out, 700 until 880 step 4, 100 until 1100 step 4)
        assertTrue("Dark paper came out at $ground", ground < 110)
    }

    @Test fun aPictureWithAMarginIsNotWashedOut() {
        val px = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            if (x < 40 || y < 40 || x >= w - 40 || y >= h - 40) Color.rgb(230, 230, 230)
            else { val v = 110 + 40 * y / h; Color.rgb(v, v, v + 5) }
        }
        val out = ImageProcessor.apply(ScanFilter.MAGIC, Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888))
        val middle = mean(out, 300 until 600 step 4, 400 until 800 step 4)
        assertTrue("The picture came out at $middle", middle in 110.0..185.0)
    }

    private fun file() = File(context.cacheDir, UUID.randomUUID().toString() + ".jpg")

    /** [bw] x [bh], red on the left half and blue on the right. */
    private fun halves(bw: Int, bh: Int): Bitmap = Bitmap.createBitmap(
        IntArray(bw * bh) { if (it % bw < bw / 2) Color.RED else Color.BLUE }, bw, bh, Bitmap.Config.ARGB_8888,
    )

    @Test fun aCameraFileIsTurnedByItsExif() {
        val f = file()
        ImageProcessor.save(halves(800, 400), f)
        ExifInterface(f.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val b = ImageProcessor.decodeFile(f)!!
        assertEquals(400, b.width)
        assertEquals(800, b.height)
        // A quarter turn clockwise brings the left side to the top.
        assertTrue(Color.red(b.getPixel(200, 100)) > 200 && Color.blue(b.getPixel(200, 100)) < 60)
        assertTrue(Color.blue(b.getPixel(200, 700)) > 200 && Color.red(b.getPixel(200, 700)) < 60)

        val small = ImageProcessor.decodeSource(f, 300)!!
        assertEquals(300, small.height)
        assertEquals(150, small.width)
    }

    /** Only the part with the page is read, so it comes out larger than from the whole photo, at the same place. */
    @Test fun aPageIsCutFromItsPartOfTheFullPhoto() {
        // A page of four colours on a grey desk, in a photo of 3200 x 2400 lying on each of its sides.
        val colours = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.BLACK)
        val photo = Bitmap.createBitmap(3200, 2400, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(photo).apply {
            drawColor(Color.GRAY)
            val paint = android.graphics.Paint()
            for (i in 0 until 4) {
                paint.color = colours[i]
                val x = 800f + (i % 2) * 600; val y = 600f + (i / 2) * 800
                drawRect(x, y, x + 600, y + 800, paint)
            }
        }
        val stored = com.docscan.app.image.Quad(floatArrayOf(800 / 3200f, 600 / 2400f, 2000 / 3200f, 600 / 2400f, 2000 / 3200f, 2200 / 2400f, 800 / 3200f, 2200 / 2400f))
        for ((exif, degrees) in listOf(
            ExifInterface.ORIENTATION_NORMAL to 0, ExifInterface.ORIENTATION_ROTATE_90 to 90,
            ExifInterface.ORIENTATION_ROTATE_180 to 180, ExifInterface.ORIENTATION_ROTATE_270 to 270,
        )) {
            val f = file()
            ImageProcessor.save(photo, f, 95)
            ExifInterface(f.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, exif.toString()); saveAttributes() }
            // The page's corners on the upright photo, its own top left first: turning on undoes turning back.
            val upright = com.docscan.app.image.Quad(FloatArray(8).also {
                for (p in 0 until 4) {
                    val (u, v) = ImageProcessor.beforeTurn(stored.c[p * 2], stored.c[p * 2 + 1], 360 - degrees)
                    it[p * 2] = u; it[p * 2 + 1] = v
                }
            })
            val (part, quad) = ImageProcessor.decodePage(f, upright, 1600)!!
            val cut = com.docscan.app.image.Geometry.warp(part, quad, 1600)
            // From the whole photo at 1600 px the page would be about 800 px tall.
            assertTrue("$degrees: ${cut.width} x ${cut.height}", cut.height > 1300)
            for (i in 0 until 4) {
                val p = cut.getPixel(cut.width * (1 + 2 * (i % 2)) / 4, cut.height * (1 + 2 * (i / 2)) / 4)
                for (shift in listOf(16, 8, 0)) assertEquals("$degrees, part $i", (colours[i] shr shift and 0xFF).toFloat(), (p shr shift and 0xFF).toFloat(), 40f)
            }
        }
    }

    @Test fun aLongPageKeepsItsWidth() {
        val f = file()
        ImageProcessor.save(halves(1240, 6000), f)
        val b = ImageProcessor.decodeFile(f)!!
        assertEquals(1240, b.width)
        assertEquals(6000, b.height)
    }

    @Test fun aMissingFileGivesNothing() {
        assertNull(ImageProcessor.decodeFile(file()))
    }
}
