package org.leanbitlab.files2.host

import org.junit.Assert.assertEquals
import org.junit.Test

/** BUG-PROGRESS-001: AC-PG-04 and AC-PG-05. */
class OperationProgressTest {
    @Test
    fun nativeUnknownEtaIsNeverANumber() {
        assertEquals(-1L, OperationProgress.eta(0xFFFFFFFFL))
        assertEquals(-1L, OperationProgress.eta(-1L))
        assertEquals(12L, OperationProgress.eta(12L))
    }

    @Test
    fun listedTotalFillsInOnlyWhileItStillFits() {
        assertEquals(500L, OperationProgress.total(native = 500L, listed = 900L, done = 10L))
        assertEquals(900L, OperationProgress.total(native = 0L, listed = 900L, done = 10L))
        assertEquals(0L, OperationProgress.total(native = 0L, listed = 900L, done = 901L))
        assertEquals(0L, OperationProgress.total(native = 0L, listed = 0L, done = 10L))
    }

    @Test
    fun jobBytesNeverDecreaseOrExceedTheTotal() {
        assertEquals(60L, OperationProgress.job(0L, 100L, 2, 20L, 50L, 10L, shown = 60L).bytes)
        assertEquals(100L, OperationProgress.job(90L, 100L, 2, 50L, 50L, 10L, shown = 0L).bytes)
    }

    @Test
    fun unknownJobTotalOrRateGivesNoEta() {
        assertEquals(OperationProgress.Job(30L, 0L, -1L), OperationProgress.job(10L, 0L, 2, 20L, 50L, 10L, 0L))
        assertEquals(-1L, OperationProgress.job(0L, 100L, 1, 20L, 100L, 0L, 0L).eta)
        assertEquals(50L, OperationProgress.job(0L, 0L, 1, 20L, 50L, 10L, 0L).total)
    }
}
