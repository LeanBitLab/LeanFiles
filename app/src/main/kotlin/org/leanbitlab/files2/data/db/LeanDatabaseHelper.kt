package org.leanbitlab.files2.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class LeanDatabaseHelper @JvmOverloads constructor(
    context: Context,
    name: String = DATABASE_NAME,
) : SQLiteOpenHelper(context, name, null, DATABASE_VERSION) {

    companion object {
        const val DATABASE_NAME = "leanfiles2_meta.db"
        const val DATABASE_VERSION = 2

        const val TABLE_BOOKMARKS = "bookmarks"
        const val TABLE_TABS = "tabs"
        const val TABLE_DIR_PREFS = "dir_prefs"
        const val TABLE_TRASH_PROJECTION = "trash_projection"
        const val TABLE_SAF_ROOTS = "saf_roots"

        private const val SQL_CREATE_SAF_ROOTS = """
            CREATE TABLE IF NOT EXISTS saf_roots (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                tree_uri TEXT NOT NULL UNIQUE,
                display_name TEXT NOT NULL,
                granted_at INTEGER NOT NULL
            )
        """

        private const val SQL_CREATE_BOOKMARKS = """
            CREATE TABLE IF NOT EXISTS bookmarks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                path TEXT NOT NULL UNIQUE,
                is_preseeded INTEGER NOT NULL DEFAULT 0,
                display_order INTEGER NOT NULL DEFAULT 0
            )
        """

        private const val SQL_CREATE_TABS = """
            CREATE TABLE IF NOT EXISTS tabs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                tab_index INTEGER NOT NULL UNIQUE,
                path TEXT NOT NULL,
                display_name TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
        """

        private const val SQL_CREATE_DIR_PREFS = """
            CREATE TABLE IF NOT EXISTS dir_prefs (
                path TEXT PRIMARY KEY,
                sort_field INTEGER NOT NULL,
                sort_desc INTEGER NOT NULL,
                dirs_first INTEGER NOT NULL,
                show_hidden INTEGER NOT NULL
            )
        """

        private const val SQL_CREATE_TRASH_PROJECTION = """
            CREATE TABLE IF NOT EXISTS trash_projection (
                id INTEGER PRIMARY KEY,
                orig_path TEXT NOT NULL,
                deleted_at INTEGER NOT NULL,
                size INTEGER NOT NULL,
                st_dev INTEGER NOT NULL,
                mode INTEGER NOT NULL,
                status INTEGER NOT NULL DEFAULT 0
            )
        """

        private const val SQL_INDEX_TRASH_DELETED_AT = """
            CREATE INDEX IF NOT EXISTS idx_trash_deleted_at 
            ON trash_projection(deleted_at DESC)
        """
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(SQL_CREATE_BOOKMARKS)
        db.execSQL(SQL_CREATE_TABS)
        db.execSQL(SQL_CREATE_DIR_PREFS)
        db.execSQL(SQL_CREATE_TRASH_PROJECTION)
        db.execSQL(SQL_INDEX_TRASH_DELETED_AT)
        db.execSQL(SQL_CREATE_SAF_ROOTS)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(SQL_CREATE_SAF_ROOTS)
        }
    }
}
