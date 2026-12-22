package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.data.model.ItemStatus
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.data.model.JobStatus
import org.leanbitlab.files2.generated.Errors
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class TransferControllerTest : TransferControllerBase() {
    @Test
    fun enqueueTransfer_executesItemsThroughBridge() = testScope.runTest {
        val fakeBridge = FakeFileBridge()
        val controller = TransferController(fakeBridge, store, this, testDispatcher)

        val items = listOf("/src/file1.txt" to "/dst/file1.txt")
        val sizes = listOf(100L)
        val jobId = controller.enqueueTransfer(JobOpType.COPY, items, sizes)

        advanceUntilIdle()

        assertEquals("/src/file1.txt", fakeBridge.lastSrc)
        assertEquals("/dst/file1.txt", fakeBridge.lastDst)

        val jobItems = store.getJobItems(jobId)
        assertEquals(ItemStatus.COMPLETED, jobItems[0].status)
        controller.close()
    }

    @Test
    fun pauseAndResumeQueue_updatesProgressState() = testScope.runTest {
        val fakeBridge = FakeFileBridge()
        val controller = TransferController(fakeBridge, store, this, testDispatcher)

        controller.pauseQueue()
        assertTrue(controller.progress.value.isPaused)

        controller.resumeQueue()
        assertFalse(controller.progress.value.isPaused)
        controller.close()
    }

    @Test
    fun interruptedJobShowsAsPausedAndResumes() = testScope.runTest {
        val jobId = store.createJob(JobOpType.COPY, listOf("/src/a.txt" to "/dst/a.txt"), listOf(1L)).id
        store.setJobStatus(jobId, JobStatus.RUNNING)
        val controller = TransferController(FakeFileBridge(), store, this, testDispatcher)
        advanceUntilIdle()
        assertTrue(controller.progress.value.isPaused)

        controller.resumeQueue()
        advanceUntilIdle()

        assertEquals(ItemStatus.COMPLETED, store.getJobItems(jobId)[0].status)
        controller.close()
    }

    @Test
    fun computeUniqueDestination_generatesIncrementedSuffix() {
        val tempDir = File.createTempFile("test_dest_dir", "").apply { delete(); mkdirs() }
        val origFile = File(tempDir, "document.pdf").apply { writeText("original") }

        val fakeBridge = FakeFileBridge()
        val controller = TransferController(fakeBridge, store, testScope, testDispatcher)

        val unique1 = controller.computeUniqueDestination(origFile.absolutePath)
        assertEquals(File(tempDir, "document (1).pdf").absolutePath, unique1)

        File(unique1).writeText("copy 1")
        val unique2 = controller.computeUniqueDestination(origFile.absolutePath)
        assertEquals(File(tempDir, "document (2).pdf").absolutePath, unique2)

        tempDir.deleteRecursively()
        controller.close()
    }

    @Test
    fun mapErrorCodeToMessage_coversAllStandardErrors() {
        val fakeBridge = FakeFileBridge()
        val controller = TransferController(fakeBridge, store, testScope, testDispatcher)

        assertEquals("Insufficient storage space at destination", controller.mapErrorCodeToMessage(Errors.ERR_NOSPC))
        assertEquals("Permission denied", controller.mapErrorCodeToMessage(Errors.ERR_ACCES))
        assertEquals("Destination storage is read-only", controller.mapErrorCodeToMessage(Errors.ERR_ROFS))
        assertEquals("Source file not found", controller.mapErrorCodeToMessage(Errors.ERR_NOENT))
        assertEquals("Destination file already exists", controller.mapErrorCodeToMessage(Errors.ERR_EXISTS))
        assertEquals("I/O error during transfer", controller.mapErrorCodeToMessage(Errors.ERR_IO))
        assertEquals("Transfer cancelled by user", controller.mapErrorCodeToMessage(Errors.ERR_CANCELLED))
        controller.close()
    }

    @Test
    fun resolveConflict_keepBoth_renamesDestination() = testScope.runTest {
        val tempDir = File.createTempFile("test_dest_dir2", "").apply { delete(); mkdirs() }
        val destFile = File(tempDir, "existing.txt").apply { writeText("original") }

        val fakeBridge = FakeFileBridge()
        val controller = TransferController(fakeBridge, store, this, testDispatcher)

        val items = listOf("/src/file1.txt" to destFile.absolutePath)
        val sizes = listOf(100L)
        val jobId = controller.enqueueTransfer(JobOpType.COPY, items, sizes)

        advanceUntilIdle()

        val prompt = controller.conflictPrompt.value
        assertNotNull(prompt)
        controller.resolveConflict(TransferConflictResolution.KEEP_BOTH, applyToAll = false)

        advanceUntilIdle()

        assertEquals("/src/file1.txt", fakeBridge.lastSrc)
        assertEquals(File(tempDir, "existing (1).txt").absolutePath, fakeBridge.lastDst)

        tempDir.deleteRecursively()
        controller.close()
    }

    @Test
    fun queueCompletion_triggersOnQueueCompletedCallback() = testScope.runTest {
        val fakeBridge = FakeFileBridge()
        val controller = TransferController(fakeBridge, store, this, testDispatcher)
        var completedCalled = false
        controller.onQueueCompleted = { completedCalled = true }

        val items = listOf("/src/file1.txt" to "/dst/file1.txt")
        val sizes = listOf(100L)
        controller.enqueueTransfer(JobOpType.COPY, items, sizes)

        advanceUntilIdle()

        assertTrue(completedCalled)
        assertEquals(0, store.getActiveJobs().size)
        controller.close()
    }

    @Test
    fun onProgress_updatesEffectiveTotalWhenStagedWithZeroBytes() = testScope.runTest {
        lateinit var controller: TransferController
        var capturedProgress: ActiveTransferProgress? = null
        val fakeBridge = object : FakeFileBridge() {
            override suspend fun transfer(
                srcBytes: ByteArray,
                dstBytes: ByteArray,
                modeFlags: Int,
                onProgress: ((Long, Long, Long, Long) -> Unit)?,
            ): Pair<Int, Long> {
                onProgress?.invoke(250L, 1000L, 5000L, 2L)
                capturedProgress = controller.progress.value
                return Errors.OK to 1000L
            }
        }
        controller = TransferController(fakeBridge, store, this, testDispatcher)
        val items = listOf("/src/zero_size.txt" to "/dst/zero_size.txt")
        val sizes = listOf(0L)
        controller.enqueueTransfer(JobOpType.COPY, items, sizes)
        advanceUntilIdle()
        assertNotNull(capturedProgress)
        assertEquals(1000L, capturedProgress?.totalBytes)
        assertEquals(250L, capturedProgress?.transferredBytes)
        assertEquals(5000L, capturedProgress?.speedBytesPerSec)
        assertEquals(2L, capturedProgress?.etaSeconds)
        controller.close()
    }
}
