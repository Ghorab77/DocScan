package com.docscan.app

import android.graphics.Bitmap
import android.graphics.Color
import com.docscan.app.data.ScanFilter
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.Quad
import com.docscan.app.ui.sharpSide
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The page in full detail for looking closer (ui/SharpView.kt). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SharpViewTest {
    private val mb = 1L shl 20

    @Test fun theSizeFollowsTheMemoryThatIsFree() {
        assertEquals(4096, sharpSide(fullSide = 5600, free = 400 * mb))
        assertEquals(3400, sharpSide(fullSide = 5600, free = 220 * mb))
        assertEquals(3000, sharpSide(fullSide = 3000, free = 400 * mb))
        assertNull(sharpSide(fullSide = 5600, free = 100 * mb))
    }

    @Test fun thePageHasThePhotosDetailAndThePhotoIsOnlyRead() {
        val photo = File.createTempFile("shot", ".jpg")
        val drawn = Bitmap.createBitmap(2400, 3200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertTrue(ImageProcessor.save(drawn, photo, 95))
        val before = photo.readBytes()
        val page = ImageProcessor.renderForView(photo, Quad.FULL, 1, ScanFilter.GRAY, soft = false, clean = false, side = 4096)!!
        // Turned a quarter, and not shrunk to the preview's 2000.
        assertEquals(3200, page.width)
        assertEquals(2400, page.height)
        assertArrayEquals(before, photo.readBytes())
        assertNull(ImageProcessor.renderForView(File(photo.path + ".gone"), null, 0, ScanFilter.GRAY, false, false, 4096))
        photo.delete()
    }

    @Test fun cancelledBetweenStepsItEnds() {
        val photo = File.createTempFile("shot", ".jpg")
        assertTrue(ImageProcessor.save(Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888), photo, 95))
        var steps = 0
        val result = runCatching {
            ImageProcessor.renderForView(photo, null, 0, ScanFilter.ORIGINAL, false, false, 4096) { if (++steps == 3) error("left") }
        }
        assertEquals("left", result.exceptionOrNull()?.message)
        assertEquals(3, steps)
        photo.delete()
    }
}
