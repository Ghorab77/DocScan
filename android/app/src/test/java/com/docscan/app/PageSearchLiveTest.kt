package com.docscan.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.image.PageModel
import com.docscan.app.image.PageSearch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The viewfinder's search over several frames: a steady scene gives a steady outline, one miss is held, two are not. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageSearchLiveTest {
    private val model by lazy {
        PageModel.get(ApplicationProvider.getApplicationContext()) ?: error("Page model did not load")
    }

    private fun frame(withPage: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(if (withPage) Color.rgb(55, 55, 55) else Color.rgb(150, 150, 150))
        if (withPage) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(228, 228, 228) }
            canvas.drawPath(Path().apply { moveTo(104f, 88f); lineTo(392f, 116f); lineTo(412f, 564f); lineTo(68f, 536f); close() }, fill)
        }
        return bmp
    }

    @Test fun aSteadySceneGivesASteadyOutline() {
        val live = PageSearch.Live(model)
        val first = live.find(frame(true))
        assertNotNull(first)
        repeat(4) {
            val q = live.find(frame(true))
            assertNotNull(q)
            assertTrue("outline moved ${PageSearch.drift(first!!, q!!)}", PageSearch.drift(first, q) < 0.02f)
            assertFalse(live.held)
        }
    }

    @Test fun oneMissedFrameIsHeldTwoAreNot() {
        val live = PageSearch.Live(model)
        val seen = live.find(frame(true))
        assertNotNull(seen)
        val held = live.find(frame(false))
        assertNotNull("one missed frame keeps the outline", held)
        assertTrue(live.held)
        assertNull("a second missed frame drops it", live.find(frame(false)))
        assertFalse(live.held)
    }
}
