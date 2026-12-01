package org.leanbitlab.files2.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.state.ActiveDialog
import org.leanbitlab.files2.ui.state.Clipboard
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DirUiState
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** UI-EXTRACT-001: AC-EX-01 and AC-EX-02. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExtractStagingModelTest {
    private val root: File = Files.createTempDirectory("extract_staging").toFile()
    private val archive = File(root, "photos.zip").path

    private fun model() = DirScreenModel(FakeBridgeClient(), root, root)

    @Test
    fun stagingShowsTheArchiveFolderWithoutADialog() {
        val model = model()
        model.setTestState(
            DirUiState(
                currentPathDisplay = "/elsewhere",
                activeDialog = ActiveDialog.ArchiveViewer,
                clipboard = Clipboard(isCut = false, items = listOf("a" to "/a".encodeToByteArray())),
                selectedIds = setOf(1L),
            ),
        )

        model.dialogCoordinator.stageExtract(archive)

        val state = model.state.value
        assertEquals(archive, state.pendingExtract)
        assertEquals(root.path, state.currentPathDisplay)
        assertNull(state.activeDialog)
        assertNull(state.clipboard)
        assertEquals(emptySet<Long>(), state.selectedIds)
    }

    @Test
    fun cancelAndNewClipboardClearTheStagedArchive() {
        val model = model()
        model.dialogCoordinator.stageExtract(archive)
        model.dialogCoordinator.cancelExtract()
        assertNull(model.state.value.pendingExtract)

        model.dialogCoordinator.stageExtract(archive)
        model.setTestState(
            model.state.value.copy(snapshot = org.leanbitlab.files2.ui.goldens.DeterministicSnapshotFixture.buildSnapshot()),
        )
        model.toggleSelect(101L)
        model.copySelected()
        assertNull(model.state.value.pendingExtract)
        assertNotNull(model.state.value.clipboard)
    }
}
