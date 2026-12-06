package org.leanbitlab.files2.ui.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.generated.Errors
import java.nio.file.Files

/** BUG-FOLDER-COPY-001: replace, keep-both and skip conflict handling. */
class FolderTransferConflictTest : FolderTransferBase() {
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

    private fun conflict(srcIsDir: Boolean, dstIsDir: Boolean, choice: TransferConflictResolution) {
        if (srcIsDir) file("src/item/new.txt", "NEW") else file("src/item", "NEW")
        if (dstIsDir) file("dest/item/old.txt", "OLD") else file("dest/item", "OLD")
        start(JobOpType.COPY, "src/item", "dest/item")
        answer(choice)
    }
}
