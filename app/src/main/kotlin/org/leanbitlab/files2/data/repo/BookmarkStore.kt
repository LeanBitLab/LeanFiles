package org.leanbitlab.files2.data.repo

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.Bookmark
import java.io.File

class BookmarkStore(
    private val dbHelper: LeanDatabaseHelper,
) {
    private val writableDb: SQLiteDatabase get() = dbHelper.writableDatabase
    private val readableDb: SQLiteDatabase get() = dbHelper.readableDatabase

    fun getBookmarks(): List<Bookmark> {
        val list = ArrayList<Bookmark>()
        val cursor = readableDb.query(
            LeanDatabaseHelper.TABLE_BOOKMARKS,
            null,
            "path NOT LIKE '/dev/null%' AND display_order >= 0",
            null,
            null,
            null,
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

    /** Adds [path] at the end of the list. A removed default place comes back under its own name. */
    fun bookmarkFolder(path: String) {
        val next = readableDb.rawQuery("SELECT COALESCE(MAX(display_order), -1) + 1 FROM bookmarks", null)
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }
        if (setOrder(path, next, "path = ?") == 0) addBookmark(File(path).name, path, order = next)
    }

    private fun setOrder(path: String, order: Int, where: String): Int = writableDb.update(
        LeanDatabaseHelper.TABLE_BOOKMARKS,
        ContentValues().apply { put("display_order", order) },
        where,
        arrayOf(path),
    )

    /** A default place is only hidden (order -1): with its row gone, the next start would add the defaults again. */
    fun removeBookmark(path: String): Boolean {
        if (setOrder(path, -1, "path = ? AND is_preseeded = 1") > 0) return true
        val rows = writableDb.delete(
            LeanDatabaseHelper.TABLE_BOOKMARKS,
            "path = ?",
            arrayOf(path)
        )
        return rows > 0
    }

    fun preseedStandardBookmarks(rootDir: File) {
        purgeStalePreseededBookmarks()
        if (rootDir.path == "/dev/null" || !rootDir.exists()) return
        val hasAnyPreseeded = readableDb.rawQuery(
            "SELECT 1 FROM bookmarks WHERE is_preseeded = 1 LIMIT 1",
            null
        ).use { it.moveToFirst() }
        if (hasAnyPreseeded) return
        val standards = listOf(
            "Documents" to "Documents",
            "Downloads" to "Download",
            "DCIM" to "DCIM",
            "Pictures" to "Pictures",
            "Music" to "Music",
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

    fun purgeStalePreseededBookmarks(): Int {
        return writableDb.delete(
            LeanDatabaseHelper.TABLE_BOOKMARKS,
            "path LIKE '/dev/null%' OR (is_preseeded = 1 AND path NOT LIKE '/%')",
            null
        )
    }
}
