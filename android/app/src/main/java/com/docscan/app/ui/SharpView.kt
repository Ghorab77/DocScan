package com.docscan.app.ui

import android.graphics.Bitmap
import android.os.Process
import android.util.Log
import com.docscan.app.image.ImageProcessor
import java.util.concurrent.Executors
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/*
 * The page on the result screen at the resolution it is saved at, for looking closer. It is made after the
 * result is up, from the photo, by the steps that save the page. Nothing is written.
 */

/** One at a time: a second one waits until the first has stopped and freed its pictures. */
private val sharpThread = Executors.newSingleThreadExecutor { work ->
    Thread({
        // A little behind the screen and a new shot's own work, not in the phone's slow background group.
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + Process.THREAD_PRIORITY_LESS_FAVORABLE) }
        work.run()
    }, "sharp-view")
}.asCoroutineDispatcher()

/** Longest side ever held for looking closer: a larger picture may be too large for the screen to draw. */
private const val MOST_SIDE = 4096

/**
 * The longest side to make, on a phone whose saved pages have [fullSide], with [free] bytes of memory left
 * to the app; null when there is no room and the page stays as shown.
 */
internal fun sharpSide(fullSide: Int, free: Long): Int? =
    listOf(MOST_SIDE, 3400, 3000, 2600).map { minOf(it, fullSide) }
        // A 3:4 page, four copies of 4 bytes a pixel at the most, and room left for the rest of the app.
        .firstOrNull { it.toLong() * it * 3 / 4 * 16 <= free - (64L shl 20) }

private fun freeMemory() = Runtime.getRuntime().run { maxMemory() - (totalMemory() - freeMemory()) }

/** [r]'s page in full detail; null for a shot held only as a picture, or when it cannot be made. Stops when cancelled. */
internal suspend fun sharpPage(r: Review, clean: Boolean): Bitmap? {
    val page = r.pages.firstOrNull() ?: return null
    return withContext(sharpThread) {
        try {
            val side = sharpSide(ImageProcessor.fullSide, freeMemory()) ?: return@withContext null
            // A book's two pages are halves of one flattened photo, shown whole.
            val quad = if (r.mode == ScanMode.BOOK) null else page.quad
            ImageProcessor.renderForView(page.photo, quad, page.rotation, r.look, page.soft, clean, side) { ensureActive() }
                // Handed to the graphics chip now, not in the middle of a pinch.
                ?.also { it.prepareToDraw() }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Out of memory above all: the page as shown stays.
            Log.w("DocScan", "no sharper page", t)
            null
        }
    }
}
