package com.docscan.app

import com.docscan.app.image.Geometry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Finding the page in a photo, as the camera does after each shot (and live in the viewfinder).
 * Each scene is a drawn grey photo of a tilted page; the finder must return its four corners,
 * or nothing when there is no page.
 */
@RunWith(RobolectricTestRunner::class)
class PageFinderTest {
    private val w = 240
    private val h = 320
    // A page held at an angle: TL, TR, BR, BL in pixels.
    private val page = floatArrayOf(52f, 44f, 196f, 58f, 206f, 282f, 34f, 268f)

    private fun inside(q: FloatArray, x: Float, y: Float): Boolean {
        var sign = 0
        for (i in 0 until 4) {
            val ax = q[i * 2]; val ay = q[i * 2 + 1]; val bx = q[(i + 1) % 4 * 2]; val by = q[(i + 1) % 4 * 2 + 1]
            val c = (bx - ax) * (y - ay) - (by - ay) * (x - ax)
            val s = if (c >= 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }

    /** The page shrunk towards its centre: where the text sits, away from the edges. */
    private fun inner(q: FloatArray, k: Float): FloatArray {
        val cx = (q[0] + q[2] + q[4] + q[6]) / 4; val cy = (q[1] + q[3] + q[5] + q[7]) / 4
        return FloatArray(8) { if (it % 2 == 0) cx + (q[it] - cx) * k else cy + (q[it] - cy) * k }
    }

    private fun scene(
        q: FloatArray? = page,
        desk: (Int, Int) -> Float,
        paper: (Int, Int) -> Float,
        text: Boolean = false,
        noise: Float = 4f,
        seed: Int = 1,
    ): IntArray {
        val rnd = Random(seed)
        val textArea = q?.let { inner(it, 0.78f) }
        return IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            val onPage = q != null && inside(q, x + 0.5f, y + 0.5f)
            var v = if (onPage) paper(x, y) else desk(x, y)
            if (onPage && text && inside(textArea!!, x + 0.5f, y + 0.5f) && y % 11 < 4 && (x / 6) % 4 != 0) v = 60f
            v += (rnd.nextFloat() - 0.5f) * 2 * noise
            v.toInt().coerceIn(0, 255)
        }
    }

    private fun assertFindsPage(name: String, luma: IntArray, q: FloatArray = page) {
        val found = Geometry.detectLuma(luma, w, h)
        assertNotNull("$name: no page found", found)
        val tol = 0.04f * max(w, h)
        for (i in 0 until 8) {
            val got = found!!.c[i] * (if (i % 2 == 0) w else h)
            assertTrue("$name: corner value $i is $got, page is at ${q[i]}", abs(got - q[i]) < tol)
        }
    }

    @Test fun whitePageOnDarkDesk() =
        assertFindsPage("dark desk", scene(desk = { _, _ -> 55f }, paper = { _, _ -> 228f }, text = true))

    @Test fun whitePageOnLightWoodDesk() = assertFindsPage(
        "wood desk",
        scene(desk = { x, y -> 172f + 14f * sin(x * 0.35f + y * 0.05f) }, paper = { _, _ -> 238f }, text = true, noise = 6f),
    )

    @Test fun whitePageOnWhiteTableWithShadow() {
        // Only a slight step in brightness, plus the soft shadow the page throws on the table.
        val shadow = inner(page, 1.06f).let { s -> { x: Int, y: Int -> if (inside(s, x + 3.5f, y + 4.5f)) 18f else 0f } }
        assertFindsPage(
            "white on white",
            scene(desk = { x, y -> 214f - shadow(x, y) }, paper = { _, _ -> 240f }, text = true, noise = 3f),
        )
    }

    @Test fun pageUnderUnevenLight() {
        // A lamp on the left: both desk and page fade towards the right, so no single brightness
        // separates page from desk (but the page's right edge is still faintly visible).
        assertFindsPage(
            "uneven light",
            scene(desk = { x, _ -> 70f + 120f * x / w }, paper = { x, _ -> 250f - 60f * x / w }, text = true),
        )
    }

    @Test fun pageRunningOffTheBottom() {
        val low = floatArrayOf(40f, 60f, 200f, 50f, 214f, 319f, 28f, 319f)
        assertFindsPage("off the bottom", scene(q = low, desk = { _, _ -> 120f }, paper = { _, _ -> 235f }, text = true), low)
    }

    @Test fun noPageMeansNoOutline() {
        val found = Geometry.detectLuma(scene(q = null, desk = { x, y -> 150f + 20f * sin(x * 0.2f) * sin(y * 0.15f) }, paper = { _, _ -> 0f }), w, h)
        assertNull("Found a page on an empty desk", found)
    }
}
