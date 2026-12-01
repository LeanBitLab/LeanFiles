package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.FileBridge
import org.leanbitlab.files2.vfs.TrashSidecarReader
import java.io.File

data class UndoTrashState(
    val id: Long,
    val origPath: String,
    val expiresAt: Long,
)

enum class ConflictResolution {
    REPLACE,
    KEEP_BOTH,
    CANCEL,
}

class TrashController(
    private val bridge: FileBridge,
    private val repo: MetadataRepository? = null,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
) {
    private val _undoState = MutableStateFlow<UndoTrashState?>(null)
    val undoState: StateFlow<UndoTrashState?> = _undoState.asStateFlow()

    private val _trashItems = MutableStateFlow<List<TrashProjectionEntry>>(emptyList())
    val trashItems: StateFlow<List<TrashProjectionEntry>> = _trashItems.asStateFlow()

    private var undoJob: Job? = null

    /** A property, not a parameter: the R8 keep rule pins the restoreItem signature. */
    var onRestoreFailed: () -> Unit = {}

    fun loadTrashProjection() {
        val entries = repo?.getTrashEntries() ?: emptyList()
        _trashItems.value = entries
    }

    fun trashItem(pathBytes: ByteArray, trashDirBytes: ByteArray? = null, onComplete: (Boolean) -> Unit) {
        scope.launch { onComplete(moveToTrash(pathBytes, trashDirBytes) == Errors.OK) }
    }

    /** Returns the native status. The source is untouched unless it is [Errors.OK]. */
    suspend fun moveToTrash(pathBytes: ByteArray, trashDirBytes: ByteArray? = null): Int {
        val (status, id) = bridge.trashEntry(pathBytes, 0, trashDirBytes)
        if (status == Errors.OK) {
            val pathStr = pathBytes.decodeToString()
            record(id, pathStr)
            loadTrashProjection()
            triggerUndo(id, pathStr)
        }
        return status
    }

    private fun record(id: Long, origPath: String) {
        repo?.upsertTrashEntry(
            TrashProjectionEntry(
                id = id,
                origPath = origPath,
                deletedAt = System.currentTimeMillis(),
                size = 0L,
                stDev = 0L,
                mode = 0,
                status = 0
            )
        )
    }

    fun triggerUndo(id: Long, origPath: String) {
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

    fun undoLastTrash(
        trashDir: File,
        onConflict: (String, (ConflictResolution) -> Unit) -> Unit = { _, _ -> },
        onRestored: () -> Unit,
    ) {
        val current = _undoState.value ?: return
        dismissUndo()
        restoreItem(
            id = current.id,
            trashDir = trashDir,
            onConflict = onConflict,
            onRestored = onRestored
        )
    }

    fun restoreItem(
        id: Long,
        trashDir: File,
        targetPathOverride: String? = null,
        onConflict: (String, (ConflictResolution) -> Unit) -> Unit = { _, _ -> },
        onRestored: () -> Unit,
    ) {
        fun finish(restored: Boolean) {
            loadTrashProjection()
            if (restored) onRestored() else onRestoreFailed()
        }
        scope.launch {
            val payload = TrashFileOps.payload(trashDir, id)
            val target = withContext(ioDispatcher) {
                val sidecar = TrashFileOps.sidecar(trashDir, id)
                val path = targetPathOverride ?: if (sidecar.exists()) {
                    TrashSidecarReader.parseSidecar(sidecar.readBytes())?.origPath
                } else null
                path?.takeIf { TrashFileOps.present(payload) }?.let { File(it) }
            }
            if (target == null) {
                withContext(mainDispatcher) { finish(false) }
                return@launch
            }
            if (!withContext(ioDispatcher) { TrashFileOps.present(target) }) {
                val ok = withContext(ioDispatcher) { restorePayload(id, trashDir, target) }
                withContext(mainDispatcher) { finish(ok) }
                return@launch
            }
            withContext(mainDispatcher) {
                onConflict(target.path) { resolution ->
                    scope.launch {
                        val ok = withContext(ioDispatcher) {
                            when (resolution) {
                                ConflictResolution.REPLACE -> replaceAndRestore(id, trashDir, target)
                                ConflictResolution.KEEP_BOTH -> restorePayload(id, trashDir, uniquePath(target))
                                ConflictResolution.CANCEL -> null
                            }
                        }
                        if (ok != null) withContext(mainDispatcher) { finish(ok) }
                    }
                }
            }
        }
    }

    /** Drops the sidecar and row only after the payload has moved. */
    private fun restorePayload(id: Long, trashDir: File, target: File): Boolean {
        if (!TrashFileOps.move(TrashFileOps.payload(trashDir, id), target)) return false
        TrashFileOps.sidecar(trashDir, id).delete()
        repo?.deleteTrashEntry(id)
        return true
    }

    /** The existing target goes to trash first, and comes back if the restore fails. */
    private suspend fun replaceAndRestore(id: Long, trashDir: File, target: File): Boolean {
        val (status, oldId) = bridge.trashEntry(
            target.absolutePath.encodeToByteArray(), 0, trashDir.absolutePath.encodeToByteArray(),
        )
        if (status != Errors.OK) return false
        record(oldId, target.absolutePath)
        if (restorePayload(id, trashDir, target)) return true
        restorePayload(oldId, trashDir, target)
        return false
    }

    fun purgeItem(id: Long, trashDir: File, onPurged: () -> Unit = {}) {
        scope.launch {
            withContext(ioDispatcher) {
                if (TrashFileOps.deleteTree(TrashFileOps.payload(trashDir, id))) {
                    TrashFileOps.sidecar(trashDir, id).delete()
                    repo?.deleteTrashEntry(id)
                }
            }
            loadTrashProjection()
            onPurged()
        }
    }

    fun emptyTrash(trashDir: File, onEmptied: () -> Unit = {}) {
        scope.launch {
            withContext(ioDispatcher) { emptyFiles(trashDir) }
            loadTrashProjection()
            onEmptied()
        }
    }

    private fun emptyFiles(trashDir: File) {
        val files = trashDir.listFiles() ?: return
        val (payloads, others) = files.partition { it.name.endsWith(".payload") }
        val stuck = payloads.filterNot { TrashFileOps.deleteTree(it) }.map { it.nameWithoutExtension }.toSet()
        others.filter { it.name != ".nomedia" && it.nameWithoutExtension !in stuck }
            .forEach { TrashFileOps.deleteTree(it) }
        repo?.getTrashEntries()
            ?.filter { "%016x".format(it.id) !in stuck }
            ?.forEach { repo.deleteTrashEntry(it.id) }
    }

    fun reconcileWithDisk(trashDir: File) {
        scope.launch {
            withContext(ioDispatcher) {
                val sidecars = TrashSidecarReader.scanTrashDir(trashDir)
                repo?.reconcileWithSidecars(sidecars)
            }
            loadTrashProjection()
        }
    }

    private fun uniquePath(file: File): File {
        val parent = file.parentFile ?: File("/")
        val name = file.name
        val dot = name.lastIndexOf('.')
        val (base, ext) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        var count = 1
        var candidate: File
        do {
            candidate = File(parent, "$base ($count)$ext")
            count++
        } while (TrashFileOps.present(candidate))
        return candidate
    }
}
