package com.docscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.data.PageEntity
import com.docscan.app.data.ScanFilter
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.Mark
import com.docscan.app.image.PageStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID

/**
 * Pictures are freed as soon as the next step has its own copy (a small phone cannot hold the photo,
 * its turned copy and its capped copy together), without freeing one that is handed back.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageProcessorMemoryTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun photo(w: Int, h: Int): File {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.rgb(200, 190, 170))
        return File(context.cacheDir, UUID.randomUUID().toString() + ".jpg").also { ImageProcessor.save(b, it, 90) }
    }

    @Test fun aBigPhotoComesBackCappedAndUsable() {
        val f = photo(3000, 2000)
        val b = ImageProcessor.decodeUpright(context, Uri.fromFile(f), 1000)!!
        assertFalse("The returned picture must not be freed", b.isRecycled)
        assertEquals(1000, maxOf(b.width, b.height))
        assertEquals(Color.red(Color.rgb(200, 190, 170)).toFloat(), Color.red(b.getPixel(10, 10)).toFloat(), 8f)
    }

    @Test fun aSmallPhotoIsReturnedAsItIs() {
        val b = ImageProcessor.decodeUpright(context, Uri.fromFile(photo(400, 300)), 1000)!!
        assertFalse(b.isRecycled)
        assertEquals(400, b.width)
    }

    @Test fun renderingWritesBothFilesWithAndWithoutMarks() {
        val store = PageStore(context)
        for (marks in listOf<List<Mark>>(emptyList(), listOf(Mark(Mark.Kind.REDACT, 0.1f, 0.1f, 0.3f, 0.2f)))) {
            val id = UUID.randomUUID().toString()
            photo(1200, 900).copyTo(store.source(id), overwrite = true)
            val page = PageEntity(
                id = id, documentId = 1, position = 0, filter = ScanFilter.MAGIC.name, rotation = 1, markup = Mark.listToJson(marks), cleanup = "none",
            )
            ImageProcessor.renderFiles(store, page, clean = false)
            assertTrue(store.rendered(id).length() > 0)
            assertTrue(store.thumb(id).length() > 0)
            // The files are real pictures, so nothing was freed too early.
            val out = ImageProcessor.decodeFile(store.rendered(id))!!
            assertEquals(900, out.width) // turned a quarter
        }
    }
}
