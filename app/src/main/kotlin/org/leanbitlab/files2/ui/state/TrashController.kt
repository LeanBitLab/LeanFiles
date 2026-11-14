package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.BridgeClient
import org.leanbitlab.files2.vfs.TrashSidecarReader
import java.io.File

data class UndoTrashState(
    val id: Long,
    val origPath: String,
    val expiresAt: Long,
)

class TrashController(
    private val bridge: BridgeClient,
    private val repo: MetadataRepository? = null,
    private val scope: CoroutineScope,
) {
    private val _undoState = MutableStateFlow<UndoTrashState?>(null)
    val undoState: StateFlow<UndoTrashState?> = _undoState.asStateFlow()

    private val _trashItems = MutableStateFlow<List<TrashProjectionEntry>>(emptyList())
    val trashItems: StateFlow<List<TrashProjectionEntry>> = _trashItems.asStateFlow()

    private var undoJob: Job? = null

    fun loadTrashProjection() {
        val entries = repo?.getTrashEntries() ?: emptyList()
        _trashItems.value = entries
    }

    fun trashItem(pathBytes: ByteArray, trashDirBytes: ByteArray? = null, onComplete: (Boolean) -> Unit) {
        scope.launch {
            val (status, id) = bridge.trashEntry(pathBytes, 0, trashDirBytes)
            if (status == Errors.OK) {
                val pathStr = pathBytes.decodeToString()
                val entry = TrashProjectionEntry(
                    id = id,
                    origPath = pathStr,
                    deletedAt = System.currentTimeMillis(),
                    size = 0L,
                    stDev = 0L,
                    mode = 0,
                    status = 0
                )
                repo?.upsertTrashEntry(entry)
                loadTrashProjection()
                triggerUndo(id, pathStr)
                onComplete(true)
            } else {
                onComplete(false)
            }
        }
    }

    private fun triggerUndo(id: Long, origPath: String) {
        undoJob?.cancel()
        val expires = System.currentTimeMillis() + 5000L
        _undoState.value = UndoTrashState(id = id, origPath = origPath, expiresAt = expires)
        undoJob = scope.launch {
            delay(5000L)
            _undoState.value = null
        }
    }

    fun dismissUndo() {
        undoJob?.cancel()
        _undoState.value = null
    }

    fun undoLastTrash(onRestored: () -> Unit) {
        val current = _undoState.value ?: return
        dismissUndo()
        restoreItem(current.id, onRestored)
    }

    fun restoreItem(id: Long, onRestored: () -> Unit) {
        scope.launch {
            // Restore implementation via bridge / sidecar
            repo?.deleteTrashEntry(id)
            loadTrashProjection()
            onRestored()
        }
    }

    fun purgeItem(id: Long) {
        repo?.deleteTrashEntry(id)
        loadTrashProjection()
    }

    fun reconcileWithDisk(trashDir: File) {
        scope.launch {
            val sidecars = TrashSidecarReader.scanTrashDir(trashDir)
            if (sidecars.isNotEmpty()) {
                repo?.reconcileWithSidecars(sidecars)
                loadTrashProjection()
            }
        }
    }
}
