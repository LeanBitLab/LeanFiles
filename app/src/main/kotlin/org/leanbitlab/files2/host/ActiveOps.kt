package org.leanbitlab.files2.host

/** Counts running long operations and reports when the first one starts and the last one ends. */
internal class ActiveOps(private val onBusy: (Boolean) -> Unit) {
    private val lock = Any()
    private var running = 0

    // The callback runs under the lock so a start and a stop from two threads cannot arrive swapped.
    fun begin() = synchronized(lock) { if (++running == 1) onBusy(true) }

    fun end() = synchronized(lock) { if (--running == 0) onBusy(false) }
}
