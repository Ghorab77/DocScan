package com.docscan.app.image

import java.util.stream.IntStream

/**
 * Runs a per-pixel pass over a picture's rows on several cores at once. The rows are cut into
 * bands; each band must only write its own rows. No extra page-sized memory is needed.
 */
internal object Bands {
    /** A few bands per core, so fast cores take more of the work than slow ones. */
    private val wanted = (Runtime.getRuntime().availableProcessors() * 2).coerceIn(1, 16)

    /** Fewer bands than this many rows each would cost more than they save. */
    private const val MIN_ROWS = 4

    /** Most bands allowed; only the speed test lowers it, to time one band against many. */
    @Volatile internal var limit = Int.MAX_VALUE

    /** The row ranges [from, until) that [height] rows are cut into. */
    fun split(height: Int): List<IntRange> {
        val n = minOf(wanted, limit, height / MIN_ROWS).coerceAtLeast(1)
        return List(n) { (it * height / n) until ((it + 1) * height / n) }
    }

    fun run(bands: List<IntRange>, work: (band: Int, rows: IntRange) -> Unit) {
        if (bands.size == 1) work(0, bands[0])
        else IntStream.range(0, bands.size).parallel().forEach { work(it, bands[it]) }
    }

    fun rows(height: Int, work: (IntRange) -> Unit) = run(split(height)) { _, r -> work(r) }

    /** Runs [count] separate jobs side by side (one after the other when [limit] is 1). Each job must only write its own data. */
    fun each(count: Int, work: (Int) -> Unit) {
        if (count <= 1 || limit <= 1) for (i in 0 until count) work(i)
        else IntStream.range(0, count).parallel().forEach { work(it) }
    }
}
