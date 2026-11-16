package org.leanbitlab.files2.data.model

data class Bookmark(
    val id: Long = 0,
    val name: String,
    val path: String,
    val isPreseeded: Boolean = false,
    val displayOrder: Int = 0,
)

data class TabItem(
    val id: Long = 0,
    val tabIndex: Int,
    val path: String,
    val displayName: String,
    val createdAt: Long = System.currentTimeMillis(),
)

data class DirPrefs(
    val path: String,
    val sortField: Int,
    val sortDesc: Boolean,
    val dirsFirst: Boolean,
    val showHidden: Boolean,
)

data class TrashProjectionEntry(
    val id: Long,
    val origPath: String,
    val deletedAt: Long,
    val size: Long,
    val stDev: Long,
    val mode: Int,
    val status: Int = 0,
)

data class StorageVolume(
    val id: String,
    val name: String,
    val path: String,
    val isAvailable: Boolean = true,
)

data class SafRootEntry(
    val id: Long = 0,
    val treeUri: String,
    val displayName: String,
    val grantedAt: Long = System.currentTimeMillis(),
)

enum class JobOpType(val code: Int) {
    COPY(0),
    MOVE(1);
    companion object {
        fun fromCode(code: Int): JobOpType = if (code == 1) MOVE else COPY
    }
}

enum class JobStatus(val code: Int) {
    QUEUED(0),
    RUNNING(1),
    PAUSED(2),
    COMPLETED(3),
    FAILED(4),
    CANCELLED(5);
    companion object {
        fun fromCode(code: Int): JobStatus = entries.firstOrNull { it.code == code } ?: QUEUED
    }
}

enum class ItemStatus(val code: Int) {
    QUEUED(0),
    RUNNING(1),
    COMPLETED(2),
    FAILED(3),
    SKIPPED(4),
    PAUSED(5);
    companion object {
        fun fromCode(code: Int): ItemStatus = entries.firstOrNull { it.code == code } ?: QUEUED
    }
}

data class TransferJob(
    val id: Long = 0,
    val opType: JobOpType,
    val status: JobStatus,
    val totalBytes: Long = 0,
    val transferredBytes: Long = 0,
    val totalItems: Int = 0,
    val completedItems: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

data class TransferItem(
    val id: Long = 0,
    val jobId: Long,
    val srcPath: String,
    val dstPath: String,
    val size: Long = 0,
    val status: ItemStatus = ItemStatus.QUEUED,
    val errorCode: Int = 0,
    val displayOrder: Int = 0,
)
