package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.generated.Errors

@OptIn(ExperimentalCoroutinesApi::class)
class TransferControllerCancelTest : TransferControllerBase() {
    /** Like BridgeClient: suspends without being cancellable and returns when "native" does. */
    private class BlockingBridge : FakeFileBridge() {
        val started = mutableListOf<String>()
        var callerJob: kotlinx.coroutines.Job? = null
        private var pending: kotlin.coroutines.Continuation<Int>? = null

        override suspend fun transfer(
            srcBytes: ByteArray,
            dstBytes: ByteArray,
            modeFlags: Int,
            onProgress: ((Long, Long, Long, Long) -> Unit)?,
        ): Pair<Int, Long> {
            started += srcBytes.decodeToString()
            callerJob = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
            return kotlin.coroutines.suspendCoroutine<Int> { pending = it } to 1L
        }

        fun finish(status: Int) {
            val cont = pending
            pending = null
            cont?.resumeWith(Result.success(status))
        }
    }

    private fun cancelDuringFirstFile(finalStatus: Int) = testScope.runTest {
        val bridge = BlockingBridge()
        val controller = TransferController(bridge, store, this, testDispatcher)
        val jobId = controller.enqueueTransfer(
            JobOpType.MOVE, listOf("/none/a" to "/none/x/a", "/none/b" to "/none/x/b"), listOf(1L, 1L),
        )
        advanceUntilIdle()

        controller.cancelJob(jobId)
        assertTrue("running call is cancelled", bridge.callerJob?.isCancelled == true)
        bridge.finish(finalStatus)
        advanceUntilIdle()

        assertEquals(listOf("/none/a"), bridge.started)
        assertTrue("job stays cancelled", store.getActiveJobs().none { it.id == jobId })

        controller.enqueueTransfer(JobOpType.COPY, listOf("/none/c" to "/none/x/c"), listOf(1L))
        advanceUntilIdle()
        assertEquals(listOf("/none/a", "/none/c"), bridge.started)
        bridge.finish(Errors.OK)
        advanceUntilIdle()
        controller.close()
    }

    /** BUG-CANCEL-001: AC-CN-02 and AC-CN-04. */
    @Test
    fun cancelJob_stopsTheRunningFile() = cancelDuringFirstFile(Errors.ERR_CANCELLED)

    @Test
    fun cancelJob_staysCancelledWhenTheFileFinishedFirst() = cancelDuringFirstFile(Errors.OK)
    /** BUG-PROGRESS-001: AC-PG-04. Each file reports as native does: its own bytes, total and ETA. */
    @Test
    fun jobProgress_coversBothFiles() = testScope.runTest {
        val seen = mutableListOf<Triple<Long, Long, Long>>()
        lateinit var controller: TransferController
        val bridge = object : FakeFileBridge() {
            override suspend fun transfer(
                srcBytes: ByteArray,
                dstBytes: ByteArray,
                modeFlags: Int,
                onProgress: ((Long, Long, Long, Long) -> Unit)?,
            ): Pair<Int, Long> {
                for (cur in listOf(10L, 90L)) {
                    onProgress?.invoke(cur, 100L, 10L, (100L - cur) / 10L)
                    controller.progress.value.let { seen += Triple(it.transferredBytes, it.totalBytes, it.etaSeconds) }
                }
                return Errors.OK to 100L
            }
        }
        controller = TransferController(bridge, store, this, testDispatcher)
        controller.enqueueTransfer(JobOpType.COPY, listOf("/none/a" to "/none/x/a", "/none/b" to "/none/x/b"), listOf(100L, 100L))
        advanceUntilIdle()

        assertEquals(
            listOf(Triple(10L, 200L, 19L), Triple(90L, 200L, 11L), Triple(110L, 200L, 9L), Triple(190L, 200L, 1L)),
            seen,
        )
        controller.close()
    }
}
