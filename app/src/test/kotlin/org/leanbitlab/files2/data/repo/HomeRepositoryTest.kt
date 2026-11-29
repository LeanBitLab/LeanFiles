package org.leanbitlab.files2.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.leanbitlab.files2.ui.state.SortSpec
import org.leanbitlab.files2.ui.state.VirtualDirectoryHandler
import org.leanbitlab.files2.vfs.VirtualEntry

class HomeRepositoryTest {
    @Test
    fun mapsExtensionsToHomeCategories() {
        assertEquals(HomeCategory.IMAGES, HomeRepository.mapCategory("jpg"))
        assertEquals(HomeCategory.VIDEO, HomeRepository.mapCategory("mp4"))
        assertEquals(HomeCategory.AUDIO, HomeRepository.mapCategory("mp3"))
        assertEquals(HomeCategory.DOCUMENTS, HomeRepository.mapCategory("pdf"))
        assertEquals(HomeCategory.ARCHIVES, HomeRepository.mapCategory("zip"))
        assertEquals(HomeCategory.APPS, HomeRepository.mapCategory("apk"))
        assertNull(HomeRepository.mapCategory("bin"))
    }

    @Test
    fun parsesCategoryRoute() {
        assertEquals(HomeCategory.IMAGES, HomeCategory.fromRoute("home:cat/IMAGES"))
        assertEquals(HomeCategory.RECENT, HomeCategory.fromRoute("home:cat/RECENT"))
        assertNull(HomeCategory.fromRoute("home:"))
    }

    @Test
    fun sortsVirtualEntriesBySizeDateExtAndName() {
        val entries = listOf(
            VirtualEntry(1L, "alpha.png", isDir = false, size = 300L, mtime = 100L, meta = ""),
            VirtualEntry(2L, "beta.jpg", isDir = false, size = 100L, mtime = 300L, meta = ""),
            VirtualEntry(3L, ".hidden.jpg", isDir = false, size = 50L, mtime = 400L, meta = ""),
            VirtualEntry(4L, "docs", isDir = true, size = 0L, mtime = 50L, meta = ""),
        )
        val bySizeDesc = VirtualDirectoryHandler.sortEntries(
            entries,
            SortSpec.FIELD_SIZE or SortSpec.FLAG_DESC or SortSpec.FLAG_DIRS_FIRST,
            filterFlags = 1,
        )
        assertEquals(listOf("docs", "alpha.png", "beta.jpg"), bySizeDesc.map { it.name })

        val byExtAsc = VirtualDirectoryHandler.sortEntries(
            entries,
            SortSpec.FIELD_EXT,
            filterFlags = 0,
        )
        assertEquals(listOf("docs", ".hidden.jpg", "beta.jpg", "alpha.png"), byExtAsc.map { it.name })

        val byDateDesc = VirtualDirectoryHandler.sortEntries(
            entries,
            SortSpec.FIELD_MTIME or SortSpec.FLAG_DESC,
            filterFlags = 1,
        )
        assertEquals(listOf("beta.jpg", "alpha.png", "docs"), byDateDesc.map { it.name })
    }
}
