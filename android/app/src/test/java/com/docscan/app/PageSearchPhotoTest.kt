package com.docscan.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.image.PageModel
import com.docscan.app.image.PageSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.max

/** The search on a taken photo: turned looks are made from a halved copy, the found page stays where it is. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageSearchPhotoTest {
    private val model by lazy {
        PageModel.get(ApplicationProvider.getApplicationContext()) ?: error("Page model did not load")
    }

    @Test fun turnedLooksStartFromAHalvedCopyOfTheSameShape() {
        val photo = Bitmap.createBitmap(1800, 2400, Bitmap.Config.ARGB_8888)
        val base = PageSearch.turnBase(photo)
        assertEquals(900, base.width)
        assertEquals(1200, base.height)
        // Still well above the model's 256 pixels, and halved no further than that.
        assertTrue(max(base.width, base.height) >= PageSearch.TURN_SIDE)
        assertTrue(max(base.width, base.height) / 2 < PageSearch.TURN_SIDE)
        assertEquals(photo.width.toFloat() / photo.height, base.width.toFloat() / base.height, 0.002f)
    }

    @Test fun aSmallPhotoIsTurnedAsItIs() {
        val frame = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888)
        assertSame(frame, PageSearch.turnBase(frame))
    }

    /** The page the viewfinder test draws, on a photo the size the camera screen decodes. */
    @Test fun aPageOnAPhotoIsFoundWhereItIs() {
        val w = 1800; val h = 2400
        val c = floatArrayOf(104f / 480, 88f / 640, 392f / 480, 116f / 640, 412f / 480, 564f / 640, 68f / 480, 536f / 640)
        val photo = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(photo)
        canvas.drawColor(Color.rgb(55, 55, 55))
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(228, 228, 228) }
        canvas.drawPath(Path().apply {
            moveTo(c[0] * w, c[1] * h); lineTo(c[2] * w, c[3] * h); lineTo(c[4] * w, c[5] * h); lineTo(c[6] * w, c[7] * h); close()
        }, fill)
        val found = PageSearch.search(model, photo)
        assertNotNull(found)
        assertTrue(PageSearch.lastLooks >= 1)
        for (i in 0 until 8) assertTrue("corner value $i: ${found!!.quad.c[i]} for ${c[i]}", abs(found.quad.c[i] - c[i]) < 0.06f)
    }
}
