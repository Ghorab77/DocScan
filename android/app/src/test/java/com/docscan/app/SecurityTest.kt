package com.docscan.app

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.data.AppDatabase
import com.docscan.app.data.Backup
import com.docscan.app.data.DocumentEntity
import com.docscan.app.data.PageEntity
import com.docscan.app.data.WrongPasswordException
import com.docscan.app.image.PageStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayOutputStream
import java.io.File

/** The app lock's timing, the encrypted backup and the copies left in the cache. */
@RunWith(RobolectricTestRunner::class)
class SecurityTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var store: PageStore
    private lateinit var backup: Backup

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        store = PageStore(context)
        backup = Backup(context, db.dao(), store)
    }

    @After fun close() = db.close()

    private suspend fun document(pageId: String) {
        val id = db.dao().insertDocument(DocumentEntity(title = "Secret title", createdAt = 1, updatedAt = 1))
        db.dao().insertPages(listOf(PageEntity(pageId, id, position = 0)))
        store.source(pageId).writeBytes(ByteArray(5000) { it.toByte() })
    }

    private fun written(write: suspend (Uri) -> Unit): ByteArray {
        val out = ByteArrayOutputStream()
        val uri = Uri.parse("content://docscan.test/out")
        shadowOf(context.contentResolver).registerOutputStream(uri, out)
        runBlocking { write(uri) }
        return out.toByteArray()
    }

    private fun restore(bytes: ByteArray, password: String): Int {
        val uri = Uri.parse("content://docscan.test/in")
        shadowOf(context.contentResolver).registerInputStream(uri, bytes.inputStream())
        return runBlocking { backup.restore(password, uri) }
    }

    private fun refused(bytes: ByteArray, password: String) {
        try { restore(bytes, password); fail("The backup was accepted") } catch (_: WrongPasswordException) { }
    }

    @Test fun theLockAsksAgainAfterAndroidEndedTheApp() {
        AppLock.closed()
        // A new process: the screen comes back with saved state, but nobody has unlocked in this process.
        assertTrue(AppLock.shouldAsk(on = true, recreated = true, now = 1_000))
        AppLock.opened()
        assertFalse("turning the phone", AppLock.shouldAsk(on = true, recreated = true, now = 1_000))
        assertTrue("a new start", AppLock.shouldAsk(on = true, recreated = false, now = 1_000))
        AppLock.left(1_000)
        assertFalse("a short trip", AppLock.shouldAsk(on = true, recreated = true, now = 1_000 + AppLock.AWAY_MS))
        assertTrue("a long trip", AppLock.shouldAsk(on = true, recreated = true, now = 1_001 + AppLock.AWAY_MS))
        assertFalse("lock off", AppLock.shouldAsk(on = false, recreated = false, now = 1_000))
        AppLock.closed()
    }

    @Test fun backupIsUnreadableWithoutThePasswordAndOpensWithIt() {
        runBlocking { document("page-1") }
        val bytes = written { backup.export("a long password", it) }
        assertEquals("DSBK2", String(bytes, 0, 5))
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("Secret title"))
        refused(bytes, "another password")
        val changed = bytes.clone().also { it[bytes.size / 2] = (it[bytes.size / 2] + 1).toByte() }
        refused(changed, "a long password")

        assertEquals(1, restore(bytes, "a long password"))
        val docs = runBlocking { db.dao().allDocuments() }
        assertEquals(listOf("Secret title", "Secret title"), docs.map { it.document.title })
        val copy = docs.flatMap { it.pages }.first { it.id != "page-1" }
        assertArrayEquals(store.source("page-1").readBytes(), store.source(copy.id).readBytes())
        assertFalse("decrypted pages left in the cache", File(context.cacheDir, "restore").exists())
    }

    @Test fun backupsFromOlderVersionsStillOpen() {
        runBlocking { document("page-1") }
        val bytes = written { backup.exportOld("secret", it) }
        assertEquals("DSBK1", String(bytes, 0, 5))
        assertEquals(1, restore(bytes, "secret"))
    }

    @Test fun aBackupCannotNameFilesOutsideItself() {
        runBlocking { document("page-1"); document("../evil") }
        val pages = File(context.filesDir, "pages").list()!!.size
        val bytes = written { backup.export("a long password", it) }
        try { restore(bytes, "a long password"); fail("The backup was accepted") } catch (_: IllegalStateException) { }
        // The document restored before the bad one is taken out again, with its pictures.
        assertEquals(2, runBlocking { db.dao().allDocuments() }.size)
        assertEquals(pages, File(context.filesDir, "pages").list()!!.size)
    }

    @Test fun oldReadableCopiesAreRemovedFromTheCache() {
        val cache = File(context.cacheDir, "sweep").apply { mkdirs() }
        val now = 1_700_000_000_000L
        val old = File(cache, "exports/old.pdf").apply { parentFile!!.mkdirs(); writeText("x"); setLastModified(now - 25 * 3_600_000L) }
        val recent = File(cache, "exports/new.pdf").apply { writeText("x"); setLastModified(now - 3_600_000L) }
        val half = File(cache, "restore/pages/a.jpg").apply { parentFile!!.mkdirs(); writeText("x") }
        AppLock.sweepCache(cache, now)
        assertFalse(old.exists()); assertTrue(recent.exists()); assertFalse(half.exists())
    }
}
