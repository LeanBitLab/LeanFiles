package org.leanbitlab.files2.host

import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutorExtTest {
    @Test
    fun tryExecuteReportsRefusalAfterShutdownInsteadOfThrowing() {
        val exec = Executors.newSingleThreadExecutor()
        var ran = false
        assertTrue("a live executor accepts the task", exec.tryExecute { ran = true })
        exec.shutdown(); exec.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue(ran)
        var ranAfter = false
        assertFalse("a shut-down executor refuses without throwing", exec.tryExecute { ranAfter = true })
        assertFalse(ranAfter)
    }

    @Test
    fun plainExecuteThrowsAfterShutdownWhichIsTheCrashThisGuards() {
        val exec = Executors.newSingleThreadExecutor()
        exec.shutdownNow()
        val threw = try { exec.execute { }; false } catch (_: RejectedExecutionException) { true }
        assertTrue(threw)
    }
}
