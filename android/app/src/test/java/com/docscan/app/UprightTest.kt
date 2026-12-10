package com.docscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.data.AppDatabase
import com.docscan.app.data.DocumentEntity
import com.docscan.app.data.PageEntity
import com.docscan.app.ocr.Box
import com.docscan.app.ocr.OcrEngine
import com.docscan.app.ocr.Upright
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Upright pages (docs/capture-quality-plan.md step 13): no extra model, only the text boxes and
 * the reader's confidence. The real models read drawn lines of text turned every way; a stand-in
 * reader checks the decision itself.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UprightTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val lines = listOf(
        "The quick brown fox jumps over the lazy dog.",
        "Invoice number 2024-117, due on 3 March.",
        "Please sign both copies and return one to us.",
        "Total amount payable: 1,250.00 EGP",
        "Thank you for your business with DocScan.",
        "Delivery address: 14 Nile Street, Cairo",
        "Terms: payment within thirty days of receipt.",
        "Questions? Call our office any weekday.",
    )

    private fun textPage(): Bitmap {
        val bmp = Bitmap.createBitmap(800, 1100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 30, 30)
            textSize = 30f
            typeface = Typeface.createFromAsset(context.assets, "fonts/NotoSans-Regular.ttf")
        }
        lines.forEachIndexed { i, s -> canvas.drawText(s, 60f, 110f + i * 64f, paint) }
        return bmp
    }

    private fun turned(b: Bitmap, quarters: Int): Bitmap =
        if (quarters == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f * quarters) }, true)

    @Test fun readerTurnsDrawnPagesUpright() {
        val engine = OcrEngine.get(context)
        val page = textPage()
        for (q in 0 until 4) {
            // A page turned q quarters clockwise needs (4 - q) more to come back.
            assertEquals("page turned $q quarters", (4 - q) % 4, engine.uprightTurns(turned(page, q)))
        }
    }

    @Test fun blankPageIsLeftAlone() {
        val blank = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertEquals(0, OcrEngine.get(context).uprightTurns(blank))
    }

    // ---- The decision with a stand-in reader

    private val wide = List(5) { Box(50f, 100f + it * 60f, 650f, 130f + it * 60f) }
    private val tall = List(5) { Box(100f + it * 60f, 50f, 130f + it * 60f, 650f) }

    private fun decide(at0: List<Box>, at1: List<Box> = wide, asIs: Float, flipped: Float): Int =
        Upright.turns({ if (it == 0) at0 else at1 }, { _, _, f -> if (f) flipped else asIs })

    @Test fun uprightPageStays() = assertEquals(0, decide(wide, asIs = 0.95f, flipped = 0.3f))

    @Test fun upsideDownPageTurnsHalfRound() = assertEquals(2, decide(wide, asIs = 0.3f, flipped = 0.95f))

    @Test fun sidewaysPageTurnsAQuarterOrThree() {
        assertEquals(1, decide(tall, asIs = 0.9f, flipped = 0.35f))
        assertEquals(3, decide(tall, asIs = 0.35f, flipped = 0.9f))
    }

    @Test fun unsureOrTooLittleTextMeansNoTurn() {
        assertEquals(0, decide(wide, asIs = 0.62f, flipped = 0.58f))
        assertEquals(0, decide(wide.take(2), asIs = 0.1f, flipped = 0.9f))
        // Lines still run down after a quarter turn: something is off.
        assertEquals(0, decide(tall, at1 = tall, asIs = 0.1f, flipped = 0.9f))
    }

    @Test fun onlyTheWidestLinesAreRead() {
        val boxes = wide + List(4) { Box(10f, 500f + it * 40f, 40f, 520f + it * 40f) }
        var seen = emptyList<Box>()
        Upright.turns({ boxes }, { _, b, _ -> seen = b; 0.5f })
        assertEquals(Upright.LINES, seen.size)
        assertEquals(wide.toSet(), seen.take(5).toSet())
    }

    // ---- The targeted database write behind the automatic turn

    @Test fun automaticTurnNeverUndoesTheUsersTurn() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.dao()
            val doc = dao.insertDocument(DocumentEntity(title = "Doc", createdAt = 1, updatedAt = 1))
            dao.insertPages(listOf(PageEntity("a", doc, 0), PageEntity("b", doc, 1)))
            // Page a: untouched since it was read, so the turn lands (and only the turn).
            dao.setPageText("a", "text", "[]")
            assertEquals(1, dao.setAutoRotation("a", 2, null, 0))
            val a = dao.page("a")!!
            assertEquals(2, a.rotation); assertEquals(1, a.version); assertEquals("text", a.ocrText)
            // Page b: the user turned it while it was being read; the automatic turn is dropped.
            dao.updatePage(dao.page("b")!!.copy(rotation = 1, version = 1))
            assertEquals(0, dao.setAutoRotation("b", 3, null, 0))
            assertEquals(1, dao.page("b")!!.rotation)
        } finally {
            db.close()
        }
    }
}
