package com.docscan.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.data.AppDatabase
import com.docscan.app.data.DocDao
import com.docscan.app.data.DocumentEntity
import com.docscan.app.data.PageEntity
import com.docscan.app.data.ScanFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The Room database in memory: documents, pages, and the narrow updates that must not undo other edits. */
@RunWith(RobolectricTestRunner::class)
class DatabaseTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: DocDao

    @Before fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        dao = db.dao()
    }

    @After fun close() = db.close()

    private suspend fun newDocument(title: String = "Doc", pages: Int = 2): Long {
        val id = dao.insertDocument(DocumentEntity(title = title, createdAt = 1, updatedAt = 1))
        dao.insertPages((0 until pages).map { PageEntity("p$id-$it", id, position = pages - 1 - it) })
        return id
    }

    @Test fun pagesComeBackInOrder() = runTest {
        val id = newDocument(pages = 3)
        val doc = dao.document(id)!!
        assertEquals(listOf(0, 1, 2), doc.orderedPages.map { it.position })
        assertEquals(1, dao.observeDocuments().first().size)
    }

    @Test fun readingTextKeepsAFilterPickedMeanwhile() = runTest {
        val id = newDocument(pages = 1)
        val page = dao.document(id)!!.pages.first()
        // The user picks Black and white while the page is being read...
        dao.updatePage(page.copy(filter = ScanFilter.BW.name))
        // ...then the reader stores its text.
        dao.setPageText(page.id, "Total 12.50", "[]")
        val after = dao.page(page.id)!!
        assertEquals(ScanFilter.BW, after.scanFilter)
        assertEquals("Total 12.50", after.ocrText)
        assertEquals("[]", after.ocrJson)
    }

    @Test fun autoTagsKeepARenameMadeMeanwhile() = runTest {
        val id = newDocument("Scan")
        dao.updateDocument(dao.document(id)!!.document.copy(title = "Rent contract"))
        dao.setDocumentTags(id, "contracts")
        val doc = dao.document(id)!!.document
        assertEquals("Rent contract", doc.title)
        assertEquals(listOf("contracts"), doc.tagList)
    }

    @Test fun deletingADocumentDeletesItsPages() = runTest {
        val id = newDocument(pages = 2)
        val pageId = dao.document(id)!!.pages.first().id
        dao.deleteDocument(id)
        assertNull(dao.document(id))
        assertNull(dao.page(pageId))
    }

    @Test fun documentTextJoinsPagesInOrder() = runTest {
        val id = newDocument(pages = 2)
        val pages = dao.document(id)!!.orderedPages
        dao.setPageText(pages[1].id, "second", null)
        dao.setPageText(pages[0].id, "first", null)
        assertEquals("first\n\nsecond", dao.document(id)!!.allText)
    }
}
