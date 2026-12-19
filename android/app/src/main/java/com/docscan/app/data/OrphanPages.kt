package com.docscan.app.data

import java.io.File

/**
 * Page folders that no page row refers to any more (left behind by a crash or a failed import).
 * A folder is removed only when no row names it AND nothing in it has changed for a day: a page that is
 * being imported has its folder before its row is written, so the age rule keeps it safe.
 */
object OrphanPages {
    const val MAX_AGE_MS = 24L * 60 * 60 * 1000

    /**
     * Deletes the folders in [root] whose names are not in [known] and that were last changed before
     * [now] minus [maxAgeMs]. Files directly in [root] are never touched. Returns the names removed.
     */
    fun sweep(root: File, known: Set<String>, now: Long, maxAgeMs: Long = MAX_AGE_MS): List<String> {
        val cutoff = now - maxAgeMs
        return root.listFiles().orEmpty()
            .filter { it.isDirectory && it.name !in known && newestChange(it) < cutoff }
            .mapNotNull { dir -> if (dir.deleteRecursively()) dir.name else null }
    }

    /** The newest modification time of [dir] itself or of the files directly in it; 0 when there are none. */
    internal fun newestChange(dir: File): Long =
        maxOf(dir.lastModified(), dir.listFiles().orEmpty().maxOfOrNull { it.lastModified() } ?: 0L)
}
