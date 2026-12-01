package org.leanbitlab.files2.ui

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.state.TrashController
import org.leanbitlab.files2.ui.state.VirtualDirectoryHandler
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** TRASH-FOLLOWUP-001: AC-TF-01..03. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrashFoldersTest {
    private lateinit var repo: MetadataRepository
    private lateinit var root: File
    private lateinit var primary: File
    private lateinit var private_: File
    private lateinit var controller: TrashController
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val unreadable = mutableListOf<File>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        repo = MetadataRepository(LeanDatabaseHelper(context, "test_trash_folders.db"))
        repo.clearTrashEntries()
        root = Files.createTempDirectory("trash_folders").toFile()
        primary = File(root, "primary/.leanfiles_trash").apply { mkdirs() }
        private_ = File(root, "private/.leanfiles_trash").apply { mkdirs() }
        controller = TrashController(FakeBridgeClient(), repo, scope, dispatcher, dispatcher)
        controller.knownTrashDirs = listOf(primary, private_)
    }

    @After
    fun tearDown() {
        unreadable.forEach { it.setReadable(true) }
    }

    private fun payload(dir: File, id: Long) = File(dir, "%016x.payload".format(id))
    private fun sidecar(dir: File, id: Long) = File(dir, "%016x.lftrash".format(id))
    private fun row(id: Long) = repo.upsertTrashEntry(TrashProjectionEntry(id, "/x/$id", id, 0L, 0L, 0, 0))
    private fun hasRow(id: Long) = repo.getTrashEntries().any { it.id == id }
    private fun run() = dispatcher.scheduler.advanceUntilIdle()

    private fun seed(dir: File, id: Long) {
        payload(dir, id).writeText("data$id")
        sidecar(dir, id).writeText("not a valid sidecar")
        row(id)
    }

    private fun makeUnreadable(dir: File) {
        assertTrue(dir.setReadable(false))
        unreadable += dir
    }

    private fun reconcile() {
        controller.reconcileWithDisk(primary)
        run()
    }

    @Test
    fun restoreUsesTheFolderThatHoldsTheEntry() {
        seed(private_, 1L)
        val target = File(root, "restored.txt")
        controller.restoreItem(id = 1L, trashDir = primary, targetPathOverride = target.path, onRestored = {})
        run()
        assertEquals("data1", target.readText())
        assertTrue(!sidecar(private_, 1L).exists() && !hasRow(1L))
    }

    @Test
    fun purgeUsesTheFolderThatHoldsTheEntry() {
        seed(private_, 1L)
        controller.purgeItem(1L, primary)
        run()
        assertTrue(!payload(private_, 1L).exists() && !sidecar(private_, 1L).exists() && !hasRow(1L))
    }

    @Test
    fun purgeKeepsRowWhenEntryCannotBeLocated() {
        seed(private_, 1L)
        makeUnreadable(private_)
        private_.setExecutable(false)
        try {
            controller.purgeItem(1L, primary)
            run()
            assertTrue(hasRow(1L))
        } finally {
            private_.setExecutable(true)
        }
    }

    @Test
    fun emptyTrashCoversBothFolders() {
        seed(primary, 1L)
        seed(private_, 2L)
        controller.emptyTrash(primary)
        run()
        assertTrue(!payload(primary, 1L).exists() && !payload(private_, 2L).exists())
        assertTrue(!hasRow(1L) && !hasRow(2L))
    }

    @Test
    fun emptyTrashKeepsRowsOfAnUnlistableFolder() {
        seed(primary, 1L)
        seed(private_, 2L)
        makeUnreadable(private_)
        controller.emptyTrash(primary)
        run()
        assertTrue(!hasRow(1L))
        assertTrue(hasRow(2L))
    }

    @Test
    fun reconcileRemovesRowsWithoutFiles() {
        row(1L)
        reconcile()
        assertTrue(!hasRow(1L))
    }

    @Test
    fun reconcileRemovesRowsWhenAFolderIsConfirmedAbsent() {
        private_.deleteRecursively()
        row(1L)
        reconcile()
        assertTrue(!hasRow(1L))
    }

    @Test
    fun reconcileKeepsRowsWithAnyFileLeft() {
        payload(private_, 1L).writeText("payload only")
        sidecar(primary, 2L).writeText("corrupt sidecar only")
        row(1L)
        row(2L)
        row(3L)
        reconcile()
        assertTrue(hasRow(1L) && hasRow(2L))
        assertTrue(!hasRow(3L))
    }

    @Test
    fun reconcileKeepsRowsWhenAFolderCannotBeListed() {
        row(1L)
        makeUnreadable(private_)
        reconcile()
        assertTrue(hasRow(1L))
    }

    @Test
    fun reconcileKeepsRowsWhenOnlyOneFolderIsKnown() {
        controller.knownTrashDirs = emptyList()
        row(1L)
        reconcile()
        assertTrue(hasRow(1L))
    }

    @Test
    fun trashListingIsReconciledBeforeItLoads() {
        row(1L)
        var listed = -1
        CoroutineScope(dispatcher).launch {
            listed = VirtualDirectoryHandler.loadTrashSnapshot(controller, listOf(primary, private_)).count
        }
        run()
        assertEquals(0, listed)
    }
}
