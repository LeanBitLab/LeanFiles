package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.data.model.TransferItem

data class ActiveTransferProgress(
    val jobId: Long = 0,
    val activeItemIndex: Int = 0,
    val totalItems: Int = 0,
    val currentFileName: String = "",
    val transferredBytes: Long = 0,
    val totalBytes: Long = 0,
    val speedBytesPerSec: Long = 0,
    val etaSeconds: Long = -1L,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
)

enum class TransferConflictResolution { REPLACE, KEEP_BOTH, SKIP }

data class ConflictPrompt(
    val item: TransferItem,
    val allowReplace: Boolean = true,
    val onResolve: (TransferConflictResolution, Boolean) -> Unit,
)
