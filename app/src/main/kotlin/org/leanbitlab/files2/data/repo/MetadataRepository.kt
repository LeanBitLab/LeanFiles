package org.leanbitlab.files2.data.repo

import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.Bookmark
import org.leanbitlab.files2.data.model.DirPrefs
import org.leanbitlab.files2.data.model.SafRootEntry
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.vfs.TrashSidecar
import java.io.File

class MetadataRepository(
    dbHelper: LeanDatabaseHelper,
) {
    val bookmarks = BookmarkStore(dbHelper)
    val tabs = TabStore(dbHelper)
    val dirPrefs = DirPrefsSqlStore(dbHelper)
    val trashProjection = TrashProjectionStore(dbHelper)
    val safRoots = SafRootStore(dbHelper)
    val transfers = TransferStore(dbHelper)
    val fileHashes = HashStore(dbHelper)

    // Bookmarks delegation
    fun getBookmarks(): List<Bookmark> = bookmarks.getBookmarks()
    fun addBookmark(name: String, path: String, isPreseeded: Boolean = false, order: Int = 0): Long =
        bookmarks.addBookmark(name, path, isPreseeded, order)
    fun bookmarkFolder(path: String) = bookmarks.bookmarkFolder(path)
    fun removeBookmark(path: String): Boolean = bookmarks.removeBookmark(path)
    fun preseedStandardBookmarks(rootDir: File) = bookmarks.preseedStandardBookmarks(rootDir)

    // Tabs delegation
    fun getTabs(): List<TabItem> = tabs.getTabs()
    fun saveTab(tab: TabItem) = tabs.saveTab(tab)
    fun removeTab(tabIndex: Int) = tabs.removeTab(tabIndex)

    // DirPrefs delegation
    fun getDirPrefs(path: String): DirPrefs? = dirPrefs.getDirPrefs(path)
    fun setDirPrefs(prefs: DirPrefs) = dirPrefs.setDirPrefs(prefs)

    // TrashProjection delegation
    fun upsertTrashEntry(entry: TrashProjectionEntry) = trashProjection.upsertTrashEntry(entry)
    fun getTrashEntries(): List<TrashProjectionEntry> = trashProjection.getTrashEntries()
    fun deleteTrashEntry(id: Long) = trashProjection.deleteTrashEntry(id)
    fun clearTrashEntries() = trashProjection.clearAll()
    fun reconcileWithSidecars(sidecars: List<TrashSidecar>) = trashProjection.reconcileWithSidecars(sidecars)

    // SafRoots delegation
    fun getSafRoots(): List<SafRootEntry> = safRoots.getSafRoots()
    fun saveSafRoot(treeUri: String, displayName: String): Long = safRoots.saveSafRoot(treeUri, displayName)
    fun removeSafRoot(treeUri: String): Boolean = safRoots.removeSafRoot(treeUri)
}
