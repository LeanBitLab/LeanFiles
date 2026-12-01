package org.leanbitlab.files2.host

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.generated.Errors
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** BUG-CANCEL-001: AC-CN-02. */
class NativeCancelTest {
    private val signalled = CopyOnWriteArrayList<Long>()
    private val delivered = CountDownLatch(1)
    private var idReads = AtomicInteger()
    private var idAfterReads = 0
    private val cancels = NativeCancel(
        activeId = { if (idReads.incrementAndGet() > idAfterReads) 42L else 0L },
        signal = { signalled += it; delivered.countDown(); true },
    )

    @After
    fun tearDown() = cancels.close()

    /** Runs [ticket] on its own "submit thread", which blocks until released. */
    private fun startBlocked(ticket: NativeCancel.Ticket): Pair<CountDownLatch, Thread> {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val worker = thread {
            cancels.submit(ticket) {
                started.countDown()
                release.await(5, TimeUnit.SECONDS)
                1L
            }
        }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        return release to worker
    }

    @Test
    fun cancelledBeforeStartIsNeverSubmitted() {
        val ticket = NativeCancel.Ticket()
        cancels.cancel(ticket)
        var calls = 0
        assertEquals(Errors.ERR_CANCELLED.toLong(), cancels.submit(ticket) { calls++; 1L })
        assertEquals(0, calls)
        assertTrue(signalled.isEmpty())
    }

    @Test
    fun cancelSignalsTheRunningOperation() {
        val ticket = NativeCancel.Ticket()
        val (release, worker) = startBlocked(ticket)
        cancels.cancel(ticket)
        assertTrue(delivered.await(5, TimeUnit.SECONDS))
        release.countDown()
        worker.join()
        assertEquals(listOf(42L), signalled.toList())
    }

    @Test
    fun cancelWhileStartingIsNotLost() {
        idAfterReads = 3
        val ticket = NativeCancel.Ticket()
        val (release, worker) = startBlocked(ticket)
        cancels.cancel(ticket)
        assertTrue(delivered.await(5, TimeUnit.SECONDS))
        release.countDown()
        worker.join()
        assertEquals(listOf(42L), signalled.toList())
    }

    @Test
    fun cancellingAQueuedCallLeavesTheRunningOneAlone() {
        val (release, worker) = startBlocked(NativeCancel.Ticket())
        cancels.cancel(NativeCancel.Ticket())
        release.countDown()
        worker.join()
        assertTrue(signalled.isEmpty())
    }

    @Test
    fun coroutineCancelReachesTheTicketAndTheResultStillReturns() = runBlocking {
        val nativeReturns = CompletableDeferred<Unit>()
        var ticket: NativeCancel.Ticket? = null
        var result = ""
        val job = launch {
            result = cancels.run { t ->
                ticket = t
                kotlin.coroutines.suspendCoroutine { cont ->
                    nativeReturns.invokeOnCompletion { cont.resumeWith(Result.success("returned")) }
                }
            }
        }
        yield()
        job.cancel()
        assertTrue(ticket?.cancelled == true)
        assertEquals("", result)
        nativeReturns.complete(Unit)
        job.cancelAndJoin()
        assertEquals("returned", result)
    }

    @Test
    fun normalCompletionDoesNotCancel() = runBlocking {
        var ticket: NativeCancel.Ticket? = null
        assertEquals(7, cancels.run { ticket = it; 7 })
        assertTrue(ticket?.cancelled == false)
    }
}
