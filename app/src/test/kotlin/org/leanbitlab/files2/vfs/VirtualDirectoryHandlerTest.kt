package org.leanbitlab.files2.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.data.model.ArchiveEntry
import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.ui.state.EntryFlag
import org.leanbitlab.files2.ui.state.PathCrumbBuilder
import org.leanbitlab.files2.ui.state.TabsController

class VirtualDirectoryHandlerTest {

    @Test
    fun archiveRootListingParsedCorrectly() {
        val entries = listOf(
            ArchiveEntry(path = "docs/spec/vfs.md", size = 1024L, compressedSize = 512L, mtimeSec = 1700000000L, isDirectory = false),
            ArchiveEntry(path = "docs/readme.txt", size = 256L, compressedSize = 128L, mtimeSec = 1700000000L, isDirectory = false),
            ArchiveEntry(path = "images/logo.png", size = 2048L, compressedSize = 1024L, mtimeSec = 1700000000L, isDirectory = false),
            ArchiveEntry(path = "root_file.txt", size = 64L, compressedSize = 32L, mtimeSec = 1700000000L, isDirectory = false),
        )

        val rootListing = ArchiveVirtualTree.parseArchiveEntries(
            archivePath = "/storage/test.zip",
            innerDir = "",
            entries = entries,
        )

        assertEquals(3, rootListing.size)
        // Dirs first (alphabetical: docs, images), then files (root_file.txt)
        assertTrue(rootListing[0].isDir)
        assertEquals("docs", rootListing[0].name)

        assertTrue(rootListing[1].isDir)
        assertEquals("images", rootListing[1].name)

        assertFalse(rootListing[2].isDir)
        assertEquals("root_file.txt", rootListing[2].name)
        assertEquals(64L, rootListing[2].size)
    }

    @Test
    fun archiveSubfolderListingParsedCorrectly() {
        val entries = listOf(
            ArchiveEntry(path = "docs/spec/vfs.md", size = 1024L, compressedSize = 512L, mtimeSec = 1700000000L, isDirectory = false),
            ArchiveEntry(path = "docs/readme.txt", size = 256L, compressedSize = 128L, mtimeSec = 1700000000L, isDirectory = false),
            ArchiveEntry(path = "images/logo.png", size = 2048L, compressedSize = 1024L, mtimeSec = 1700000000L, isDirectory = false),
        )

        val docsListing = ArchiveVirtualTree.parseArchiveEntries(
            archivePath = "/storage/test.zip",
            innerDir = "docs",
            entries = entries,
        )

        assertEquals(2, docsListing.size)
        assertTrue(docsListing[0].isDir)
        assertEquals("spec", docsListing[0].name)

        assertFalse(docsListing[1].isDir)
        assertEquals("readme.txt", docsListing[1].name)
        assertEquals(256L, docsListing[1].size)
    }

    @Test
    fun trashProjectionEntriesParsedCorrectly() {
        val items = listOf(
            TrashProjectionEntry(
                id = 1L,
                origPath = "/storage/emulated/0/Documents/report.pdf",
                deletedAt = 1700000000000L,
                size = 1048576L,
                stDev = 1L,
                mode = 0x81A4,
                status = 0,
            ),
            TrashProjectionEntry(
                id = 2L,
                origPath = "/storage/emulated/0/Pictures/vacation",
                deletedAt = 1700000005000L,
                size = 0L,
                stDev = 1L,
                mode = 0x41ED,
                status = 0,
            ),
        )

        val virtualEntries = TrashVirtualTree.parseTrashEntries(items)
        assertEquals(2, virtualEntries.size)

        // Dirs first
        assertTrue(virtualEntries[0].isDir)
        assertEquals("vacation", virtualEntries[0].name)
        assertEquals(2L, virtualEntries[0].id)
        assertTrue(virtualEntries[0].meta.contains("Folder"))

        assertFalse(virtualEntries[1].isDir)
        assertEquals("report.pdf", virtualEntries[1].name)
        assertEquals(1L, virtualEntries[1].id)
        assertTrue(virtualEntries[1].meta.contains("1.0 MB") || virtualEntries[1].meta.contains("1 MB") || virtualEntries[1].meta.contains("1.00 MB") || virtualEntries[1].meta.contains("1,048,576"))
    }

    @Test
    fun virtualSnapshotBuilderGeneratesValidDirSnapshot() {
        val entries = listOf(
            VirtualEntry(id = 101L, name = "folder_a", isDir = true, size = 0L, mtime = 1000L, meta = "Folder"),
            VirtualEntry(id = 202L, name = "file_b.txt", isDir = false, size = 512L, mtime = 2000L, meta = "512 B"),
        )

        val snapshot = VirtualSnapshotBuilder.buildSnapshot(entries)
        assertEquals(2, snapshot.count)

        assertEquals("folder_a", snapshot.displayName(0))
        assertEquals(101L, snapshot.id(0))
        assertEquals(0L, snapshot.size(0))
        assertEquals(1000L, snapshot.mtimeMs(0))
        assertTrue((snapshot.entryFlags(0) and EntryFlag.IS_DIR) != 0)
        assertEquals("Folder", snapshot.metaString(0))

        assertEquals("file_b.txt", snapshot.displayName(1))
        assertEquals(202L, snapshot.id(1))
        assertEquals(512L, snapshot.size(1))
        assertEquals(2000L, snapshot.mtimeMs(1))
        assertFalse((snapshot.entryFlags(1) and EntryFlag.IS_DIR) != 0)
        assertEquals("512 B", snapshot.metaString(1))
    }

    @Test
    fun pathCrumbBuilderSupportsVirtualPaths() {
        val root = "/storage/emulated/0".encodeToByteArray()

        val trashCrumbs = PathCrumbBuilder.buildCrumbs("trash:/".encodeToByteArray(), root)
        assertEquals(1, trashCrumbs.size)
        assertEquals("Trash", trashCrumbs[0].label)
        assertEquals("trash:/", trashCrumbs[0].pathBytes.decodeToString())

        val zipRootCrumbs = PathCrumbBuilder.buildCrumbs("zip:/storage/archive.zip".encodeToByteArray(), root)
        assertEquals(1, zipRootCrumbs.size)
        assertEquals("archive.zip", zipRootCrumbs[0].label)

        val zipSubCrumbs = PathCrumbBuilder.buildCrumbs("zip:/storage/archive.zip!sub/nested".encodeToByteArray(), root)
        assertEquals(3, zipSubCrumbs.size)
        assertEquals("archive.zip", zipSubCrumbs[0].label)
        assertEquals("sub", zipSubCrumbs[1].label)
        assertEquals("zip:/storage/archive.zip!sub", zipSubCrumbs[1].pathBytes.decodeToString())
        assertEquals("nested", zipSubCrumbs[2].label)
        assertEquals("zip:/storage/archive.zip!sub/nested", zipSubCrumbs[2].pathBytes.decodeToString())
    }

    @Test
    fun tabsControllerSupportsVirtualTabTitlesAndDeduplication() {
        val controller = TabsController(null, "/storage/emulated/0")
        assertEquals(1, controller.tabs.value.size)

        controller.openTab("trash:/")
        assertEquals(2, controller.tabs.value.size)
        assertEquals("Trash", controller.tabs.value[1].displayName)

        // Opening trash again switches to existing tab
        controller.switchTab(0)
        controller.openTab("trash:/")
        assertEquals(2, controller.tabs.value.size)
        assertEquals(1, controller.activeTabIndex.value)

        // Opening zip
        controller.openTab("zip:/sdcard/bundle.zip")
        assertEquals(3, controller.tabs.value.size)
        assertEquals("bundle.zip", controller.tabs.value[2].displayName)
    }
}
