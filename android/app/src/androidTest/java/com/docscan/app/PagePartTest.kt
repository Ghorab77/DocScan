package com.docscan.app

import android.graphics.Bitmap
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.docscan.app.TestData.context
import com.docscan.app.image.ImageProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Cutting a page from its part of a large photo. On the device: Robolectric cannot read part of a JPEG. */
@RunWith(AndroidJUnit4::class)
class PagePartTest {
    private fun file() = File(context.cacheDir, UUID.randomUUID().toString() + ".jpg")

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
}
