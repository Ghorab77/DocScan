package com.docscan.app

import com.docscan.app.ui.CapturedItem
import com.docscan.app.ui.Held
import com.docscan.app.ui.Slot
import com.docscan.app.ui.capturedItems
import com.docscan.app.ui.inPlace
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The captured shots as the thumbnail shows them again, and where a retaken one goes. */
@RunWith(RobolectricTestRunner::class)
class CapturedItemsTest {
    @Test fun shotsAreInTheOrderTheyAreSavedAndABookSpreadIsOne() {
        assertEquals(
            listOf(
                CapturedItem(Held.PAGES, 0), CapturedItem(Held.PAGES, 1, 2), CapturedItem(Held.PAGES, 3),
                CapturedItem(Held.ID, 0), CapturedItem(Held.ID, 1), CapturedItem(Held.LONG, 0),
            ),
            capturedItems(listOf("a", "book", "book", "c"), idShots = 2, longShots = 1),
        )
        assertEquals(emptyList<CapturedItem>(), capturedItems(emptyList(), 0, 0))
    }

    @Test fun aRetakenShotGoesBackWhereItWas() {
        val pages = listOf(1, 2, 4)
        assertEquals(listOf(1, 2, 3, 4), inPlace(pages, listOf(3), Slot(Held.PAGES, 2), Held.PAGES))
        assertEquals(listOf(1, 2, 4, 3), inPlace(pages, listOf(3), null, Held.PAGES))
        // Kept for a card side: a page goes to the end.
        assertEquals(listOf(1, 2, 4, 3), inPlace(pages, listOf(3), Slot(Held.ID, 0), Held.PAGES))
        assertEquals(listOf(1, 3), inPlace(listOf(1), listOf(3), Slot(Held.PAGES, 5), Held.PAGES))
    }
}
