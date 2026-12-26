package org.leanbitlab.files2.data.repo

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.ItemStatus
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.data.model.JobStatus
import org.leanbitlab.files2.data.model.TransferItem
import org.leanbitlab.files2.data.model.TransferJob

class TransferStore(
    private val dbHelper: LeanDatabaseHelper,
) {
    private val writableDb: SQLiteDatabase get() = dbHelper.writableDatabase
    private val readableDb: SQLiteDatabase get() = dbHelper.readableDatabase

    fun createJob(
        opType: JobOpType,
        items: List<Pair<String, String>>,
        itemSizes: List<Long>,
    ): TransferJob {
        val now = System.currentTimeMillis()
        val totalBytes = itemSizes.sum()
        writableDb.beginTransaction()
        try {
            val jobValues = ContentValues().apply {
                put("op_type", opType.code)
                put("status", JobStatus.QUEUED.code)
                put("total_bytes", totalBytes)
                put("transferred_bytes", 0L)
                put("total_items", items.size)
                put("completed_items", 0)
                put("created_at", now)
                put("updated_at", now)
            }
            val jobId = writableDb.insertOrThrow(LeanDatabaseHelper.TABLE_JOBS, null, jobValues)
            for (idx in items.indices) {
                val (src, dst) = items[idx]
                val size = if (idx < itemSizes.size) itemSizes[idx] else 0L
                val itemValues = ContentValues().apply {
                    put("job_id", jobId)
                    put("src_path", src)
                    put("dst_path", dst)
                    put("size", size)
                    put("status", ItemStatus.QUEUED.code)
                    put("error_code", 0)
                    put("display_order", idx)
                }
                writableDb.insertOrThrow(LeanDatabaseHelper.TABLE_JOB_ITEMS, null, itemValues)
            }
            writableDb.setTransactionSuccessful()
            return TransferJob(
                id = jobId,
                opType = opType,
                status = JobStatus.QUEUED,
                totalBytes = totalBytes,
                transferredBytes = 0L,
                totalItems = items.size,
                completedItems = 0,
                createdAt = now,
                updatedAt = now,
            )
        } finally {
            writableDb.endTransaction()
        }
    }

    fun getNextPendingItem(): TransferItem? {
        val sql = """
            SELECT i.* FROM ${LeanDatabaseHelper.TABLE_JOB_ITEMS} i
            JOIN ${LeanDatabaseHelper.TABLE_JOBS} j ON i.job_id = j.id
            WHERE j.status IN (${JobStatus.QUEUED.code}, ${JobStatus.RUNNING.code})
              AND i.status = ${ItemStatus.QUEUED.code}
            ORDER BY j.id ASC, i.display_order ASC
            LIMIT 1
        """
        return readableDb.rawQuery(sql, null).use { it.toItems().firstOrNull() }
    }

    fun updateItemStatus(itemId: Long, status: ItemStatus, errorCode: Int = 0) {
        val values = ContentValues().apply {
            put("status", status.code)
            put("error_code", errorCode)
        }
        writableDb.update(LeanDatabaseHelper.TABLE_JOB_ITEMS, values, "id = ?", arrayOf(itemId.toString()))
    }

    fun updateJobProgress(jobId: Long, transferredBytes: Long, completedItems: Int, status: JobStatus? = null) {
        val values = ContentValues().apply {
            put("transferred_bytes", transferredBytes)
            put("completed_items", completedItems)
            put("updated_at", System.currentTimeMillis())
            if (status != null) put("status", status.code)
        }
        writableDb.update(LeanDatabaseHelper.TABLE_JOBS, values, "id = ? AND status != ${JobStatus.CANCELLED.code}", arrayOf(jobId.toString()))
    }

    /** A late write from the running queue does not bring a cancelled job back. */
    fun setJobStatus(jobId: Long, status: JobStatus) {
        val values = ContentValues().apply {
            put("status", status.code)
            put("updated_at", System.currentTimeMillis())
        }
        writableDb.update(LeanDatabaseHelper.TABLE_JOBS, values, "id = ? AND status != ${JobStatus.CANCELLED.code}", arrayOf(jobId.toString()))
    }

    fun getJobItems(jobId: Long): List<TransferItem> {
        return readableDb.query(
            LeanDatabaseHelper.TABLE_JOB_ITEMS,
            null,
            "job_id = ?",
            arrayOf(jobId.toString()),
            null, null,
            "display_order ASC",
        ).use { it.toItems() }
    }

    private fun Cursor.toItems(): List<TransferItem> {
        val list = ArrayList<TransferItem>()
        val idIdx = getColumnIndexOrThrow("id")
        val jobIdx = getColumnIndexOrThrow("job_id")
        val srcIdx = getColumnIndexOrThrow("src_path")
        val dstIdx = getColumnIndexOrThrow("dst_path")
        val sizeIdx = getColumnIndexOrThrow("size")
        val stIdx = getColumnIndexOrThrow("status")
        val errIdx = getColumnIndexOrThrow("error_code")
        val ordIdx = getColumnIndexOrThrow("display_order")
        while (moveToNext()) {
            list += TransferItem(
                id = getLong(idIdx),
                jobId = getLong(jobIdx),
                srcPath = getString(srcIdx),
                dstPath = getString(dstIdx),
                size = getLong(sizeIdx),
                status = ItemStatus.fromCode(getInt(stIdx)),
                errorCode = getInt(errIdx),
                displayOrder = getInt(ordIdx),
            )
        }
        return list
    }

    fun getActiveJobs(): List<TransferJob> {
        val list = ArrayList<TransferJob>()
        val cursor = readableDb.query(
            LeanDatabaseHelper.TABLE_JOBS,
            null,
            "status IN (${JobStatus.QUEUED.code}, ${JobStatus.RUNNING.code}, ${JobStatus.PAUSED.code})",
            null, null, null,
            "id ASC",
        )
        cursor.use {
            val idIdx = it.getColumnIndexOrThrow("id")
            val opIdx = it.getColumnIndexOrThrow("op_type")
            val stIdx = it.getColumnIndexOrThrow("status")
            val totBIdx = it.getColumnIndexOrThrow("total_bytes")
            val trBIdx = it.getColumnIndexOrThrow("transferred_bytes")
            val totIIdx = it.getColumnIndexOrThrow("total_items")
            val compIIdx = it.getColumnIndexOrThrow("completed_items")
            val crIdx = it.getColumnIndexOrThrow("created_at")
            val upIdx = it.getColumnIndexOrThrow("updated_at")
            while (it.moveToNext()) {
                list.add(
                    TransferJob(
                        id = it.getLong(idIdx),
                        opType = JobOpType.fromCode(it.getInt(opIdx)),
                        status = JobStatus.fromCode(it.getInt(stIdx)),
                        totalBytes = it.getLong(totBIdx),
                        transferredBytes = it.getLong(trBIdx),
                        totalItems = it.getInt(totIIdx),
                        completedItems = it.getInt(compIIdx),
                        createdAt = it.getLong(crIdx),
                        updatedAt = it.getLong(upIdx),
                    )
                )
            }
        }
        return list
    }

    /**
     * Replaces a folder item with the rows it expands to, in one transaction, so a restart sees either
     * the folder or all of its rows. Job totals count only [counted] of them.
     */
    fun expandItem(item: TransferItem, rows: List<NewTransferItem>, counted: Int) {
        writableDb.beginTransaction()
        try {
            writableDb.execSQL(
                "UPDATE ${LeanDatabaseHelper.TABLE_JOB_ITEMS} SET display_order = display_order + ? " +
                    "WHERE job_id = ? AND display_order > ?",
                arrayOf<Any>(rows.size - 1, item.jobId, item.displayOrder),
            )
            writableDb.delete(LeanDatabaseHelper.TABLE_JOB_ITEMS, "id = ?", arrayOf(item.id.toString()))
            rows.forEachIndexed { index, row ->
                val values = ContentValues().apply {
                    put("job_id", item.jobId)
                    put("src_path", row.srcPath)
                    put("dst_path", row.dstPath)
                    put("size", row.size)
                    put("status", row.status.code)
                    put("error_code", row.errorCode)
                    put("display_order", item.displayOrder + index)
                }
                writableDb.insertOrThrow(LeanDatabaseHelper.TABLE_JOB_ITEMS, null, values)
            }
            writableDb.execSQL(
                "UPDATE ${LeanDatabaseHelper.TABLE_JOBS} SET total_bytes = MAX(total_bytes - ?, 0) + ?, " +
                    "total_items = total_items - 1 + ? WHERE id = ?",
                arrayOf<Any>(item.size, rows.sumOf { it.size }, counted, item.jobId),
            )
            writableDb.setTransactionSuccessful()
        } finally {
            writableDb.endTransaction()
        }
    }

    /** Queues an item again, with its job and the job's folder cleanups, which come after it. */
    fun requeue(itemId: Long) {
        val job = "(SELECT job_id FROM ${LeanDatabaseHelper.TABLE_JOB_ITEMS} WHERE id = $itemId)"
        writableDb.execSQL(
            "UPDATE ${LeanDatabaseHelper.TABLE_JOB_ITEMS} SET status = ${ItemStatus.QUEUED.code}, error_code = 0 " +
                "WHERE id = $itemId OR (job_id = $job AND src_path LIKE 'tree-rmdir:%')",
        )
        writableDb.execSQL(
            "UPDATE ${LeanDatabaseHelper.TABLE_JOBS} SET status = ${JobStatus.QUEUED.code} WHERE id = $job",
        )
    }

    /** Counted items (folder cleanups are not) with a display order above [after], up to [upTo]. */
    fun countItems(jobId: Long, after: Int, upTo: Int): Int = countOf(
        "SELECT COUNT(*) FROM ${LeanDatabaseHelper.TABLE_JOB_ITEMS} WHERE job_id = $jobId " +
            "AND display_order > $after AND display_order <= $upTo AND src_path NOT LIKE 'tree-rmdir:%'",
    )

    fun hasUnfinished(jobId: Long): Boolean = countOf(
        "SELECT 1 FROM ${LeanDatabaseHelper.TABLE_JOB_ITEMS} WHERE job_id = $jobId " +
            "AND status IN (${ItemStatus.QUEUED.code}, ${ItemStatus.RUNNING.code}) LIMIT 1",
    ) > 0

    fun countFailed(jobId: Long): Int = countOf(
        "SELECT COUNT(*) FROM ${LeanDatabaseHelper.TABLE_JOB_ITEMS} WHERE job_id = $jobId AND status = ${ItemStatus.FAILED.code} AND src_path NOT LIKE 'tree-rmdir:%'",
    )

    /** Error code of the last failed item, or 0. */
    fun lastError(jobId: Long): Int = countOf(
        "SELECT error_code FROM ${LeanDatabaseHelper.TABLE_JOB_ITEMS} WHERE job_id = $jobId " +
            "AND status = ${ItemStatus.FAILED.code} ORDER BY display_order DESC LIMIT 1",
    )

    private fun countOf(sql: String): Int =
        readableDb.rawQuery(sql, null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun cancelledJobIds(): List<Long> = readableDb.rawQuery(
        "SELECT id FROM ${LeanDatabaseHelper.TABLE_JOBS} WHERE status = ${JobStatus.CANCELLED.code}", null,
    ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }

    /** Items of a stopped job that may have left a part file: the failed ones and the one that was next or running. */
    fun itemsWithPart(jobId: Long): List<TransferItem> {
        val items = getJobItems(jobId)
        val next = items.firstOrNull { it.status == ItemStatus.QUEUED || it.status == ItemStatus.RUNNING }
        return items.filter { it.status == ItemStatus.FAILED } + listOfNotNull(next)
    }

    /** Its items go with it (foreign key). */
    fun deleteJob(jobId: Long) {
        writableDb.delete(LeanDatabaseHelper.TABLE_JOBS, "id = ?", arrayOf(jobId.toString()))
    }

    /** A job created from [startedAt] on was added after this start, so it is not an interrupted one. */
    fun recoverInterruptedJobs(startedAt: Long = Long.MAX_VALUE) {
        // Nothing shows finished jobs, so they are only kept until the next start.
        writableDb.delete(LeanDatabaseHelper.TABLE_JOBS, "status = ?", arrayOf(JobStatus.COMPLETED.code.toString()))
        // Pause interrupted jobs so they can be resumed. A job left with only failed items has nothing to
        // resume: it stays as it is, for a retry.
        val jobValues = ContentValues().apply {
            put("status", JobStatus.PAUSED.code)
            put("updated_at", System.currentTimeMillis())
        }
        writableDb.update(
            LeanDatabaseHelper.TABLE_JOBS,
            jobValues,
            "(status = ? OR (status = ${JobStatus.QUEUED.code} AND created_at < ?)) AND id IN (SELECT job_id FROM ${LeanDatabaseHelper.TABLE_JOB_ITEMS} " +
                "WHERE status IN (${ItemStatus.QUEUED.code}, ${ItemStatus.RUNNING.code}))",
            arrayOf(JobStatus.RUNNING.code.toString(), startedAt.toString()),
        )
        // Reset any running item to queued
        val itemValues = ContentValues().apply {
            put("status", ItemStatus.QUEUED.code)
        }
        writableDb.update(
            LeanDatabaseHelper.TABLE_JOB_ITEMS,
            itemValues,
            "status = ?",
            arrayOf(ItemStatus.RUNNING.code.toString()),
        )
    }
}
