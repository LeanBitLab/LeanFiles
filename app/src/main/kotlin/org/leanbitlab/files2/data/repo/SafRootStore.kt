package org.leanbitlab.files2.data.repo

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.SafRootEntry

class SafRootStore(
    private val dbHelper: LeanDatabaseHelper,
) {
    private val writableDb: SQLiteDatabase get() = dbHelper.writableDatabase
    private val readableDb: SQLiteDatabase get() = dbHelper.readableDatabase

    fun getSafRoots(): List<SafRootEntry> {
        val list = ArrayList<SafRootEntry>()
        val cursor = readableDb.query(
            LeanDatabaseHelper.TABLE_SAF_ROOTS,
            null, null, null, null, null,
            "granted_at ASC, id ASC",
        )
        cursor.use {
            val idIdx = it.getColumnIndexOrThrow("id")
            val uriIdx = it.getColumnIndexOrThrow("tree_uri")
            val nameIdx = it.getColumnIndexOrThrow("display_name")
            val timeIdx = it.getColumnIndexOrThrow("granted_at")
            while (it.moveToNext()) {
                list.add(
                    SafRootEntry(
                        id = it.getLong(idIdx),
                        treeUri = it.getString(uriIdx),
                        displayName = it.getString(nameIdx),
                        grantedAt = it.getLong(timeIdx),
                    )
                )
            }
        }
        return list
    }

    fun saveSafRoot(treeUri: String, displayName: String): Long {
        val values = ContentValues().apply {
            put("tree_uri", treeUri)
            put("display_name", displayName)
            put("granted_at", System.currentTimeMillis())
        }
        return writableDb.insertWithOnConflict(
            LeanDatabaseHelper.TABLE_SAF_ROOTS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun removeSafRoot(treeUri: String): Boolean {
        val rows = writableDb.delete(
            LeanDatabaseHelper.TABLE_SAF_ROOTS,
            "tree_uri = ?",
            arrayOf(treeUri),
        )
        return rows > 0
    }
}
