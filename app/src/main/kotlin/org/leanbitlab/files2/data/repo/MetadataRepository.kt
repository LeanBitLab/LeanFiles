package org.leanbitlab.files2.data.repo

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.Bookmark
import org.leanbitlab.files2.data.model.DirPrefs
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.vfs.TrashSidecar
import java.io.File

class MetadataRepository(
    private val dbHelper: LeanDatabaseHelper,
) {
    private val writableDb: SQLiteDatabase get() = dbHelper.writableDatabase
    private val readableDb: SQLiteDatabase get() = dbHelper.readableDatabase

    // --- Bookmarks Management ---

    fun getBookmarks(): List<Bookmark> {
        val list = ArrayList<Bookmark>()
        val cursor = readableDb.query(
            LeanDatabaseHelper.TABLE_BOOKMARKS,
            null, null, null, null, null,
            "display_order ASC, id ASC"
        )
        cursor.use {
            val idIdx = it.getColumnIndexOrThrow("id")
            val nameIdx = it.getColumnIndexOrThrow("name")
            val pathIdx = it.getColumnIndexOrThrow("path")
            val preIdx = it.getColumnIndexOrThrow("is_preseeded")
            val ordIdx = it.getColumnIndexOrThrow("display_order")
            while (it.moveToNext()) {
                list.add(
                    Bookmark(
                        id = it.getLong(idIdx),
                        name = it.getString(nameIdx),
                        path = it.getString(pathIdx),
                        isPreseeded = it.getInt(preIdx) != 0,
                        displayOrder = it.getInt(ordIdx),
                    )
                )
            }
        }
        return list
    }

    fun addBookmark(name: String, path: String, isPreseeded: Boolean = false, order: Int = 0): Long {
        val values = ContentValues().apply {
            put("name", name)
            put("path", path)
            put("is_preseeded", if (isPreseeded) 1 else 0)
            put("display_order", order)
        }
        return writableDb.insertWithOnConflict(
            LeanDatabaseHelper.TABLE_BOOKMARKS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun removeBookmark(path: String): Boolean {
        val rows = writableDb.delete(
            LeanDatabaseHelper.TABLE_BOOKMARKS,
            "path = ?",
            arrayOf(path)
        )
        return rows > 0
    }

    fun preseedStandardBookmarks(rootDir: File) {
        val standards = listOf(
            "Documents" to "Documents",
            "Downloads" to "Download",
            "Camera" to "DCIM/Camera",
            "Pictures" to "Pictures",
            "Music" to "Music",
            "Movies" to "Movies"
        )
        writableDb.beginTransaction()
        try {
            var order = 0
            for ((label, rel) in standards) {
                val f = File(rootDir, rel)
                val values = ContentValues().apply {
                    put("name", label)
                    put("path", f.absolutePath)
                    put("is_preseeded", 1)
                    put("display_order", order++)
                }
                writableDb.insertWithOnConflict(
                    LeanDatabaseHelper.TABLE_BOOKMARKS,
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }
            writableDb.setTransactionSuccessful()
        } finally {
            writableDb.endTransaction()
        }
    }

    // --- Tabs Management ---

    fun getTabs(): List<TabItem> {
        val list = ArrayList<TabItem>()
        val cursor = readableDb.query(
            LeanDatabaseHelper.TABLE_TABS,
            null, null, null, null, null,
            "tab_index ASC"
        )
        cursor.use {
            val idIdx = it.getColumnIndexOrThrow("id")
            val idxIdx = it.getColumnIndexOrThrow("tab_index")
            val pathIdx = it.getColumnIndexOrThrow("path")
            val nameIdx = it.getColumnIndexOrThrow("display_name")
            val createIdx = it.getColumnIndexOrThrow("created_at")
            while (it.moveToNext()) {
                list.add(
                    TabItem(
                        id = it.getLong(idIdx),
                        tabIndex = it.getInt(idxIdx),
                        path = it.getString(pathIdx),
                        displayName = it.getString(nameIdx),
                        createdAt = it.getLong(createIdx),
                    )
                )
            }
        }
        return list
    }

    fun saveTab(tab: TabItem) {
        val values = ContentValues().apply {
            put("tab_index", tab.tabIndex)
            put("path", tab.path)
            put("display_name", tab.displayName)
            put("created_at", tab.createdAt)
        }
        writableDb.insertWithOnConflict(
            LeanDatabaseHelper.TABLE_TABS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun removeTab(tabIndex: Int) {
        writableDb.delete(
            LeanDatabaseHelper.TABLE_TABS,
            "tab_index = ?",
            arrayOf(tabIndex.toString())
        )
    }

    // --- Directory Preferences ---

    fun getDirPrefs(path: String): DirPrefs? {
        val cursor = readableDb.query(
            LeanDatabaseHelper.TABLE_DIR_PREFS,
            null,
            "path = ?",
            arrayOf(path),
            null, null, null
        )
        return cursor.use {
            if (it.moveToFirst()) {
                DirPrefs(
                    path = it.getString(it.getColumnIndexOrThrow("path")),
                    sortField = it.getInt(it.getColumnIndexOrThrow("sort_field")),
                    sortDesc = it.getInt(it.getColumnIndexOrThrow("sort_desc")) != 0,
                    dirsFirst = it.getInt(it.getColumnIndexOrThrow("dirs_first")) != 0,
                    showHidden = it.getInt(it.getColumnIndexOrThrow("show_hidden")) != 0,
                )
            } else null
        }
    }

    fun setDirPrefs(prefs: DirPrefs) {
        val values = ContentValues().apply {
            put("path", prefs.path)
            put("sort_field", prefs.sortField)
            put("sort_desc", if (prefs.sortDesc) 1 else 0)
            put("dirs_first", if (prefs.dirsFirst) 1 else 0)
            put("show_hidden", if (prefs.showHidden) 1 else 0)
        }
        writableDb.insertWithOnConflict(
            LeanDatabaseHelper.TABLE_DIR_PREFS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    // --- Trash Projection ---

    fun upsertTrashEntry(entry: TrashProjectionEntry) {
        val values = ContentValues().apply {
            put("id", entry.id)
            put("orig_path", entry.origPath)
            put("deleted_at", entry.deletedAt)
            put("size", entry.size)
            put("st_dev", entry.stDev)
            put("mode", entry.mode)
            put("status", entry.status)
        }
        writableDb.insertWithOnConflict(
            LeanDatabaseHelper.TABLE_TRASH_PROJECTION,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun getTrashEntries(): List<TrashProjectionEntry> {
        val list = ArrayList<TrashProjectionEntry>()
        val cursor = readableDb.query(
            LeanDatabaseHelper.TABLE_TRASH_PROJECTION,
            null,
            "status = 0",
            null, null, null,
            "deleted_at DESC"
        )
        cursor.use {
            val idIdx = it.getColumnIndexOrThrow("id")
            val pathIdx = it.getColumnIndexOrThrow("orig_path")
            val delIdx = it.getColumnIndexOrThrow("deleted_at")
            val sizeIdx = it.getColumnIndexOrThrow("size")
            val devIdx = it.getColumnIndexOrThrow("st_dev")
            val modeIdx = it.getColumnIndexOrThrow("mode")
            val statusIdx = it.getColumnIndexOrThrow("status")
            while (it.moveToNext()) {
                list.add(
                    TrashProjectionEntry(
                        id = it.getLong(idIdx),
                        origPath = it.getString(pathIdx),
                        deletedAt = it.getLong(delIdx),
                        size = it.getLong(sizeIdx),
                        stDev = it.getLong(devIdx),
                        mode = it.getInt(modeIdx),
                        status = it.getInt(statusIdx),
                    )
                )
            }
        }
        return list
    }

    fun deleteTrashEntry(id: Long) {
        writableDb.delete(
            LeanDatabaseHelper.TABLE_TRASH_PROJECTION,
            "id = ?",
            arrayOf(id.toString())
        )
    }

    fun reconcileWithSidecars(sidecars: List<TrashSidecar>) {
        writableDb.beginTransaction()
        try {
            for (sc in sidecars) {
                val values = ContentValues().apply {
                    put("id", sc.id)
                    put("orig_path", sc.origPath)
                    put("deleted_at", sc.deletedAt)
                    put("size", sc.size)
                    put("st_dev", sc.stDev)
                    put("mode", sc.mode)
                    put("status", 0)
                }
                writableDb.insertWithOnConflict(
                    LeanDatabaseHelper.TABLE_TRASH_PROJECTION,
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            writableDb.setTransactionSuccessful()
        } finally {
            writableDb.endTransaction()
        }
    }
}
