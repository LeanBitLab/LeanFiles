package org.leanbitlab.files2.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.goldens.DeterministicSnapshotFixture
import org.leanbitlab.files2.ui.goldens.FixtureEntry
import org.leanbitlab.files2.ui.state.ActiveDialog
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.FileMutationsController
import org.leanbitlab.files2.ui.state.TrashController
import java.io.File

/** TRASH-SAFETY-001: AC-TS-02 and AC-TS-03. */
@OptIn(ExperimentalCoroutinesApi::class)
class CrossVolumeDeleteTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val deleted = mutableListOf<String>()
    private val notices = mutableListOf<String>()
    private var reloads = 0
    private var deleteStatus = Errors.OK

    /** "xdev*" cannot cross volumes, "bad" fails to trash, anything else is trashed. */
    private val bridge = object : FakeBridgeClient() {
        override suspend fun trashEntry(pathBytes: ByteArray, flags: Int, trashDirBytes: ByteArray?): Pair<Int, Long> {
            val name = pathBytes.decodeToString()
            return when {
                name.startsWith("xdev") -> Errors.ERR_XDEV to 0L
                name == "bad" -> Errors.ERR_ACCES to 0L
                else -> Errors.OK to 1L
            }
        }

        override suspend fun deleteEntry(pathBytes: ByteArray, flags: Int): Pair<Int, Unit> {
            deleted += "${pathBytes.decodeToString()}:$flags"
            return deleteStatus to Unit
        }
    }

    private fun run() = dispatcher.scheduler.advanceUntilIdle()

    private fun delete(vararg names: String): Pair<FileMutationsController, MutableStateFlow<DirUiState>> {
        val entries = names.mapIndexed { i, n -> FixtureEntry(i + 1L, n, n == "xdevdir", 0L, 0L, "") }
        val state = MutableStateFlow(
            DirUiState(
                snapshot = DeterministicSnapshotFixture.buildSnapshot(entries),
                selectedIds = entries.map { it.id }.toSet(),
                storageMode = StorageMode.ALL_FILES,
            ),
        )
        val trash = TrashController(bridge, null, scope, dispatcher, dispatcher)
        val controller = FileMutationsController(
            bridge, scope, state, File("unused"), trash, { reloads++ }, onNotice = { notices += it },
        )
        controller.deleteSelected { it }
        run()
        return controller to state
    }

    private fun prompt(state: MutableStateFlow<DirUiState>) = state.value.activeDialog as ActiveDialog.CrossVolumeDelete

    @Test
    fun confirmDeletesOnlyCrossVolumeItems() {
        val (controller, state) = delete("ok", "xdevfile", "xdevdir")
        assertEquals(2, prompt(state).items.size)
        assertEquals(emptyList<String>(), deleted)

        controller.confirmCrossVolumeDelete()
        run()
        assertEquals(listOf("xdevfile:0", "xdevdir:1"), deleted)
        assertNull(state.value.activeDialog)
        assertEquals(emptyList<String>(), notices)
    }

    @Test
    fun cancelKeepsItemsAndReportsOtherFailures() {
        val (controller, state) = delete("xdevfile", "bad")
        assertEquals(emptyList<String>(), notices)

        controller.cancelCrossVolumeDelete()
        run()
        assertEquals(emptyList<String>(), deleted)
        assertNull(state.value.activeDialog)
        assertEquals(listOf("DELETE FAILED · 1 OF 2 · ${Errors.nameOf(Errors.ERR_ACCES)}"), notices)
    }

    @Test
    fun trashFailureReportsAndReloadsWithoutErrorPanel() {
        val (_, state) = delete("ok", "bad")
        assertEquals(listOf("DELETE FAILED · 1 OF 2 · ${Errors.nameOf(Errors.ERR_ACCES)}"), notices)
        assertEquals(1, reloads)
        assertNull(state.value.errorMessage)
    }

    @Test
    fun failedPermanentDeleteIsReported() {
        deleteStatus = Errors.ERR_IO
        val (controller, _) = delete("xdevfile", "bad")
        controller.confirmCrossVolumeDelete()
        run()
        assertEquals(listOf("DELETE FAILED · 2 OF 2 · ${Errors.nameOf(Errors.ERR_IO)}"), notices)
    }

    @Test
    fun trashStaysOnTheVolumeOfTheDeletedFile() {
        val controller = FileMutationsController(
            bridge, scope, MutableStateFlow(DirUiState()), File("app"), TrashController(bridge, null, scope, dispatcher, dispatcher), {},
        )
        assertEquals(File("/storage/1A2B-3C4D/.leanfiles_trash"), controller.resolveCurrentTrashDir("/storage/1A2B-3C4D/DCIM"))
        assertEquals(File("/storage/emulated/0/.leanfiles_trash"), controller.resolveCurrentTrashDir("/storage/emulated/0/DCIM"))
        assertEquals(File("app/.leanfiles_trash"), controller.resolveCurrentTrashDir("/data/local"))
    }
}
