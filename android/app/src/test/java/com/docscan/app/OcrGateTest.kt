package com.docscan.app

import com.docscan.app.ocr.OcrGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** The OCR models are used by one caller at a time, and waiting callers are let in in turn. */
class OcrGateTest {
    private val gate = OcrGate()
    private val served: MutableList<String> = Collections.synchronizedList(ArrayList())

    /** Holds the gate on another thread until [release] is counted down. */
    private fun holdOnAnotherThread(release: CountDownLatch): Thread {
        val inside = CountDownLatch(1)
        val t = Thread { gate.withTurn { inside.countDown(); release.await() } }
        t.start()
        assertTrue(inside.await(5, TimeUnit.SECONDS))
        return t
    }

    private fun waitFor(waiting: Int) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (gate.waitingCount() < waiting) {
            check(System.nanoTime() < end) { "only ${gate.waitingCount()} of $waiting callers are waiting" }
            Thread.sleep(1)
        }
    }

    private fun caller(name: String, urgent: Boolean = false) = Thread { gate.withTurn(urgent) { served += name } }.apply { start() }

    @Test(timeout = 10_000) fun waitingCallersAreServedInTheOrderTheyCame() {
        val release = CountDownLatch(1)
        val holder = holdOnAnotherThread(release)
        val names = listOf("a", "b", "c", "d")
        val threads = names.mapIndexed { i, n -> caller(n).also { waitFor(i + 1) } }
        release.countDown()
        (threads + holder).forEach { it.join() }
        assertEquals(names, served.toList())
    }

    @Test(timeout = 10_000) fun anUrgentReadGoesAheadOfTheBackgroundQueue() {
        val release = CountDownLatch(1)
        val holder = holdOnAnotherThread(release)
        val background = caller("background 1").also { waitFor(1) }
        val background2 = caller("background 2").also { waitFor(2) }
        val person = caller("person", urgent = true).also { waitFor(3) }
        release.countDown()
        listOf(background, background2, person, holder).forEach { it.join() }
        assertEquals(listOf("person", "background 1", "background 2"), served.toList())
    }

    /**
     * The background worker lets go between pages and asks again at once. With @Synchronized it could
     * win every time; here the person's read is next as soon as the page being read is done.
     */
    @Test(timeout = 20_000) fun aBusyBackgroundWorkerDoesNotStarveThePerson() {
        val pages = AtomicInteger()
        val stop = AtomicBoolean(false)
        val worker = Thread {
            while (!stop.get()) gate.withTurn { pages.incrementAndGet(); Thread.sleep(2) }
        }.apply { start() }
        while (pages.get() < 3) Thread.sleep(1)
        var waited = -1
        val person = Thread {
            val asked = pages.get()
            gate.withTurn { waited = pages.get() - asked }
        }.apply { start() }
        person.join(5_000)
        stop.set(true)
        worker.join(5_000)
        assertFalse("the person's read never came", person.isAlive)
        // At most the page being read when they asked, and the one that may have started just before.
        assertTrue("waited for $waited pages", waited in 0..2)
    }

    @Test(timeout = 10_000) fun theSameThreadMayEnterAgain() {
        val result = gate.withTurn { gate.withTurn { 42 } }
        assertEquals(42, result)
        // Fully released: another thread gets in.
        caller("other").join(5_000)
        assertEquals(listOf("other"), served.toList())
    }

    @Test(timeout = 10_000) fun aFailedReadLetsTheNextOneIn() {
        runCatching { gate.withTurn { error("model failed") } }
        caller("next").join(5_000)
        assertEquals(listOf("next"), served.toList())
    }

    @Test(timeout = 10_000) fun anInterruptedWaiterGivesItsPlaceUp() {
        val release = CountDownLatch(1)
        val holder = holdOnAnotherThread(release)
        val gaveUp = AtomicBoolean(false)
        val quitter = Thread {
            try { gate.withTurn { served += "quitter" } } catch (_: InterruptedException) { gaveUp.set(true) }
        }.apply { start() }
        waitFor(1)
        val next = caller("next").also { waitFor(2) }
        quitter.interrupt()
        quitter.join(5_000)
        assertTrue(gaveUp.get())
        assertEquals(1, gate.waitingCount())
        release.countDown()
        next.join(5_000)
        holder.join(5_000)
        assertEquals(listOf("next"), served.toList())
    }
}
