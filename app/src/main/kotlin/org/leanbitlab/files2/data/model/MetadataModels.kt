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
