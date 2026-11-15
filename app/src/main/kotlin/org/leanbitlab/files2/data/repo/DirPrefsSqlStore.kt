package org.leanbitlab.files2.data.repo

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.DirPrefs

class DirPrefsSqlStore(
    private val dbHelper: LeanDatabaseHelper,
) {
    private val writableDb: SQLiteDatabase get() = dbHelper.writableDatabase
    private val readableDb: SQLiteDatabase get() = dbHelper.readableDatabase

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
}
