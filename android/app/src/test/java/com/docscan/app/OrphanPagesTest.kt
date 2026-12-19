package com.docscan.app

import com.docscan.app.data.OrphanPages
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Leftover page folders are removed at start, never a page a row refers to, and never anything newer than a day. */
class OrphanPagesTest {
    private lateinit var root: File
    private val now = 1_700_000_000_000L
    private val day = OrphanPages.MAX_AGE_MS
    private val old = now - day - 60_000L // older than a day

    @Before fun setUp() { root = Files.createTempDirectory("pages").toFile() }
    @After fun tearDown() { root.deleteRecursively() }

    /** A page folder with one picture, last changed at [time]. */
    private fun page(id: String, time: Long): File {
        val dir = File(root, id).apply { mkdirs() }
        val photo = File(dir, "source.jpg").apply { writeText("photo") }
        photo.setLastModified(time)
        dir.setLastModified(time)
        return dir
    }

    @Test fun removesOldFolderNoRowRefersTo() {
        val orphan = page("orphan", old)
        val removed = OrphanPages.sweep(root, known = setOf("kept"), now = now)
        assertEquals(listOf("orphan"), removed)
        assertFalse(orphan.exists())
    }

    @Test fun keepsFolderARowRefersTo() {
        val kept = page("kept", old)
        assertEquals(emptyList<String>(), OrphanPages.sweep(root, known = setOf("kept"), now = now))
        assertTrue(kept.exists())
    }

    @Test fun keepsFolderNewerThanADay() {
        val fresh = page("fresh", now - day / 2)
        assertEquals(emptyList<String>(), OrphanPages.sweep(root, known = emptySet(), now = now))
        assertTrue(fresh.exists())
    }

    @Test fun oldFolderWithNewFileInsideIsKept() {
        // A page still being written: its folder is old but a file in it changed just now.
        val dir = page("writing", old)
        File(dir, "rendered.jpg").apply { writeText("x"); setLastModified(now) }
        assertEquals(emptyList<String>(), OrphanPages.sweep(root, known = emptySet(), now = now))
        assertTrue(dir.exists())
    }

    @Test fun filesDirectlyInRootAreNeverTouched() {
        val stray = File(root, "stray.txt").apply { writeText("x"); setLastModified(old) }
        OrphanPages.sweep(root, known = emptySet(), now = now)
        assertTrue(stray.exists())
    }

    @Test fun removesOnlyOrphansInAMix() {
        val kept = page("kept", old)
        val orphan = page("orphan", old)
        val fresh = page("fresh", now)
        val removed = OrphanPages.sweep(root, known = setOf("kept"), now = now)
        assertEquals(listOf("orphan"), removed)
        assertTrue(kept.exists())
        assertFalse(orphan.exists())
        assertTrue(fresh.exists())
    }

    @Test fun emptyOrMissingRootDoesNothing() {
        assertEquals(emptyList<String>(), OrphanPages.sweep(File(root, "missing"), emptySet(), now))
    }
}
