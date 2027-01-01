package org.leanbitlab.files2.host

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.repo.HomeRepository
import org.leanbitlab.files2.ui.goldens.DeterministicSnapshotFixture
import org.leanbitlab.files2.ui.state.DirUiState
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SelectedFolderTest {
    private val dir = "/storage/emulated/0"

    private fun folder(path: String, vararg ids: Long, searching: Boolean = false) = ExternalOpener.resolveSelectedFolder(
        DirUiState(
            currentPathDisplay = path,
            snapshot = DeterministicSnapshotFixture.buildSnapshot(),
            selectedIds = ids.toSet(),
            isSearchActive = searching,
        ),
        HomeRepository(),
    )

    @Test
    fun onlyOneFolderWithAPlainPathCanBeBookmarked() {
        assertEquals("$dir/Photos", folder(dir, 102L))
        assertEquals("/Photos", folder("/", 102L))
        assertEquals("a file", null, folder(dir, 103L))
        assertEquals("two folders", null, folder(dir, 101L, 102L))
        assertEquals("folder and file", null, folder(dir, 102L, 103L))
        assertEquals("search results", null, folder(dir, 102L, searching = true))
        for (p in listOf("trash:", "zip:/a.zip", "saf:content://x", "home:cat/images")) assertEquals(p, null, folder(p, 102L))
    }
}
