package org.leanbitlab.files2.data.repo

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.leanbitlab.files2.data.db.LeanDatabaseHelper

class HashStore(
    private val dbHelper: LeanDatabaseHelper,
) {
    private val writableDb: SQLiteDatabase get() = dbHelper.writableDatabase
    private val readableDb: SQLiteDatabase get() = dbHelper.readableDatabase

    fun getHash(path: String, mtime: Long, size: Long): String? {
        val cursor = readableDb.query(
            LeanDatabaseHelper.TABLE_FILE_HASHES,
            arrayOf("blake3_hex"),
            "path = ? AND mtime = ? AND size = ?",
            arrayOf(path, mtime.toString(), size.toString()),
            null,
            null,
            null,
        )
        cursor.use {
            if (it.moveToFirst()) {
                return it.getString(0)
            }
        }
        return null
    }

    fun putHash(path: String, mtime: Long, size: Long, blake3Hex: String): Boolean {
        val values = ContentValues().apply {
            put("path", path)
            put("mtime", mtime)
            put("size", size)
            put("blake3_hex", blake3Hex)
            put("computed_at", System.currentTimeMillis())
        }
        val rowId = writableDb.insertWithOnConflict(
            LeanDatabaseHelper.TABLE_FILE_HASHES,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        return rowId != -1L
    }

    fun deleteHash(path: String): Boolean {
        val rows = writableDb.delete(
            LeanDatabaseHelper.TABLE_FILE_HASHES,
            "path = ?",
            arrayOf(path),
        )
        return rows > 0
    }

    fun clearCache(): Int {
        return writableDb.delete(LeanDatabaseHelper.TABLE_FILE_HASHES, null, null)
    }
}
