package com.docscan.app.ocr

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * One reader at a time on the OCR models, taken in turn.
 *
 * `@Synchronized` (a plain monitor) is not fair: the background text-reading worker lets go between
 * pages and takes the lock straight back, so a read the person is waiting for (the upright check of a
 * new photo) could wait behind the whole queue. Here every caller takes a ticket and is let in in
 * ticket order; an [urgent] ticket goes ahead of every ordinary one that is still waiting (never
 * ahead of the read already running). The same thread may enter again while it holds its turn.
 * OcrEngine takes one turn per model step (finding the lines, reading one line), so the read already
 * running is never longer than one step.
 *
 * Callers block while they wait, so call from a worker thread, never the main thread.
 */
internal class OcrGate {
    private class Ticket(val urgent: Boolean, val number: Long)

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val waiting = ArrayList<Ticket>() // guarded by lock
    private var issued = 0L
    private var owner: Thread? = null
    private var holds = 0

    /** Runs [block] once it is this caller's turn. */
    fun <T> withTurn(urgent: Boolean = false, block: () -> T): T {
        enter(urgent)
        try {
            return block()
        } finally {
            leave()
        }
    }

    /** Callers waiting for a turn (for tests). */
    fun waitingCount(): Int = lock.withLock { waiting.size }

    private fun next(): Ticket? = waiting.minWithOrNull(compareBy<Ticket>({ !it.urgent }, { it.number }))

    private fun enter(urgent: Boolean) {
        lock.lock()
        try {
            admit(urgent)
        } finally {
            lock.unlock()
        }
    }

    /** Called with [lock] held. */
    private fun admit(urgent: Boolean) {
        val me = Thread.currentThread()
        if (owner === me) { holds++; return }
        val ticket = Ticket(urgent, issued++)
        waiting += ticket
        try {
            while (owner != null || next() !== ticket) changed.await()
        } catch (e: InterruptedException) {
            // Give the place up, or everyone behind this ticket would wait for ever.
            waiting.remove(ticket)
            changed.signalAll()
            throw e
        }
        waiting.remove(ticket)
        owner = me
        holds = 1
    }

    private fun leave() {
        lock.withLock {
            check(owner === Thread.currentThread()) { "OCR turn released by a thread that does not hold it" }
            if (--holds == 0) {
                owner = null
                changed.signalAll()
            }
        }
    }
}
