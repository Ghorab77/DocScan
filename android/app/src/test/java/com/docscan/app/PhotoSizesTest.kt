package com.docscan.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.docscan.app.camera.PhotoSize
import com.docscan.app.camera.PhotoSizes
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.PhotoSizeSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The HD button: which photo sizes are offered, and picking one. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class PhotoSizesTest {
    @get:Rule val rule = createComposeRule()

    private val usual = listOf(4624 to 3468, 4624 to 2604, 4000 to 3000, 3264 to 2448, 2304 to 1728, 1920 to 1080, 640 to 480)

    @Test fun theWholeSensorComesFirst() {
        val sizes = PhotoSizes.choose(usual, listOf(9248 to 6936, 9248 to 5204))
        assertEquals(PhotoSize(9248, 6936, full = true), sizes.first())
        assertEquals(listOf(64, 16, 12, 8, 4), sizes.map { it.megapixels })
        assertEquals(1, sizes.count { it.full })
    }

    @Test fun aPhoneThatListsEverythingNeedsNoSpecialMode() {
        val sizes = PhotoSizes.choose(usual + (9248 to 6936), listOf(9248 to 6936))
        assertEquals(PhotoSize(9248, 6936), sizes.first())
        assertTrue(sizes.none { it.full })
    }

    @Test fun withoutACameraThereIsNothingToPick() = assertTrue(PhotoSizes.choose(emptyList(), emptyList()).isEmpty())

    @Test fun aSizeCanBePicked() {
        val sizes = PhotoSizes.choose(usual, listOf(9248 to 6936))
        var chosen by mutableStateOf(sizes.first())
        rule.setContent { DocScanTheme { PhotoSizeSheet(sizes, chosen, {}) { chosen = it } } }
        rule.onNodeWithTag("photo_size_0").assertIsSelected()
        rule.onNodeWithTag("photo_size_2").performClick()
        rule.waitForIdle()
        assertEquals(sizes[2], chosen)
        rule.onNodeWithTag("photo_size_2").assertIsSelected()
    }
}
