package org.leanbitlab.files2.data

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.DirPrefs
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.vfs.TrashSidecar
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MetadataRepositoryTest {

    private lateinit var dbHelper: LeanDatabaseHelper
    private lateinit var repo: MetadataRepository

    @Before
    fun setUp() {
        dbHelper = LeanDatabaseHelper(ApplicationProvider.getApplicationContext(), "test_meta.db")
        repo = MetadataRepository(dbHelper)
    }

    @After
    fun tearDown() {
        dbHelper.close()
    }

    @Test
    fun bookmarksPreseedAndCrudOperations() {
        val root = File("/tmp/test_root").apply { mkdirs() }
        repo.preseedStandardBookmarks(root)
        val initial = repo.getBookmarks()
        assertTrue(initial.size >= 5)

        val customId = repo.addBookmark("CustomFolder", "/tmp/custom", isPreseeded = false, order = 10)
        assertTrue(customId > 0)

        val updated = repo.getBookmarks()
        assertTrue(updated.any { it.name == "CustomFolder" && it.path == "/tmp/custom" })

        val removed = repo.removeBookmark("/tmp/custom")
        assertTrue(removed)
        val afterRemoval = repo.getBookmarks()
        assertTrue(afterRemoval.none { it.path == "/tmp/custom" })
    }

    @Test
    fun removedDefaultPlacesStayRemovedAndCanBeAddedAgain() {
        val root = File("/tmp/test_root").apply { mkdirs() }
        repo.preseedStandardBookmarks(root)
        repo.getBookmarks().forEach { assertTrue(repo.removeBookmark(it.path)) }
        repo.preseedStandardBookmarks(root)
        assertEquals(emptyList<String>(), repo.getBookmarks().map { it.name })

        repo.bookmarkFolder("/tmp/custom")
        repo.bookmarkFolder("/tmp/test_root/Download")
        assertEquals(listOf("custom", "Downloads"), repo.getBookmarks().map { it.name })
        repo.getBookmarks().forEach { repo.removeBookmark(it.path) }
        repo.preseedStandardBookmarks(root)
        assertTrue(repo.getBookmarks().isEmpty())
    }

    @Test
    fun staleDevNullBookmarksArePurgedOnPreseed() {
        repo.addBookmark("StaleDocs", "/dev/null/Documents", isPreseeded = true, order = 1)
        repo.addBookmark("StaleMusic", "/dev/null/Music", isPreseeded = true, order = 2)
        val stale = repo.getBookmarks()
        assertTrue(stale.none { it.path.startsWith("/dev/null") })

        val validRoot = File("/tmp/valid_root").apply { mkdirs() }
        repo.preseedStandardBookmarks(validRoot)
        val bookmarks = repo.getBookmarks()
        assertTrue(bookmarks.all { !it.path.startsWith("/dev/null") })
        assertTrue(bookmarks.any { it.name == "Documents" && it.path == "/tmp/valid_root/Documents" })
    }

    @Test
    fun tabsPersistenceAndQuery() {
        val tab1 = TabItem(tabIndex = 0, path = "/sdcard/Downloads", displayName = "Downloads")
        val tab2 = TabItem(tabIndex = 1, path = "/sdcard/Documents", displayName = "Documents")

        repo.saveTab(tab1)
        repo.saveTab(tab2)

        val tabs = repo.getTabs()
        assertEquals(2, tabs.size)
        assertEquals("/sdcard/Downloads", tabs[0].path)
        assertEquals("/sdcard/Documents", tabs[1].path)

        repo.removeTab(0)
        val afterRemove = repo.getTabs()
        assertEquals(1, afterRemove.size)
        assertEquals(1, afterRemove[0].tabIndex)
    }

    @Test
    fun dirPrefsStorageAndLookup() {
        val prefs = DirPrefs(
            path = "/sdcard/DCIM",
            sortField = 2,
            sortDesc = true,
            dirsFirst = true,
            showHidden = false
        )
        repo.setDirPrefs(prefs)

        val retrieved = repo.getDirPrefs("/sdcard/DCIM")
        assertNotNull(retrieved)
        assertEquals(2, retrieved?.sortField)
        assertEquals(true, retrieved?.sortDesc)
        assertEquals(true, retrieved?.dirsFirst)
        assertEquals(false, retrieved?.showHidden)

        assertNull(repo.getDirPrefs("/nonexistent"))
    }

    @Test
    fun trashProjectionAndReconciliation() {
        val entry = TrashProjectionEntry(
            id = 12345L,
            origPath = "/sdcard/note.txt",
            deletedAt = 1000L,
            size = 42L,
            stDev = 1L,
            mode = 0x81a4,
            status = 0
        )
        repo.upsertTrashEntry(entry)
        val list = repo.getTrashEntries()
        assertEquals(1, list.size)
        assertEquals(12345L, list[0].id)

        val sidecar = TrashSidecar(
            version = 1,
            flags = 0,
            id = 99999L,
            deletedAt = 2000L,
            origMtime = 1500L,
            size = 1024L,
            stDev = 1L,
            mode = 0x81a4,
            origPath = "/sdcard/pic.png",
            crc32c = 0x1234
        )
        repo.reconcileWithSidecars(listOf(sidecar))

        val reconciled = repo.getTrashEntries()
        assertEquals(2, reconciled.size)
        assertTrue(reconciled.any { it.id == 99999L && it.origPath == "/sdcard/pic.png" })

        repo.deleteTrashEntry(12345L)
        val afterDel = repo.getTrashEntries()
        assertEquals(1, afterDel.size)
        assertEquals(99999L, afterDel[0].id)
    }

    @Test
    fun safRootsPersistenceAndRestoration() {
        val uri = "saf:content://com.android.externalstorage.documents/tree/primary%3A"
        val id = repo.saveSafRoot(uri, "Primary SD")
        assertTrue(id > 0)

        val roots = repo.getSafRoots()
        assertEquals(1, roots.size)
        assertEquals(uri, roots[0].treeUri)
        assertEquals("Primary SD", roots[0].displayName)

        // Simulate cold restart with new repo instance on same database
        val restartedRepo = MetadataRepository(dbHelper)
        val restored = restartedRepo.getSafRoots()
        assertEquals(1, restored.size)
        assertEquals(uri, restored[0].treeUri)
        assertEquals("Primary SD", restored[0].displayName)

        val removed = repo.removeSafRoot(uri)
        assertTrue(removed)
        assertEquals(0, repo.getSafRoots().size)
    }
}
