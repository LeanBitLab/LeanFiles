package org.leanbitlab.files2.data.repo

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.TabItem

class TabStore(
    private val dbHelper: LeanDatabaseHelper,
) {
    private val writableDb: SQLiteDatabase get() = dbHelper.writableDatabase
    private val readableDb: SQLiteDatabase get() = dbHelper.readableDatabase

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
}
