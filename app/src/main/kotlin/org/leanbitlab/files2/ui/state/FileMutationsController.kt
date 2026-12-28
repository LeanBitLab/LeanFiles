package org.leanbitlab.files2.ui.state

import android.content.ContentResolver
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.host.SafMutations
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.leanbitlab.files2.data.repo.RenamePlan
import org.leanbitlab.files2.data.repo.RenameSource
import org.leanbitlab.files2.data.repo.RenameStatus
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.host.FileBridge
import java.io.File

class FileMutationsController(
    private val bridge: FileBridge,
    private val scope: CoroutineScope,
    private val stateFlow: MutableStateFlow<DirUiState>,
    private val appFilesDir: File,
    private val trashController: TrashController,
    private val onReloadPath: () -> Unit,
    private val externalRootDir: File? = null,
    private val onNotice: (String) -> Unit = {},
    private val contentResolver: ContentResolver? = null,
    private val resolveVirtualPath: (Long) -> String? = { null },
) {
    fun showNewFolderDialog() { stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.NewFolder) }

    fun showRenameDialog() {
        val snap = stateFlow.value.snapshot ?: return
        val sel = stateFlow.value.selectedIds
        if (sel.size > 1) {
            val sources = ArrayList<RenameSource>(sel.size)
            val existing = HashSet<String>(snap.count * 2)
            for (r in 0 until snap.count) {
                val name = snap.displayName(r)
                existing += name.lowercase()
                if (sel.contains(snap.id(r))) sources += RenameSource(snap.id(r), name, (snap.entryFlags(r) and EntryFlag.IS_DIR) != 0)
            }
            stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.BatchRename(sources, existing))
            return
        }
        val row = (0 until snap.count).firstOrNull { sel.contains(snap.id(it)) } ?: return
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.Rename(snap.id(row), snap.displayName(row)))
    }

    fun showDeleteDialog() {
        if (stateFlow.value.selectedIds.isNotEmpty()) {
            stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.Delete(stateFlow.value.selectedIds.size))
        }
    }

    fun dismissDialog() { stateFlow.value = stateFlow.value.copy(activeDialog = null) }

    fun createDirectory(childPathBytes: (ByteArray) -> ByteArray, name: String) {
        dismissDialog()
        val path = childPathBytes(name.encodeToByteArray())
        val folder = stateFlow.value.currentPathDisplay
        scope.launch {
            val st = inPicked(folder) { listOf(SafMutations.createFolder(it, folder, name)) }?.single() ?: bridge.mkdir(path).first
            if (st == Errors.OK) onReloadPath() else stateFlow.value = stateFlow.value.copy(errorMessage = "MKDIR FAILED · ${Errors.nameOf(st)}")
        }
    }

    fun renameEntry(childPathBytes: (ByteArray) -> ByteArray, newName: String) {
        val diag = stateFlow.value.activeDialog as? ActiveDialog.Rename ?: return
        dismissDialog()
        val snap = stateFlow.value.snapshot ?: return
        val row = (0 until snap.count).firstOrNull { snap.id(it) == diag.id } ?: return
        val oldBytes = rowBytes(snap, row, childPathBytes) ?: return
        val newBytes = renamedBytes(oldBytes, newName, childPathBytes)
        val oldName = snap.rawNameBytes(row).decodeToString()
        val folder = stateFlow.value.currentPathDisplay
        scope.launch {
            if (clashes(newBytes, oldName, newName, folder.startsWith("saf:"))) {
                stateFlow.value = stateFlow.value.copy(errorMessage = "RENAME FAILED · EXISTS")
                return@launch
            }
            val st = inPicked(folder) { SafMutations.rename(it, folder, listOf(oldName to newName)) }?.single()
                ?: bridge.rename(oldBytes, newBytes, 0).first
            stateFlow.value = stateFlow.value.copy(selectedIds = emptySet())
            if (st == Errors.OK) onReloadPath() else stateFlow.value = stateFlow.value.copy(errorMessage = "RENAME FAILED · ${Errors.nameOf(st)}")
        }
    }

    /** Folders added through the picker have no file path, so Android's documents API does the work. Null anywhere else. */
    private suspend fun inPicked(folder: String, act: (ContentResolver) -> List<Int>): List<Int>? =
        contentResolver?.takeIf { folder.startsWith("saf:") }?.let { withContext(Dispatchers.IO) { act(it) } }

    /** In a Home category the row's name alone is not a path, so it is looked up. */
    private fun rowBytes(snap: DirSnapshot, row: Int, childPathBytes: (ByteArray) -> ByteArray): ByteArray? =
        if (stateFlow.value.isHomeCategory) resolveVirtualPath(snap.id(row))?.encodeToByteArray()
        else childPathBytes(snap.rawNameBytes(row))

    private fun renamedBytes(old: ByteArray, newName: String, childPathBytes: (ByteArray) -> ByteArray): ByteArray =
        if (stateFlow.value.isHomeCategory) "${old.decodeToString().substringBeforeLast('/')}/$newName".encodeToByteArray()
        else childPathBytes(newName.encodeToByteArray())

    /** The native rename overwrites silently and the listing may hide dotfiles, so ask the disk. */
    private suspend fun clashes(newBytes: ByteArray, oldName: String, newName: String, isSaf: Boolean): Boolean =
        !isSaf && newName != oldName && withContext(Dispatchers.IO) {
            val target = File(newBytes.decodeToString())
            // "A.txt" also exists as "a.txt" on case-insensitive storage, so only an exact name in the listing counts.
            if (newName.equals(oldName, ignoreCase = true)) target.parentFile?.list()?.contains(newName) == true
            else TrashFileOps.present(target)
        }

    /**
     * Applies the OK rows of [plan] one by one.
     * Local targets are checked first.
     */
    fun batchRename(childPathBytes: (ByteArray) -> ByteArray, plan: RenamePlan) {
        if (!plan.canApply) return
        dismissDialog()
        val snap = stateFlow.value.snapshot ?: return
        val rowById = (0 until snap.count).associateBy { snap.id(it) }
        val folder = stateFlow.value.currentPathDisplay
        val ops = plan.items.filter { it.status == RenameStatus.OK }.mapNotNull { p ->
            val old = rowById[p.id]?.let { rowBytes(snap, it, childPathBytes) }
            old?.let { Triple(it, renamedBytes(it, p.newName, childPathBytes), p) }
        }
        stateFlow.value = stateFlow.value.copy(selectedIds = emptySet())
        scope.launch {
            var failed = 0
            var lastError = "EXISTS"
            val picked = inPicked(folder) { r -> SafMutations.rename(r, folder, ops.map { it.third.oldName to it.third.newName }) }
            for ((i, op) in ops.withIndex()) {
                val (oldBytes, newBytes, p) = op
                if (clashes(newBytes, p.oldName, p.newName, folder.startsWith("saf:"))) { failed++; lastError = "EXISTS"; continue }
                val st = picked?.get(i) ?: bridge.rename(oldBytes, newBytes, 0).first
                if (st != Errors.OK) { failed++; lastError = Errors.nameOf(st) }
            }
            if (failed > 0) onNotice("RENAME FAILED · $failed OF ${ops.size} · $lastError")
            onReloadPath()
        }
    }

    fun resolveCurrentTrashDir(currentPathDisplay: String): File? {
        // Each Android user has its own number here, 0 for the first one.
        val primary = Regex("^/storage/emulated/\\d+(?=/|$)").find(currentPathDisplay)?.value
        if (primary != null) return File(primary, ".leanfiles_trash")
        if (currentPathDisplay.startsWith("/sdcard")) return File("/storage/emulated/0/.leanfiles_trash")
        if (currentPathDisplay.startsWith("trash:") && externalRootDir != null && externalRootDir.exists()) {
            return File(externalRootDir, ".leanfiles_trash")
        }
        // SD cards and USB: trash stays on the same volume, a rename cannot cross volumes.
        val volume = Regex("^/storage/(?!emulated/|self/)[^/]+").find(currentPathDisplay)?.value
        return File(volume?.let(::File) ?: appFilesDir, ".leanfiles_trash")
    }

    fun deleteSelected(childPathBytes: (ByteArray) -> ByteArray) {
        dismissDialog()
        val snap = stateFlow.value.snapshot ?: return
        val sel = stateFlow.value.selectedIds
        val rows = (0 until snap.count).filter { sel.contains(snap.id(it)) }
        val names = rows.map { snap.rawNameBytes(it).decodeToString() }
        val folder = stateFlow.value.currentPathDisplay
        val toDelete = rows.mapNotNull {
            rowBytes(snap, it, childPathBytes)?.to((snap.entryFlags(it) and EntryFlag.IS_DIR) != 0)
        }
        stateFlow.value = stateFlow.value.copy(selectedIds = emptySet())
        val isCategory = stateFlow.value.isHomeCategory
        val trashDir = resolveCurrentTrashDir(stateFlow.value.currentPathDisplay)
        val canTrash = stateFlow.value.storageMode != StorageMode.SAF_TREE
        scope.launch {
            val needsConfirm = ArrayList<Pair<ByteArray, Boolean>>()
            var failed = 0
            var lastError = Errors.OK
            if (canTrash) {
                val statuses = trashController.moveAllToTrash(toDelete.map { it.first }) { path ->
                    // Category files come from several volumes, and each volume keeps its own trash.
                    val dir = if (isCategory) resolveCurrentTrashDir(path.decodeToString()) else trashDir
                    dir?.absolutePath?.encodeToByteArray()
                }
                statuses.forEachIndexed { i, status ->
                    when (status) {
                        Errors.OK -> {}
                        Errors.ERR_XDEV -> needsConfirm += toDelete[i]
                        else -> { failed++; lastError = status }
                    }
                }
            } else {
                val picked = inPicked(folder) { SafMutations.delete(it, folder, names) }
                for ((i, entry) in toDelete.withIndex()) {
                    val status = picked?.get(i) ?: bridge.deleteEntry(entry.first, if (entry.second) 1 else 0).first
                    if (status != Errors.OK) { failed++; lastError = status }
                }
            }
            if (needsConfirm.isEmpty()) {
                reportDeleteFailures(failed, toDelete.size, lastError)
            } else {
                stateFlow.value = stateFlow.value.copy(
                    activeDialog = ActiveDialog.CrossVolumeDelete(needsConfirm, failed, toDelete.size, lastError),
                )
            }
            onReloadPath()
        }
    }

    fun confirmCrossVolumeDelete() {
        val diag = stateFlow.value.activeDialog as? ActiveDialog.CrossVolumeDelete ?: return
        dismissDialog()
        scope.launch {
            var failed = diag.failed
            var lastError = diag.lastError
            for ((path, isDir) in diag.items) {
                val (status, _) = bridge.deleteEntry(path, if (isDir) 1 else 0)
                if (status != Errors.OK) { failed++; lastError = status }
            }
            reportDeleteFailures(failed, diag.total, lastError)
            onReloadPath()
        }
    }

    fun cancelCrossVolumeDelete() {
        val diag = stateFlow.value.activeDialog as? ActiveDialog.CrossVolumeDelete ?: return
        dismissDialog()
        reportDeleteFailures(diag.failed, diag.total, diag.lastError)
    }

    private fun reportDeleteFailures(failed: Int, total: Int, lastError: Int) {
        if (failed > 0) onNotice("DELETE FAILED · $failed OF $total · ${Errors.nameOf(lastError)}")
    }
}
