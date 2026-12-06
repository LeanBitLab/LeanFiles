package org.leanbitlab.files2.ui.state

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.ItemStatus
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.data.model.JobStatus
import org.leanbitlab.files2.data.repo.TransferStore
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.BridgeReply
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.host.FileBridge
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TransferControllerTest {

    private lateinit var dbHelper: LeanDatabaseHelper
    private lateinit var store: TransferStore
    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private open class FakeFileBridge : FileBridge {
        var lastSrc: String = ""
        var lastDst: String = ""
        var lastMode: Int = 0
        var returnStatus: Int = Errors.OK
        var returnBytes: Long = 100L

        open override suspend fun transfer(
            srcBytes: ByteArray,
            dstBytes: ByteArray,
            modeFlags: Int,
            onProgress: ((Long, Long, Long, Long) -> Unit)?,
        ): Pair<Int, Long> {
            lastSrc = srcBytes.decodeToString()
            lastDst = dstBytes.decodeToString()
            lastMode = modeFlags
            onProgress?.invoke(50L, 100L, 500L, 2L)
            return returnStatus to returnBytes
        }

        override suspend fun echo(bytes: ByteArray): BridgeReply = BridgeReply(0, bytes, 0)
        override suspend fun listDir(pathBytes: ByteArray, parentId: Long, sortMode: Int, filterFlags: Int): Pair<Int, DirSnapshot?> = 0 to null
        override suspend fun sortDir(snapshot: DirSnapshot, sortMode: Int, filterFlags: Int): Pair<Int, DirSnapshot> = 0 to snapshot
        override suspend fun mkdir(pathBytes: ByteArray): Pair<Int, Unit> = 0 to Unit
        override suspend fun rename(srcBytes: ByteArray, dstBytes: ByteArray, flags: Int): Pair<Int, Unit> = 0 to Unit
        override suspend fun deleteEntry(pathBytes: ByteArray, flags: Int): Pair<Int, Unit> = 0 to Unit
        override suspend fun trashEntry(pathBytes: ByteArray, flags: Int, trashDirBytes: ByteArray?): Pair<Int, Long> = 0 to 0L
        override suspend fun search(pathBytes: ByteArray, query: String): Pair<Int, DirSnapshot?> = 0 to null
        override suspend fun stat(pathBytes: ByteArray): Pair<Int, ByteArray?> = 0 to null
        override suspend fun hash(pathBytes: ByteArray): Pair<Int, ByteArray?> = 0 to null
        override suspend fun dirSize(pathBytes: ByteArray): Pair<Int, ByteArray?> = 0 to null
        override suspend fun archiveList(pathBytes: ByteArray): Pair<Int, ByteArray?> = 0 to null
        override suspend fun archiveExtract(
            archiveBytes: ByteArray,
            destDirBytes: ByteArray,
            onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
            passwordBytes: ByteArray?,
        ): Pair<Int, Long> = 0 to 0L
        override suspend fun archiveExtractEntry(
            archiveBytes: ByteArray,
            entryPathBytes: ByteArray,
            destFileBytes: ByteArray,
            passwordBytes: ByteArray?,
        ): Pair<Int, Long> = 0 to 0L
        override suspend fun archiveCreate(
            format: Int,
            level: Int,
            destPathBytes: ByteArray,
            items: List<ByteArray>,
            onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
            passwordBytes: ByteArray?,
        ): Pair<Int, Long> = 0 to 0L
        override suspend fun parseHtml(input: ByteArray, isRawBytes: Boolean, isDocx: Boolean): Pair<Int, ByteArray?> = 0 to null
        override suspend fun decryptPdf(srcPathBytes: ByteArray, dstPathBytes: ByteArray, passwordBytes: ByteArray): Pair<Int, Long> = Errors.ERR_UNSUPPORTED to 0L
        override fun close() {}
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        dbHelper = LeanDatabaseHelper(context, "test_transfer_ctrl.db")
        store = TransferStore(dbHelper)
    }

    @After
    fun tearDown() {
        dbHelper.close()
    }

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
