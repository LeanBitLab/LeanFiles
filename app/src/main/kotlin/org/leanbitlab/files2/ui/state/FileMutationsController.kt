package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.host.BridgeClient
import java.io.File

class FileMutationsController(
    private val bridge: BridgeClient,
    private val scope: CoroutineScope,
    private val stateFlow: MutableStateFlow<DirUiState>,
    private val appFilesDir: File,
    private val trashController: TrashController,
    private val onReloadPath: () -> Unit,
) {
    fun showNewFolderDialog() { stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.NewFolder) }

    fun showRenameDialog() {
        val snap = stateFlow.value.snapshot ?: return
        val sel = stateFlow.value.selectedIds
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
        scope.launch {
            val (st, _) = bridge.mkdir(path)
            if (st == Errors.OK) onReloadPath() else stateFlow.value = stateFlow.value.copy(errorMessage = "MKDIR FAILED · ${Errors.nameOf(st)}")
        }
    }

    fun renameEntry(childPathBytes: (ByteArray) -> ByteArray, newName: String) {
        val diag = stateFlow.value.activeDialog as? ActiveDialog.Rename ?: return
        dismissDialog()
        val snap = stateFlow.value.snapshot ?: return
        val row = (0 until snap.count).firstOrNull { snap.id(it) == diag.id } ?: return
        val oldBytes = childPathBytes(snap.rawNameBytes(row))
        val newBytes = childPathBytes(newName.encodeToByteArray())
        scope.launch {
            val (st, _) = bridge.rename(oldBytes, newBytes, 0)
            stateFlow.value = stateFlow.value.copy(selectedIds = emptySet())
            if (st == Errors.OK) onReloadPath() else stateFlow.value = stateFlow.value.copy(errorMessage = "RENAME FAILED · ${Errors.nameOf(st)}")
        }
    }

    fun resolveCurrentTrashDir(currentPathDisplay: String): File? {
        return if (currentPathDisplay.startsWith("/storage/emulated/0") || currentPathDisplay.startsWith("/sdcard")) {
            File("/storage/emulated/0/.leanfiles_trash")
        } else {
            File(appFilesDir, ".leanfiles_trash")
        }
    }

    fun deleteSelected(childPathBytes: (ByteArray) -> ByteArray) {
        dismissDialog()
        val snap = stateFlow.value.snapshot ?: return
        val sel = stateFlow.value.selectedIds
        val toDelete = (0 until snap.count).filter { sel.contains(snap.id(it)) }.map {
            childPathBytes(snap.rawNameBytes(it)) to ((snap.entryFlags(it) and EntryFlag.IS_DIR) != 0)
        }
        stateFlow.value = stateFlow.value.copy(selectedIds = emptySet())
        val trashDir = resolveCurrentTrashDir(stateFlow.value.currentPathDisplay)
        val canTrash = stateFlow.value.storageMode != StorageMode.SAF_TREE
        scope.launch {
            for ((path, isDir) in toDelete) {
                if (canTrash) {
                    val trashDirBytes = trashDir?.absolutePath?.encodeToByteArray()
                    trashController.trashItem(path, trashDirBytes) { success ->
                        if (!success) {
                            scope.launch { bridge.deleteEntry(path, if (isDir) 1 else 0) }
                        }
                    }
                } else {
                    bridge.deleteEntry(path, if (isDir) 1 else 0)
                }
            }
            onReloadPath()
        }
    }
}
