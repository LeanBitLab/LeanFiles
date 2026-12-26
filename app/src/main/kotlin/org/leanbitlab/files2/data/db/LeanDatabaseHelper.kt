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
        const val DATABASE_VERSION = 5

        const val TABLE_BOOKMARKS = "bookmarks"
        const val TABLE_TABS = "tabs"
        const val TABLE_DIR_PREFS = "dir_prefs"
        const val TABLE_TRASH_PROJECTION = "trash_projection"
        const val TABLE_SAF_ROOTS = "saf_roots"
        const val TABLE_JOBS = "jobs"
        const val TABLE_JOB_ITEMS = "job_items"
        const val TABLE_FILE_HASHES = "file_hashes"

        private const val SQL_CREATE_FILE_HASHES = """
            CREATE TABLE IF NOT EXISTS file_hashes (
                path TEXT PRIMARY KEY,
                mtime INTEGER NOT NULL,
                size INTEGER NOT NULL,
                blake3_hex TEXT NOT NULL,
                computed_at INTEGER NOT NULL
            )
        """

        private const val SQL_CREATE_JOBS = """
            CREATE TABLE IF NOT EXISTS jobs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                op_type INTEGER NOT NULL,
                status INTEGER NOT NULL,
                total_bytes INTEGER NOT NULL DEFAULT 0,
                transferred_bytes INTEGER NOT NULL DEFAULT 0,
                total_items INTEGER NOT NULL DEFAULT 0,
                completed_items INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
        """

        private const val SQL_CREATE_JOB_ITEMS = """
            CREATE TABLE IF NOT EXISTS job_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                job_id INTEGER NOT NULL,
                src_path TEXT NOT NULL,
                dst_path TEXT NOT NULL,
                size INTEGER NOT NULL DEFAULT 0,
                status INTEGER NOT NULL DEFAULT 0,
                error_code INTEGER NOT NULL DEFAULT 0,
                display_order INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(job_id) REFERENCES jobs(id) ON DELETE CASCADE
            )
        """

        private const val SQL_INDEX_JOB_ITEMS_JOB_ID = """
            CREATE INDEX IF NOT EXISTS idx_job_items_job_id
            ON job_items(job_id, display_order ASC)
        """

        /** Finds the next pending item of a job without reading the finished ones. */
        private const val SQL_INDEX_JOB_ITEMS_STATUS = """
            CREATE INDEX IF NOT EXISTS idx_job_items_status
            ON job_items(job_id, status, display_order ASC)
        """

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
        db.execSQL(SQL_CREATE_JOBS)
        db.execSQL(SQL_CREATE_JOB_ITEMS)
        db.execSQL(SQL_INDEX_JOB_ITEMS_JOB_ID)
        db.execSQL(SQL_INDEX_JOB_ITEMS_STATUS)
        db.execSQL(SQL_CREATE_FILE_HASHES)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(SQL_CREATE_SAF_ROOTS)
        }
        if (oldVersion < 3) {
            db.execSQL(SQL_CREATE_JOBS)
            db.execSQL(SQL_CREATE_JOB_ITEMS)
            db.execSQL(SQL_INDEX_JOB_ITEMS_JOB_ID)
        }
        if (oldVersion < 4) {
            db.execSQL(SQL_CREATE_FILE_HASHES)
        }
        if (oldVersion < 5) {
            db.execSQL(SQL_INDEX_JOB_ITEMS_STATUS)
        }
    }
}
