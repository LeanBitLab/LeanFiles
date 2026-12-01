package org.leanbitlab.files2.ui

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.goldens.DeterministicSnapshotFixture
import org.leanbitlab.files2.ui.goldens.FixtureEntry
import org.leanbitlab.files2.ui.state.ConflictResolution
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.FileMutationsController
import org.leanbitlab.files2.ui.state.TrashController
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.nio.file.Files

/** TRASH-SAFETY-001: AC-TS-01 and AC-TS-04..07. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrashSafetyTest {
    private lateinit var repo: MetadataRepository
    private lateinit var root: File
    private lateinit var trash: File
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    /** Stands in for native trash_entry with a real same-volume move. */
    private inner class MovingBridge(var trashStatus: Int = Errors.OK) : FakeBridgeClient() {
        val deleted = mutableListOf<String>()
        private var nextId = 100L

        override suspend fun trashEntry(pathBytes: ByteArray, flags: Int, trashDirBytes: ByteArray?): Pair<Int, Long> {
            if (trashStatus != Errors.OK) return trashStatus to 0L
            val id = nextId++
            val src = File(pathBytes.decodeToString())
            if (!src.renameTo(payload(id))) return Errors.ERR_IO to 0L
            sidecar(id).writeText(src.absolutePath)
            return Errors.OK to id
        }

        override suspend fun deleteEntry(pathBytes: ByteArray, flags: Int): Pair<Int, Unit> {
            deleted += pathBytes.decodeToString()
            return Errors.OK to Unit
        }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        repo = MetadataRepository(LeanDatabaseHelper(context, "test_trash_safety.db"))
        repo.clearTrashEntries()
        root = Files.createTempDirectory("trash_safety").toFile()
        trash = File(root, ".leanfiles_trash").apply { mkdirs() }
    }

    private fun payload(id: Long) = File(trash, "%016x.payload".format(id))
    private fun sidecar(id: Long) = File(trash, "%016x.lftrash".format(id))
    private fun hasRow(id: Long) = repo.getTrashEntries().any { it.id == id }
    private fun run() = dispatcher.scheduler.advanceUntilIdle()
    private fun controller(bridge: FakeBridgeClient = MovingBridge()) =
        TrashController(bridge, repo, scope, dispatcher, dispatcher)

    private fun seed(id: Long, orig: File) {
        sidecar(id).writeText("sidecar")
        repo.upsertTrashEntry(TrashProjectionEntry(id, orig.absolutePath, 1L, 0L, 0L, 0, 0))
    }

    private fun folderPayload(id: Long): File = payload(id).apply {
        File(this, "a/b").mkdirs()
        File(this, "a/b/deep.txt").writeText("deep")
    }

    private fun restore(c: TrashController, id: Long, target: File, choice: ConflictResolution? = null) {
        c.restoreItem(
            id = id, trashDir = trash, targetPathOverride = target.absolutePath,
            onConflict = { _, resolve -> choice?.let(resolve) }, onRestored = {},
        )
        run()
    }

    private fun deleteWithStatus(status: Int) {
        val bridge = MovingBridge(status)
        val victim = File(root, "victim").apply { mkdirs() }
        val snap = DeterministicSnapshotFixture.buildSnapshot(listOf(FixtureEntry(1L, "victim", true, 0L, 0L, "")))
        val state = MutableStateFlow(
            DirUiState(snapshot = snap, selectedIds = setOf(1L), storageMode = StorageMode.ALL_FILES),
        )
        FileMutationsController(bridge, scope, state, root, controller(bridge), {})
            .deleteSelected { victim.absolutePath.encodeToByteArray() }
        run()
        assertEquals(emptyList<String>(), bridge.deleted)
        assertTrue(victim.isDirectory)
    }

    @Test
    fun crossVolumeTrashFailureNeverDeletes() = deleteWithStatus(Errors.ERR_XDEV)

    @Test
    fun otherTrashFailureNeverDeletes() = deleteWithStatus(Errors.ERR_IO)

    @Test
    fun purgeAndEmptyRemoveFoldersWithoutFollowingLinks() {
        val outside = File(root, "outside").apply { mkdirs() }
        val keep = File(outside, "keep.txt").apply { writeText("keep") }
        for (id in listOf(1L, 2L)) {
            folderPayload(id)
            Files.createSymbolicLink(File(payload(id), "a/dirlink").toPath(), outside.toPath())
            Files.createSymbolicLink(File(payload(id), "a/filelink").toPath(), keep.toPath())
            seed(id, File(root, "dir$id"))
        }
        val c = controller()

        c.purgeItem(1L, trash)
        run()
        assertTrue(!payload(1L).exists() && !sidecar(1L).exists() && !hasRow(1L))

        c.emptyTrash(trash)
        run()
        assertTrue(!payload(2L).exists() && !sidecar(2L).exists() && !hasRow(2L))
        assertEquals("keep", keep.readText())
    }

    @Test
    fun failedPurgeKeepsEntryAndEmptyContinues() {
        val locked = File(folderPayload(1L), "a/b")
        seed(1L, File(root, "stuck"))
        payload(2L).writeText("x")
        seed(2L, File(root, "fine"))
        assertTrue(locked.setWritable(false))
        try {
            val c = controller()
            var reloads = 0
            c.purgeItem(1L, trash) { reloads++ }
            run()
            assertTrue(payload(1L).exists() && sidecar(1L).exists() && hasRow(1L))

            c.emptyTrash(trash) { reloads++ }
            run()
            assertTrue(payload(1L).exists() && sidecar(1L).exists() && hasRow(1L))
            assertTrue(!payload(2L).exists() && !sidecar(2L).exists() && !hasRow(2L))
            assertEquals(2, reloads)
        } finally {
            locked.setWritable(true)
        }
    }

    private fun assertKept(id: Long) {
        assertTrue("payload", payload(id).exists())
        assertTrue("sidecar", sidecar(id).exists())
        assertTrue("row", hasRow(id))
    }

    @Test
    fun failedRestoreKeepsEntry() {
        val blocker = File(root, "blocker").apply { writeText("a file, not a folder") }
        val target = File(blocker, "child.txt")
        payload(1L).writeText("data")
        seed(1L, target)
        restore(controller(), 1L, target)
        assertKept(1L)
    }

    @Test
    fun failedUndoKeepsEntry() {
        val blocker = File(root, "blocker").apply { writeText("a file, not a folder") }
        payload(1L).writeText("data")
        seed(1L, File(blocker, "child.txt"))
        // A valid sidecar is needed because undo has no target override.
        sidecar(1L).writeBytes(javaClass.getResourceAsStream("/fixtures/0000000000000042.lftrash")!!.readBytes())
        val c = controller()
        c.triggerUndo(1L, File(blocker, "child.txt").absolutePath)
        payload(1L).delete()
        c.undoLastTrash(trash, onRestored = {})
        run()
        assertTrue(sidecar(1L).exists() && hasRow(1L))
    }

    private fun replace(isDir: Boolean) {
        val target = File(root, "target")
        if (isDir) File(target, "sub").apply { mkdirs() }.also { File(it, "old.txt").writeText("old") }
        else target.writeText("old")
        payload(1L).writeText("new")
        seed(1L, target)

        restore(controller(), 1L, target, ConflictResolution.REPLACE)

        assertEquals("new", target.readText())
        assertTrue(!payload(1L).exists() && !sidecar(1L).exists() && !hasRow(1L))
        assertTrue("old item is in trash", hasRow(100L) && sidecar(100L).exists())
        val old = if (isDir) File(payload(100L), "sub/old.txt") else payload(100L)
        assertEquals("old", old.readText())
    }

    @Test
    fun replaceFileMovesOldOneToTrash() = replace(isDir = false)

    @Test
    fun replaceFolderMovesOldOneToTrash() = replace(isDir = true)

    @Test
    fun replaceChangesNothingWhenTargetCannotBeTrashed() {
        val target = File(root, "target").apply { writeText("old") }
        payload(1L).writeText("new")
        seed(1L, target)
        restore(controller(MovingBridge(Errors.ERR_ACCES)), 1L, target, ConflictResolution.REPLACE)
        assertEquals("old", target.readText())
        assertKept(1L)
    }

    @Test
    fun replacePutsTargetBackWhenRestoreFails() {
        val target = File(root, "target").apply { writeText("old") }
        payload(1L).writeText("new")
        seed(1L, target)
        val bridge = object : FakeBridgeClient() {
            override suspend fun trashEntry(pathBytes: ByteArray, flags: Int, trashDirBytes: ByteArray?): Pair<Int, Long> {
                target.renameTo(payload(100L))
                sidecar(100L).writeText("displaced")
                payload(1L).delete() // makes the following restore move fail
                return Errors.OK to 100L
            }
        }
        restore(controller(bridge), 1L, target, ConflictResolution.REPLACE)
        assertEquals("old", target.readText())
        assertTrue(!sidecar(100L).exists() && !hasRow(100L))
        assertTrue(sidecar(1L).exists() && hasRow(1L))
    }
}
