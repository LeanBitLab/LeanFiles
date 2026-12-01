package org.leanbitlab.files2.host

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.leanbitlab.files2.generated.Errors
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Carries coroutine cancellation to the native operation running on the submit thread.
 * [activeId] reads the running request ID from the shared header; [signal] returns true once
 * native has accepted the cancel.
 */
class NativeCancel(
    private val activeId: () -> Long,
    private val signal: (Long) -> Boolean,
) : AutoCloseable {
    class Ticket {
        @Volatile var cancelled = false
            internal set
    }

    private val lock = Any()
    private var running: Ticket? = null
    private val retry: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor {
        Thread(it, "lf-bridge-cancel").apply { isDaemon = true }
    }

    /**
     * Submit thread: runs the blocking native [call] as the current operation. A ticket that is
     * already cancelled is not submitted and yields [Errors.ERR_CANCELLED].
     */
    fun submit(ticket: Ticket?, call: () -> Long): Long {
        if (ticket == null) return call()
        val admitted = synchronized(lock) {
            if (!ticket.cancelled) running = ticket
            !ticket.cancelled
        }
        if (!admitted) return Errors.ERR_CANCELLED.toLong()
        return try {
            call()
        } finally {
            synchronized(lock) { running = null }
        }
    }

    fun cancel(ticket: Ticket) {
        ticket.cancelled = true
        deliver(ticket)
    }

    /** Retries while the operation is starting. Holding the lock keeps the next one from beginning. */
    private fun deliver(ticket: Ticket) {
        val pending = synchronized(lock) {
            running === ticket && !activeId().let { it > 0L && signal(it) }
        }
        if (pending && !retry.isShutdown) retry.schedule({ deliver(ticket) }, RETRY_MS, TimeUnit.MILLISECONDS)
    }

    /**
     * Runs [block], which must return only after the native call has. Cancelling the caller cancels
     * this ticket; the block's result is still returned so the caller can see the native status.
     */
    suspend fun <T> run(block: suspend (Ticket) -> T): T {
        val ticket = Ticket()
        val context = currentCoroutineContext()
        val watcher = CoroutineScope(context).launch(Dispatchers.Unconfined, CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                if (context.job.isCancelled) cancel(ticket)
            }
        }
        return try {
            block(ticket)
        } finally {
            watcher.cancel()
        }
    }

    override fun close() {
        retry.shutdownNow()
    }

    private companion object {
        const val RETRY_MS = 5L
    }
}
