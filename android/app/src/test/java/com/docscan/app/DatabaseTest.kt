package com.docscan.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.data.ALL_MIGRATIONS
import com.docscan.app.data.AppDatabase
import com.docscan.app.data.DocDao
import com.docscan.app.data.DocumentEntity
import com.docscan.app.data.PageEntity
import com.docscan.app.data.ScanFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test fun reorderingAndMovingKeepTextReadMeanwhile() = runTest {
        val id = newDocument(pages = 2)
        val other = newDocument("Other", pages = 1)
        val stale = dao.document(id)!!.orderedPages
        // Text arrives for the first page after the pages were read for a reorder...
        dao.setPageText(stale[0].id, "Invoice 7", "[]")
        // ...then the reorder and a move write only where the pages sit.
        stale.reversed().forEachIndexed { i, p -> dao.setPlace(p.id, id, i) }
        dao.setPlace(stale[0].id, other, 1)
        val moved = dao.page(stale[0].id)!!
        assertEquals("Invoice 7", moved.ocrText)
        assertEquals(other, moved.documentId)
        assertEquals(1, moved.position)
        assertEquals(0, dao.page(stale[1].id)!!.position)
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

    @Test fun pagesRememberBeingSoft() = runTest {
        val id = dao.insertDocument(DocumentEntity(title = "Doc", createdAt = 1, updatedAt = 1))
        dao.insertPages(listOf(PageEntity("s", id, 0, soft = true), PageEntity("t", id, 1)))
        assertTrue(dao.page("s")!!.soft)
        assertFalse(dao.page("t")!!.soft)
    }

    /** A database from version 4 (before the soft flag) opens with its pages kept, none of them soft. */
    @Test fun version4DatabaseMigrates() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migrate-test.db"
        context.deleteDatabase(name)
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null).use { old ->
            // The tables as Room made them at version 4.
            old.execSQL("CREATE TABLE IF NOT EXISTS `documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `tags` TEXT NOT NULL, `folder` TEXT NOT NULL)")
            old.execSQL("CREATE TABLE IF NOT EXISTS `pages` (`id` TEXT NOT NULL, `documentId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `filter` TEXT NOT NULL, `rotation` INTEGER NOT NULL, `ocrText` TEXT NOT NULL, `ocrJson` TEXT, `version` INTEGER NOT NULL, `quad` TEXT, `markup` TEXT, `brightness` INTEGER NOT NULL, `contrast` INTEGER NOT NULL, `cleanup` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
            old.execSQL("CREATE INDEX IF NOT EXISTS `index_pages_documentId` ON `pages` (`documentId`)")
            old.execSQL("INSERT INTO documents (id, title, createdAt, updatedAt, tags, folder) VALUES (7, 'Old', 1, 1, '', '')")
            old.execSQL("INSERT INTO pages (id, documentId, position, filter, rotation, ocrText, version, brightness, contrast, cleanup) VALUES ('old', 7, 0, 'BW', 1, 'text', 3, 0, 0, 'edges')")
            old.version = 4
        }
        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(*ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val page = migrated.dao().page("old")!!
            assertFalse(page.soft)
            assertEquals(ScanFilter.BW, page.scanFilter)
            assertEquals(1, page.rotation)
            assertEquals("edges", page.cleanup)
            assertEquals("Old", migrated.dao().document(7)!!.document.title)
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }
}
