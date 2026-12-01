package org.leanbitlab.files2.host

/** Turns native progress fields into shown values. A total of 0 or an ETA of -1 means unknown. */
object OperationProgress {
    private const val NATIVE_UNKNOWN_ETA = 0xFFFFFFFFL

    fun eta(native: Long): Long = if (native < 0L || native == NATIVE_UNKNOWN_ETA) -1L else native

    /** Native total, else the listed one unless [done] already passed it (a capped listing). */
    fun total(native: Long, listed: Long, done: Long): Long = when {
        native > 0L -> native
        listed >= done -> listed
        else -> 0L
    }

    data class Job(val bytes: Long, val total: Long, val eta: Long)

    /** One file's progress seen as progress of its whole job. [shown] is the job's last value. */
    fun job(doneBefore: Long, jobTotal: Long, fileCount: Int, fileBytes: Long, fileTotal: Long, rate: Long, shown: Long): Job {
        val total = when {
            jobTotal > 0L -> jobTotal
            fileCount == 1 -> fileTotal
            else -> 0L
        }
        val soFar = maxOf(shown, doneBefore + fileBytes)
        val bytes = if (total > 0L) minOf(soFar, total) else soFar
        val eta = if (total > 0L && rate > 0L) (total - bytes + rate - 1) / rate else -1L
        return Job(bytes, total, eta)
    }
}
