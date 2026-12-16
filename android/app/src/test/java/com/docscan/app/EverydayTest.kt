package com.docscan.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.data.KeptScan
import com.docscan.app.data.NewPage
import com.docscan.app.data.ScanFilter
import com.docscan.app.data.SearchText
import com.docscan.app.data.SmartTitle
import com.docscan.app.export.PageSize
import com.docscan.app.export.place
import com.docscan.app.image.Quad
import com.docscan.app.ocr.OcrLine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Scans cut off halfway, files from other apps, PDF page sizes, names from the text, and the search. */
@RunWith(RobolectricTestRunner::class)
class EverydayTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    // ---- A scan cut off when Android ended the app

    @Test fun aScanCutOffHalfwayComesBackWithEveryChoice() {
        val dir = File(context.cacheDir, "kept").apply { mkdirs() }
        fun photo(name: String) = File(dir, name).apply { writeText("picture"); setLastModified(1_000) }
        val corners = floatArrayOf(0.1f, 0.1f, 0.9f, 0.1f, 0.9f, 0.9f, 0.1f, 0.9f)
        val first = NewPage(photo("a.jpg"), Quad(corners), rotation = 3, soft = true, look = ScanFilter.BW, placed = true)
        val second = NewPage(photo("b.jpg"), null)
        photo("stray.jpg")
        KeptScan.write(dir, KeptScan(7, listOf("BOOK"), listOf(first, second)))

        KeptScan.sweep(dir, before = 2_000)
        assertTrue(first.photo.exists())
        assertFalse("a photo no scan needs", File(dir, "stray.jpg").exists())
        val back = KeptScan.read(dir)!!
        assertEquals(7L, back.docId)
        assertEquals(listOf("BOOK"), back.modes)
        assertEquals(2, back.pages.size)
        val page = back.pages[0]
        assertArrayEquals(corners, page.quad!!.c, 1e-6f)
        assertEquals(listOf<Any?>(3, true, ScanFilter.BW, true), listOf<Any?>(page.rotation, page.soft, page.look, page.placed))
        assertNull(back.pages[1].quad)
        assertNull(back.pages[1].look)

        // Saved in the meantime: its photos are gone, so there is nothing to offer.
        first.photo.delete(); second.photo.delete()
        assertNull(KeptScan.read(dir))
        // A damaged note is no scan either, and no crash.
        File(dir, "scan.json").writeText("{")
        assertNull(KeptScan.read(dir))
        KeptScan.write(dir, KeptScan(null, emptyList(), emptyList()))
        assertFalse(File(dir, "scan.json").exists())
    }

    // ---- Shared from another app

    private val own = "com.docscan.app.files"
    private fun shared(vararg links: String, history: Boolean = false): List<String> {
        val uris = links.map { Uri.parse(it) }
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        if (history) intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        return (Incoming.from(intent, own) as? Incoming.Files)?.uris.orEmpty().map { it.toString() }
    }

    @Test fun onlyFilesOtherAppsGiveAreTaken() {
        assertEquals(listOf("content://photos/1"), shared("content://photos/1"))
        assertEquals(2, shared("content://photos/1", "content://photos/2").size)
        // A path, or a link back into DocScan's own files, could reach what the sender may not read.
        assertTrue(shared("file:///data/data/com.docscan.app/databases/docscan.db").isEmpty())
        assertTrue(shared("content://$own/exports/lease.pdf").isEmpty())
        assertTrue(shared("content://0@$own/exports/lease.pdf").isEmpty())
        assertEquals(50, shared(*Array(80) { "content://photos/$it" }).size)
        assertTrue("opened again from recent apps", shared("content://photos/1", history = true).isEmpty())
    }

    @Test fun theShortcutStartsAScanAndAPlainStartAsksNothing() {
        assertEquals(Incoming.Scan, Incoming.from(Intent("com.docscan.app.SCAN"), own))
        assertNull(Incoming.from(Intent(Intent.ACTION_MAIN), own))
        assertNull(Incoming.from(null, own))
    }

    // ---- PDF page size

    @Test fun pagesFitTheChosenPaperWholeAndCentred() {
        val fit = place(1000, 2000, PageSize.FIT)
        assertEquals(2f, fit.paper.height / fit.paper.width, 0.01f)
        assertEquals(0f, fit.x, 0f)

        val receipt = place(1000, 3000, PageSize.A4)
        assertEquals(595.3f, receipt.paper.width, 0.5f)
        assertEquals(841.9f, receipt.paper.height, 0.5f)
        assertEquals(841.9f, receipt.h, 0.5f)
        assertEquals(3f, receipt.h / receipt.w, 0.01f)
        assertEquals((receipt.paper.width - receipt.w) / 2, receipt.x, 0.01f)

        val wide = place(3000, 2000, PageSize.LETTER)
        assertEquals(792f, wide.paper.width, 0.5f)
        assertEquals(612f, wide.paper.height, 0.5f)
        assertTrue(wide.w <= wide.paper.width + 0.01f && wide.h <= wide.paper.height + 0.01f)
    }

    // ---- Name from the text

    private fun line(text: String, h: Float) = OcrLine(text, 0f, 0f, 1f, h)

    @Test fun theNameIsThePagesHeading() {
        assertEquals("Electricity bill", SmartTitle.from(listOf(line("12/11/2026", 0.02f), line("Electricity  bill:", 0.05f), line("Account holder", 0.02f))))
        assertEquals("فاتورة الكهرباء", SmartTitle.from(listOf(line("فاتورة الكهرباء", 0.05f), line("المجموع ١٢٥٠", 0.03f))))
        assertNull(SmartTitle.from(listOf(line("1250.00", 0.05f), line("--", 0.04f))))
        assertNull(SmartTitle.from(emptyList()))
        val long = SmartTitle.from(listOf(line("Agreement between the first party and the second party on rent", 0.05f)))!!
        assertTrue(long.length <= 48)
        assertFalse(long.endsWith(" "))
    }

    // ---- Search

    @Test fun theSearchFindsAWordHoweverItIsSpelled() {
        fun same(a: String, b: String) = assertEquals(SearchText.fold(a), SearchText.fold(b))
        same("أحمد", "احمد")
        same("إيصال", "ايصال")
        same("فاتورة", "فاتوره")
        same("مَدْرَسَة", "مدرسة")
        same("مستشفى", "مستشفي")
        same("شـــكرا", "شكرا")
        same("١٢٥٠", "1250")
        same("CAFÉ", "cafe")
        assertTrue(SearchText.fold("إيصال رقم ٤٤٧١").contains(SearchText.fold("ايصال رقم 4471")))
    }
}
