package com.docscan.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.image.PageModel
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.random.Random

/**
 * The page corner model (DocQuadNet-256 on ONNX Runtime) on drawn photos: a tilted page with
 * lines of text on a desk. It must return the page's four corners with high confidence, and a
 * low confidence on an empty desk (so the app falls back to the hand-written finder).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageModelTest {
    private val w = 480
    private val h = 640
    // TL, TR, BR, BL in pixels.
    private val page = floatArrayOf(104f, 88f, 392f, 116f, 412f, 564f, 68f, 536f)

    private val model by lazy {
        PageModel.get(ApplicationProvider.getApplicationContext())
            ?: error("Page model did not load (assets/${PageModel.ASSET})")
    }

    private fun photo(desk: Int, paper: Int?, seed: Int = 1): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(desk)
        if (paper != null) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paper }
            canvas.drawPath(Path().apply {
                moveTo(page[0], page[1]); lineTo(page[2], page[3]); lineTo(page[4], page[5]); lineTo(page[6], page[7]); close()
            }, fill)
            // Lines of text inside the page, away from its edges.
            val cx = (page[0] + page[2] + page[4] + page[6]) / 4; val cy = (page[1] + page[3] + page[5] + page[7]) / 4
            val q = FloatArray(8) { if (it % 2 == 0) cx + (page[it] - cx) * 0.78f else cy + (page[it] - cy) * 0.78f }
            val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(60, 60, 60); strokeWidth = 4f }
            for (k in 0 until 18) {
                val t = 0.05f + k * 0.05f
                val lx = q[0] + (q[6] - q[0]) * t; val ly = q[1] + (q[7] - q[1]) * t
                val rx = q[2] + (q[4] - q[2]) * t; val ry = q[3] + (q[5] - q[3]) * t
                canvas.drawLine(lx, ly, lx + (rx - lx) * 0.9f, ly + (ry - ly) * 0.9f, ink)
            }
        }
        // Camera noise.
        val px = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        val rnd = Random(seed)
        for (i in px.indices) {
            val n = ((rnd.nextFloat() - 0.5f) * 8f).toInt()
            val p = px[i]
            px[i] = Color.rgb(
                ((p shr 16 and 0xFF) + n).coerceIn(0, 255), ((p shr 8 and 0xFF) + n).coerceIn(0, 255), ((p and 0xFF) + n).coerceIn(0, 255),
            )
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        return bmp
    }

    private fun assertFindsPage(name: String, bmp: Bitmap) {
        val found = model.find(bmp)
        assertNotNull("$name: no outline", found)
        assertTrue("$name: confidence ${found!!.confidence}", found.confidence >= PageModel.MIN_CONFIDENCE)
        for (i in 0 until 8) {
            val got = found.quad.c[i] * (if (i % 2 == 0) w else h)
            assertTrue("$name: corner value $i is $got, page is at ${page[i]}", abs(got - page[i]) < 0.03f * h)
        }
    }

    @Test fun whitePageOnDarkDesk() = assertFindsPage("dark desk", photo(Color.rgb(55, 55, 55), Color.rgb(228, 228, 228)))

    @Test fun whitePageOnLightGreyDesk() = assertFindsPage("light desk", photo(Color.rgb(172, 172, 170), Color.rgb(240, 240, 240)))

    @Test fun whitePageOnWoodDesk() = assertFindsPage("wood desk", photo(Color.rgb(150, 110, 70), Color.rgb(235, 235, 230)))

    @Test fun emptyDeskIsNotConfident() {
        val found = model.find(photo(Color.rgb(150, 150, 150), null, seed = 2))
        assertTrue("empty desk: confidence ${found?.confidence}", found == null || found.confidence < PageModel.MIN_CONFIDENCE)
    }
}
