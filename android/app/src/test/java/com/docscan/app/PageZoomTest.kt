package com.docscan.app

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import com.docscan.app.ui.CaptureStage
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.PageZoom
import com.docscan.app.ui.StagePicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Looking closer at the result page: two fingers, 1x to 5x. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class PageZoomTest {
    @get:Rule val rule = createComposeRule()

    /** A 200 x 300 page in the middle of a 400 x 600 room. */
    private fun zoom() = PageZoom().apply { area = Rect(0f, 0f, 400f, 600f); half = Size(100f, 150f) }

    @Test fun itStaysBetweenOneAndFive() {
        val z = zoom()
        z.transform(Offset(200f, 300f), Offset.Zero, 0.2f)
        assertEquals(1f, z.scale, 0f)
        z.transform(Offset(200f, 300f), Offset.Zero, 100f)
        assertEquals(PageZoom.MOST, z.scale, 0f)
    }

    @Test fun thePageCannotBeDraggedAway() {
        val z = zoom()
        z.transform(Offset(200f, 300f), Offset(500f, 500f), 1f)
        assertEquals("moved at 1x", Offset.Zero, z.offset)
        z.transform(Offset(200f, 300f), Offset.Zero, 4f)
        z.transform(Offset(200f, 300f), Offset(5000f, -5000f), 1f)
        // 800 x 1200 in a 400 x 600 room: 200 and 300 to spare on each side.
        assertEquals(Offset(200f, -300f), z.offset)
    }

    @Test fun aDoubleTapGoesCloserAndBack() {
        val z = zoom()
        z.toggle(Offset(200f, 300f))
        assertEquals(PageZoom.DOUBLE_TAP, z.scale, 0f)
        z.toggle(Offset(200f, 300f))
        assertEquals(1f, z.scale, 0f)
        assertEquals(Offset.Zero, z.offset)
    }

    @Test fun twoFingersLookCloserAtTheFinishedPage() {
        val stage = CaptureStage(still = true)
        rule.setContent {
            DocScanTheme {
                LaunchedEffect(Unit) { stage.restore(Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888)) }
                StagePicture(stage, Rect(20f, 80f, 380f, 600f), null, Modifier.fillMaxSize().testTag("page"))
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("page").performTouchInput {
            pinch(Offset(center.x - 40f, center.y), Offset(center.x - 200f, center.y), Offset(center.x + 40f, center.y), Offset(center.x + 200f, center.y))
        }
        rule.waitForIdle()
        assertTrue("not closer: ${stage.zoom.scale}", stage.zoom.scale > 1.5f)
    }
}
