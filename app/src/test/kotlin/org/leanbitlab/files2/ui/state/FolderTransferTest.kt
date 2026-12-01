package org.leanbitlab.files2.ui.state

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.data.model.JobStatus
import org.leanbitlab.files2.data.repo.TransferStore
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.test.FakeBridgeClient
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** BUG-FOLDER-COPY-001: AC-FC-01 and AC-FC-03..06. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FolderTransferTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private lateinit var helper: LeanDatabaseHelper
    private lateinit var store: TransferStore
    private lateinit var root: File
    private lateinit var controller: TransferController
    private val bridge = DiskBridge()
    private val notices = mutableListOf<String>()

    /** Behaves like the native ops on real files, including rejecting a directory transfer. */
    private class DiskBridge : FakeBridgeClient() {
        val transfers = mutableListOf<String>()
        var failName: String? = null
        var beforeTransfer: (String) -> Unit = {}

        override suspend fun transfer(
            srcBytes: ByteArray,
            dstBytes: ByteArray,
            modeFlags: Int,
            onProgress: ((Long, Long, Long, Long) -> Unit)?,
        ): Pair<Int, Long> {
            val src = File(srcBytes.decodeToString())
            val dst = File(dstBytes.decodeToString())
            beforeTransfer(src.path)
            transfers += src.path
            if (src.name == failName) return Errors.ERR_IO to 0L
            if (!src.isFile) return Errors.ERR_INVALID_ARG to 0L
            if (modeFlags and 2 != 0 && dst.exists()) return Errors.ERR_EXISTS to 0L
            val bytes = src.readBytes()
            dst.writeBytes(bytes)
            if (modeFlags and 1 != 0) src.delete()
            return Errors.OK to bytes.size.toLong()
        }

        override suspend fun mkdir(pathBytes: ByteArray): Pair<Int, Unit> {
            val dir = File(pathBytes.decodeToString())
            return (if (dir.mkdir()) Errors.OK else Errors.ERR_EXISTS) to Unit
        }

        override suspend fun deleteEntry(pathBytes: ByteArray, flags: Int): Pair<Int, Unit> {
            check(flags == 0) { "a move must never delete recursively" }
            return (if (File(pathBytes.decodeToString()).delete()) Errors.OK else Errors.ERR_IO) to Unit
        }
    }

    @Before
    fun setUp() {
        helper = LeanDatabaseHelper(ApplicationProvider.getApplicationContext(), "test_folder_transfer.db")
        helper.writableDatabase.execSQL("DELETE FROM jobs")
        helper.writableDatabase.execSQL("DELETE FROM job_items")
        store = TransferStore(helper)
        root = Files.createTempDirectory("folder_transfer").toFile()
        controller = newController()
    }

    @After
    fun tearDown() {
        controller.close()
        helper.close()
    }

    private fun newController() = TransferController(bridge, store, scope, dispatcher).also {
        it.onNotice = { text -> notices += text }
        it.trashExisting = { path ->
            val trash = File(root, "trash").apply { mkdirs() }
            val from = File(path)
            if (from.renameTo(File(trash, from.name))) Errors.OK else Errors.ERR_IO
        }
    }

    private fun run() = dispatcher.scheduler.advanceUntilIdle()
    private fun file(path: String, text: String) = File(root, path).apply { parentFile?.mkdirs(); writeText(text) }
    private fun dir(path: String) = File(root, path).apply { mkdirs() }
    private fun at(path: String) = File(root, path)

    private fun tree(base: String): List<String> =
        at(base).walkTopDown().drop(1).map { it.relativeTo(at(base)).path + if (it.isDirectory) "/" else "" }.sorted().toList()

    private fun sourceTree() {
        file("src/folder/a.txt", "TOP")
        file("src/folder/.hidden", "HID")
        file("src/folder/sub/b.txt", "DEEP!")
        dir("src/folder/empty")
        dir("dest")
    }

    private val full = listOf(".hidden", "a.txt", "empty/", "sub/", "sub/b.txt")

    private fun start(op: JobOpType, src: String, dst: String): Long {
        val id = controller.enqueueTransfer(op, listOf(at(src).path to at(dst).path), listOf(0L))
        run()
        return id
    }

    private fun answer(choice: TransferConflictResolution) {
        controller.resolveConflict(choice, false)
        run()
    }

    private fun jobStatus(id: Long) = store.getActiveJobs().firstOrNull { it.id == id }?.status

    @Test
    fun moveIntoTheSameFolderDoesNothing() {
        val keep = file("same/keep.txt", "PRECIOUS")
        start(JobOpType.MOVE, "same/keep.txt", "same/keep.txt")
        if (controller.conflictPrompt.value != null) answer(TransferConflictResolution.REPLACE)
        assertEquals("PRECIOUS", keep.readText())
        assertEquals(emptyList<String>(), bridge.transfers)
    }

    @Test
    fun copyIntoTheSameFolderCannotReplace() {
        file("same/keep.txt", "PRECIOUS")
        start(JobOpType.COPY, "same/keep.txt", "same/keep.txt")
        assertEquals(false, controller.conflictPrompt.value?.allowReplace)
        // An apply-to-all REPLACE from another item must not reach the source either.
        answer(TransferConflictResolution.REPLACE)
        assertEquals("PRECIOUS", at("same/keep.txt").readText())
        assertEquals(emptyList<String>(), bridge.transfers)
    }

    @Test
    fun copyIntoTheSameFolderCanKeepBoth() {
        sourceTree()
        start(JobOpType.COPY, "src/folder", "src/folder")
        answer(TransferConflictResolution.KEEP_BOTH)
        assertEquals(full, tree("src/folder"))
        assertEquals(full, tree("src/folder (1)"))
    }

    @Test
    fun copiesAWholeTreeWithRealTotals() {
        sourceTree()
        val id = controller.enqueueTransfer(JobOpType.COPY, listOf(at("src/folder").path to at("dest/folder").path), listOf(4096L))
        var total = 0L
        var count = 0
        bridge.beforeTransfer = {
            val job = store.getActiveJobs().first { it.id == id }
            total = job.totalBytes
            count = job.totalItems
        }
        run()
        assertEquals(full, tree("dest/folder"))
        assertEquals(full, tree("src/folder"))
        assertEquals(11L, total)
        assertEquals(3, count)
        assertEquals(null, jobStatus(id))
        assertEquals(emptyList<String>(), notices)
    }

    @Test
    fun movesAWholeTreeAndRemovesEmptiedFolders() {
        sourceTree()
        start(JobOpType.MOVE, "src/folder", "dest/folder")
        assertEquals(full, tree("dest/folder"))
        assertFalse(at("src/folder").exists())
        assertTrue(at("src").isDirectory)
    }

    @Test
    fun rejectsADestinationInsideTheSource() {
        sourceTree()
        start(JobOpType.COPY, "src/folder", "src/folder/sub/folder")
        assertEquals(full, tree("src/folder"))
        assertEquals(1, notices.size)
    }

    @Test
    fun symlinksAreReportedAndStayAtTheSource() {
        sourceTree()
        val outside = file("outside/secret.txt", "SECRET")
        Files.createSymbolicLink(at("src/folder/link").toPath(), outside.parentFile!!.toPath())
        val id = start(JobOpType.MOVE, "src/folder", "dest/folder")
        assertEquals(full, tree("dest/folder"))
        assertTrue(Files.isSymbolicLink(at("src/folder/link").toPath()))
        assertEquals("SECRET", outside.readText())
        assertEquals(listOf("TRANSFER FAILED · 1 OF 4 · ERR_UNSUPPORTED"), notices)
        assertEquals(JobStatus.RUNNING, jobStatus(id))
    }

    @Test
    fun unlistableFolderFailsInsteadOfCopyingAsEmpty() {
        sourceTree()
        val locked = at("src/folder/sub")
        assertTrue(locked.setReadable(false))
        try {
            start(JobOpType.MOVE, "src/folder", "dest/folder")
        } finally {
            locked.setReadable(true)
        }
        assertEquals(full, tree("src/folder"))
        assertFalse(at("dest/folder").exists())
        assertEquals(listOf("TRANSFER FAILED · 1 OF 1 · ERR_ACCES"), notices)
    }

    @Test
    fun failedAndNewFilesStayAtTheSourceOfAMove() {
        sourceTree()
        bridge.failName = "b.txt"
        bridge.beforeTransfer = { file("src/folder/added-later.txt", "NEW") }
        val id = start(JobOpType.MOVE, "src/folder", "dest/folder")
        assertEquals(listOf("added-later.txt", "sub/", "sub/b.txt"), tree("src/folder"))
        assertEquals("DEEP!", at("src/folder/sub/b.txt").readText())
        assertEquals(listOf("TRANSFER FAILED · 1 OF 3 · ERR_IO"), notices)
        assertEquals(JobStatus.RUNNING, jobStatus(id))
    }

    @Test
    fun cancelledMoveKeepsWhatWasNotMoved() {
        sourceTree()
        var id = 0L
        var calls = 0
        bridge.beforeTransfer = { if (++calls == 1) controller.cancelJob(id) }
        id = controller.enqueueTransfer(JobOpType.MOVE, listOf(at("src/folder").path to at("dest/folder").path), listOf(0L))
        run()
        val left = tree("src/folder").filter { !it.endsWith('/') }
        val moved = tree("dest/folder").filter { !it.endsWith('/') }
        assertEquals(listOf(".hidden", "a.txt", "sub/b.txt"), (left + moved).sorted())
        assertTrue(left.size >= 2)
        assertTrue(at("src/folder/empty").isDirectory)
    }

    @Test
    fun interruptedMoveResumesAfterARestart() {
        sourceTree()
        bridge.beforeTransfer = { if (bridge.transfers.size == 1) controller.pauseQueue() }
        val id = start(JobOpType.MOVE, "src/folder", "dest/folder")
        controller.close()
        controller = newController()
        run()
        controller.resumeQueue()
        run()
        // resumeQueue only knows the job shown in progress; a restarted queue resumes by id.
        store.setJobStatus(id, JobStatus.QUEUED)
        controller.resumeQueue()
        run()
        assertEquals(full, tree("dest/folder"))
        assertFalse(at("src/folder").exists())
    }

    private fun conflict(srcIsDir: Boolean, dstIsDir: Boolean, choice: TransferConflictResolution) {
        if (srcIsDir) file("src/item/new.txt", "NEW") else file("src/item", "NEW")
        if (dstIsDir) file("dest/item/old.txt", "OLD") else file("dest/item", "OLD")
        start(JobOpType.COPY, "src/item", "dest/item")
        answer(choice)
    }

    @Test
    fun replaceMovesTheOldFolderToTrashWithoutMerging() {
        conflict(srcIsDir = true, dstIsDir = true, TransferConflictResolution.REPLACE)
        assertEquals(listOf("new.txt"), tree("dest/item"))
        assertEquals("OLD", at("trash/item/old.txt").readText())
    }

    @Test
    fun fileAndFolderCanReplaceEachOther() {
        conflict(srcIsDir = false, dstIsDir = true, TransferConflictResolution.REPLACE)
        assertEquals("NEW", at("dest/item").readText())
        assertEquals("OLD", at("trash/item/old.txt").readText())
        at("trash").deleteRecursively()
        at("src").deleteRecursively()
        at("dest").deleteRecursively()
        conflict(srcIsDir = true, dstIsDir = false, TransferConflictResolution.REPLACE)
        assertEquals(listOf("new.txt"), tree("dest/item"))
        assertEquals("OLD", at("trash/item").readText())
    }

    @Test
    fun replaceChangesNothingWhenTrashRefuses() {
        controller.trashExisting = { Errors.ERR_XDEV }
        conflict(srcIsDir = true, dstIsDir = true, TransferConflictResolution.REPLACE)
        assertEquals(listOf("old.txt"), tree("dest/item"))
        assertEquals(listOf("new.txt"), tree("src/item"))
        assertEquals(listOf("TRANSFER FAILED · 1 OF 1 · ERR_XDEV"), notices)
    }

    @Test
    fun keepBothAndSkipLeaveTheExistingFolder() {
        file("src/my.folder/new.txt", "NEW")
        file("dest/my.folder/old.txt", "OLD")
        start(JobOpType.COPY, "src/my.folder", "dest/my.folder")
        answer(TransferConflictResolution.KEEP_BOTH)
        assertEquals(listOf("new.txt"), tree("dest/my.folder (1)"))
        start(JobOpType.MOVE, "src/my.folder", "dest/my.folder")
        answer(TransferConflictResolution.SKIP)
        assertEquals(listOf("old.txt"), tree("dest/my.folder"))
        assertEquals(listOf("new.txt"), tree("src/my.folder"))
    }

    @Test
    fun neverTrashesAFolderThatHoldsTheSource() {
        file("a/x/x/deep.txt", "D")
        start(JobOpType.MOVE, "a/x/x", "a/x")
        if (controller.conflictPrompt.value != null) answer(TransferConflictResolution.REPLACE)
        assertEquals("D", at("a/x/x/deep.txt").readText())
        assertFalse(at("trash").exists())
    }

    @Test
    fun keepBothNeverReusesABrokenLink() {
        file("src/item", "NEW")
        dir("dest")
        Files.createSymbolicLink(at("dest/item").toPath(), at("missing").toPath())
        start(JobOpType.COPY, "src/item", "dest/item")
        answer(TransferConflictResolution.KEEP_BOTH)
        assertTrue(Files.isSymbolicLink(at("dest/item").toPath()))
        assertEquals("NEW", at("dest/item (1)").readText())
    }

    @Test
    fun answeringAfterCancelChangesNothing() {
        file("src/item/new.txt", "NEW")
        file("dest/item/old.txt", "OLD")
        val id = start(JobOpType.COPY, "src/item", "dest/item")
        controller.cancelJob(id)
        run()
        answer(TransferConflictResolution.REPLACE)
        assertEquals(listOf("old.txt"), tree("dest/item"))
        assertFalse(at("trash").exists())
    }

    @Test
    fun applyToAllReplaceStillAsksForASameFolderCopy() {
        file("src/one", "NEW")
        file("dest/one", "OLD")
        file("same/keep.txt", "PRECIOUS")
        controller.enqueueTransfer(
            JobOpType.COPY,
            listOf(at("src/one").path to at("dest/one").path, at("same/keep.txt").path to at("same/keep.txt").path),
            listOf(3L, 8L),
        )
        run()
        controller.resolveConflict(TransferConflictResolution.REPLACE, true)
        run()
        assertEquals(false, controller.conflictPrompt.value?.allowReplace)
        answer(TransferConflictResolution.KEEP_BOTH)
        assertEquals("PRECIOUS", at("same/keep (1).txt").readText())
    }

    @Test
    fun retryingAMovedFileAlsoRemovesTheEmptiedFolders() {
        sourceTree()
        bridge.failName = "b.txt"
        start(JobOpType.MOVE, "src/folder", "dest/folder")
        bridge.failName = null
        // A fresh controller has no job in its progress, as after a restart.
        controller.close()
        controller = newController()
        run()
        controller.retryFailedItem(controller.getAllActiveItems().first { it.srcPath.endsWith("b.txt") }.id)
        run()
        assertEquals(full, tree("dest/folder"))
        assertFalse(at("src/folder").exists())
    }
}
