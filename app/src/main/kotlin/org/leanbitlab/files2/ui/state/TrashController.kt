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
import org.leanbitlab.files2.host.BridgeClient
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
    private val bridge: BridgeClient,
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
        scope.launch {
            withContext(ioDispatcher) {
                val hexId = "%016x".format(id)
                val payload = File(trashDir, "$hexId.payload")
                val sidecar = File(trashDir, "$hexId.lftrash")
                if (!payload.exists()) {
                    repo?.deleteTrashEntry(id)
                    withContext(mainDispatcher) {
                        loadTrashProjection()
                        onRestored()
                    }
                    return@withContext
                }

                val origPath = if (sidecar.exists()) {
                    TrashSidecarReader.parseSidecar(sidecar.readBytes())?.origPath
                } else null
                val targetPathStr = targetPathOverride ?: origPath ?: return@withContext
                val targetFile = File(targetPathStr)

                if (targetFile.exists()) {
                    withContext(mainDispatcher) {
                        onConflict(targetPathStr) { resolution ->
                            scope.launch(ioDispatcher) {
                                when (resolution) {
                                    ConflictResolution.REPLACE -> {
                                        targetFile.delete()
                                        payload.renameTo(targetFile)
                                        sidecar.delete()
                                        repo?.deleteTrashEntry(id)
                                        withContext(mainDispatcher) {
                                            loadTrashProjection()
                                            onRestored()
                                        }
                                    }
                                    ConflictResolution.KEEP_BOTH -> {
                                        val uniqueFile = uniquePath(targetFile)
                                        payload.renameTo(uniqueFile)
                                        sidecar.delete()
                                        repo?.deleteTrashEntry(id)
                                        withContext(mainDispatcher) {
                                            loadTrashProjection()
                                            onRestored()
                                        }
                                    }
                                    ConflictResolution.CANCEL -> {}
                                }
                            }
                        }
                    }
                } else {
                    targetFile.parentFile?.mkdirs()
                    payload.renameTo(targetFile)
                    sidecar.delete()
                    repo?.deleteTrashEntry(id)
                    withContext(mainDispatcher) {
                        loadTrashProjection()
                        onRestored()
                    }
                }
            }
        }
    }

    fun purgeItem(id: Long, trashDir: File, onPurged: () -> Unit = {}) {
        scope.launch {
            withContext(ioDispatcher) {
                val hexId = "%016x".format(id)
                File(trashDir, "$hexId.payload").delete()
                File(trashDir, "$hexId.lftrash").delete()
                repo?.deleteTrashEntry(id)
            }
            loadTrashProjection()
            onPurged()
        }
    }

    fun emptyTrash(trashDir: File, onEmptied: () -> Unit = {}) {
        scope.launch {
            withContext(ioDispatcher) {
                val files = trashDir.listFiles() ?: emptyArray()
                for (f in files) {
                    if (f.name != ".nomedia") f.delete()
                }
                repo?.clearTrashEntries()
            }
            loadTrashProjection()
            onEmptied()
        }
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
        } while (candidate.exists())
        return candidate
    }
}
