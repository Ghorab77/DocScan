package com.docscan.app

import com.docscan.app.image.Bands
import org.junit.Assert.assertEquals
import org.junit.Test

/** The row bands the per-pixel passes run in: every row once, in order, whatever the height. */
class BandsTest {
    @Test fun bandsCoverEveryRowOnce() {
        for (h in listOf(1, 3, 4, 7, 23, 480, 2600, 2601)) {
            assertEquals("height $h", (0 until h).toList(), Bands.split(h).flatMap { it.toList() })
        }
    }
}
