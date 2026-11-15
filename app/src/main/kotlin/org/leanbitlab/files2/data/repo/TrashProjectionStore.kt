package org.leanbitlab.files2.data.repo

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.vfs.TrashSidecar

class TrashProjectionStore(
    private val dbHelper: LeanDatabaseHelper,
) {
    private val writableDb: SQLiteDatabase get() = dbHelper.writableDatabase
    private val readableDb: SQLiteDatabase get() = dbHelper.readableDatabase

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
            null, null, null, null, null,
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

    fun clearAll() {
        writableDb.delete(LeanDatabaseHelper.TABLE_TRASH_PROJECTION, null, null)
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
