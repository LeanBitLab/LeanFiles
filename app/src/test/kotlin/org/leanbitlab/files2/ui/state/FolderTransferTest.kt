package org.leanbitlab.files2.ui.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.data.model.JobStatus
import java.nio.file.Files

/** BUG-FOLDER-COPY-001: AC-FC-01 and AC-FC-03..06 (copy, move, cancel, resume). */
class FolderTransferTest : FolderTransferBase() {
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
}
