package org.leanbitlab.files2.ui.state

import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import android.content.SharedPreferences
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
    /** Everything the same delete put in the trash, [id] included. */
    val ids: List<Long> = listOf(id),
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

    val retention = MutableStateFlow(TrashRetention.DEFAULT)
    private var prefs: SharedPreferences? = null

    /** Loads the saved retention and, a few seconds later, deletes what has already expired. */
    fun attachPrefs(p: SharedPreferences) {
        prefs = p
        retention.value = TrashRetention.read(p)
        scope.launch { delay(PURGE_DELAY_MS); withContext(ioDispatcher) { allTrashDirs }.forEach { reconcile(it) }; purgeExpired() }
    }

    fun setRetention(choice: TrashRetention) {
        retention.value = choice
        prefs?.edit()?.putString(TrashRetention.PREF_KEY, choice.name)?.apply()
        scope.launch { purgeExpired() }
    }

    /** Deletes entries older than the retention, in every known trash folder. Rows stay when a delete fails. */
    suspend fun purgeExpired(now: Long = System.currentTimeMillis()) {
        val store = repo ?: return
        val cutoff = now - retention.value.millis
        withContext(ioDispatcher) {
            // deletedAt 0 means unknown, not "deleted in 1970".
            val dirs = allTrashDirs
            store.getTrashEntries().filter { it.deletedAt in 1 until cutoff }.forEach {
                if (TrashFolders.purge(dirs, it.id)) store.deleteTrashEntry(it.id)
            }
        }
        loadTrashProjection()
    }

    /** Every trash folder the app writes to. Empty means only the folder passed to each call is known. */
    var knownTrashDirs: List<File> = emptyList()

    /** Looked up on each use: an SD card can come and go while the app runs. */
    var volumeTrashDirs: () -> List<File> = { emptyList() }
    val allTrashDirs: List<File> get() = (knownTrashDirs + volumeTrashDirs()).distinct()
    private fun foldersFor(trashDir: File): List<File> = (allTrashDirs + trashDir).distinct()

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
    suspend fun moveToTrash(pathBytes: ByteArray, trashDirBytes: ByteArray? = null): Int =
        moveAllToTrash(listOf(pathBytes)) { trashDirBytes }.single()

    /** One status per path, in order. Undo then restores all that were moved, and the list reloads once. */
    suspend fun moveAllToTrash(paths: List<ByteArray>, trashDirFor: (ByteArray) -> ByteArray?): List<Int> {
        val moved = ArrayList<Pair<Long, String>>()
        val statuses = paths.map { path ->
            val (status, id) = bridge.trashEntry(path, 0, trashDirFor(path))
            if (status == Errors.OK) {
                val origPath = path.decodeToString()
                withContext(ioDispatcher) { record(id, origPath) }
                moved += id to origPath
            }
            status
        }
        moved.lastOrNull()?.let { (id, origPath) ->
            loadTrashProjection()
            triggerUndo(id, origPath, moved.map { it.first })
        }
        return statuses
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

    fun triggerUndo(id: Long, origPath: String, ids: List<Long> = listOf(id)) {
        undoJob?.cancel()
        val expires = System.currentTimeMillis() + 5000L
        _undoState.value = UndoTrashState(id = id, origPath = origPath, expiresAt = expires, ids = ids)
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
        restoreItems(current.ids, trashDir, onConflict, onRestored)
    }

    fun restoreItem(
        id: Long,
        trashDir: File,
        targetPathOverride: String? = null,
        onConflict: (String, (ConflictResolution) -> Unit) -> Unit = { _, _ -> },
        onRestored: () -> Unit,
    ) {
        scope.launch {
            val ok = restoreOne(id, trashDir, targetPathOverride, onConflict) ?: return@launch
            withContext(mainDispatcher) {
                loadTrashProjection()
                if (ok) onRestored() else onRestoreFailed()
            }
        }
    }

    /** One at a time, so every name clash gets its own prompt. */
    fun restoreItems(
        ids: List<Long>,
        trashDir: File,
        onConflict: (String, (ConflictResolution) -> Unit) -> Unit,
        onRestored: () -> Unit,
    ) {
        scope.launch {
            val results = ids.map { restoreOne(it, trashDir, null, onConflict) }
            withContext(mainDispatcher) {
                loadTrashProjection()
                if (results.any { it == true }) onRestored()
                if (results.any { it == false }) onRestoreFailed()
            }
        }
    }

    /** True when restored, false when it failed, null when the user skipped it. */
    private suspend fun restoreOne(
        id: Long,
        trashDir: File,
        targetPathOverride: String?,
        onConflict: (String, (ConflictResolution) -> Unit) -> Unit,
    ): Boolean? {
        val dir = withContext(ioDispatcher) { TrashFolders.holding(foldersFor(trashDir), id, trashDir) }
        val payload = TrashFileOps.payload(dir, id)
        val target = withContext(ioDispatcher) {
            val sidecar = TrashFileOps.sidecar(dir, id)
            val path = targetPathOverride ?: if (sidecar.exists()) {
                TrashSidecarReader.parseSidecar(sidecar.readBytes())?.origPath
            } else null
            path?.takeIf { TrashFileOps.present(payload) }?.let { File(it) }
        } ?: return false
        if (!withContext(ioDispatcher) { TrashFileOps.present(target) }) {
            return withContext(ioDispatcher) { restorePayload(id, dir, target) }
        }
        val resolution = withContext(mainDispatcher) {
            suspendCancellableCoroutine { cont -> onConflict(target.path) { if (cont.isActive) cont.resume(it) } }
        }
        return withContext(ioDispatcher) {
            when (resolution) {
                ConflictResolution.REPLACE -> replaceAndRestore(id, dir, target)
                ConflictResolution.KEEP_BOTH -> restorePayload(id, dir, TrashFileOps.freeName(target))
                ConflictResolution.CANCEL -> null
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
                if (TrashFolders.purge(foldersFor(trashDir), id)) repo?.deleteTrashEntry(id)
            }
            loadTrashProjection()
            onPurged()
        }
    }

    fun emptyTrash(trashDir: File, onEmptied: () -> Unit = {}) {
        scope.launch {
            withContext(ioDispatcher) {
                val canDrop = TrashFolders.empty(foldersFor(trashDir))
                dropRows(canDrop)
            }
            loadTrashProjection()
            onEmptied()
        }
    }

    private fun dropRows(canDrop: (Long) -> Boolean) {
        val store = repo ?: return
        store.getTrashEntries().filter { canDrop(it.id) }.forEach { store.deleteTrashEntry(it.id) }
    }

    fun reconcileWithDisk(trashDir: File) {
        scope.launch { reconcile(trashDir) }
    }

    /** Adds rows found on disk, then drops rows whose files are gone from every known folder. */
    suspend fun reconcile(trashDir: File) {
        withContext(ioDispatcher) {
            repo?.reconcileWithSidecars(TrashSidecarReader.scanTrashDir(trashDir))
            // With no folder list, other folders could hold the files, so nothing is dropped.
            if (knownTrashDirs.isNotEmpty()) {
                val dirs = foldersFor(trashDir)
                dropRows { TrashFolders.isGone(dirs, it) }
            }
        }
        loadTrashProjection()
    }

    private companion object {
        const val PURGE_DELAY_MS = 5_000L
    }
}
