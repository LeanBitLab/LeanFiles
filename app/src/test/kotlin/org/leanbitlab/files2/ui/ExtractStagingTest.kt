package org.leanbitlab.files2.ui

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.ExtractTarget

/** UI-EXTRACT-001: AC-EX-02 and AC-EX-03. */
class ExtractStagingTest {
    private fun target(vararg taken: String) =
        ExtractTarget.folderFor("/a/photos.zip", "/dest") { it in taken }

    @Test
    fun freeNameIsUsedAsIs() = assertEquals("/dest/photos", target())

    @Test
    fun takenNamesGetANumber() =
        assertEquals("/dest/photos (2)", target("/dest/photos", "/dest/photos (1)"))

    @Test
    fun trailingSlashIsNotDoubled() =
        assertEquals("/photos", ExtractTarget.folderFor("/a/photos.zip", "/") { false })

    @Test
    fun extractHereOnlyInRealFolders() {
        val state = MutableStateFlow(DirUiState(currentPathDisplay = "/dest", pendingExtract = "/a/photos.zip"))
        assertTrue(state.value.canExtractHere)
        for (virtual in listOf("home:", "home:cat/RECENT", "zip:/a/x.zip", "archive:/a/x.tar", "trash:/")) {
            assertFalse(virtual, state.value.copy(currentPathDisplay = virtual).canExtractHere)
        }
        assertFalse(state.value.copy(pendingExtract = null).canExtractHere)
    }
}
