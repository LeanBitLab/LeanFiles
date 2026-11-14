package org.leanbitlab.files2.ui.state

import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.host.BridgeClient
import org.leanbitlab.files2.host.DirSnapshot
import java.io.File

class DirScreenModel(
    private val bridge: BridgeClient,
    private val appFilesDir: File,
    private val externalRootDir: File?,
) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(DirUiState())
    val state: StateFlow<DirUiState> = _state.asStateFlow()

    private val rowCache = LruCache<Long, DecodedRow>(512)
    private var rootPathBytes: ByteArray = appFilesDir.absolutePath.encodeToByteArray()
    private var currentPathBytes: ByteArray = rootPathBytes

    private fun currentSortMode(): Int =
        _state.value.sortField or
            (if (_state.value.sortDesc) SortSpec.FLAG_DESC else 0) or
            (if (_state.value.dirsFirst) SortSpec.FLAG_DIRS_FIRST else 0)

    private fun currentFilterFlags(): Int = if (_state.value.showHidden) 0 else 1

    fun refreshAccessAndLoad(hasAllFiles: Boolean) {
        val extReadable = externalRootDir != null && externalRootDir.exists() && externalRootDir.canRead()
        val chosenRoot = if (hasAllFiles || extReadable) externalRootDir ?: appFilesDir else appFilesDir
        val mode = if (hasAllFiles) StorageMode.ALL_FILES else StorageMode.APP_SCOPED
        val newRootBytes = chosenRoot.absolutePath.encodeToByteArray()
        val rootChanged = !newRootBytes.contentEquals(rootPathBytes)
        rootPathBytes = newRootBytes
        if (_state.value.snapshot == null || rootChanged) currentPathBytes = newRootBytes
        _state.value = _state.value.copy(storageMode = mode, hasAllFilesAccess = hasAllFiles)
        loadPath(currentPathBytes)
    }

    private fun childPathBytes(childRaw: ByteArray): ByteArray {
        val sep = if (currentPathBytes.isNotEmpty() && currentPathBytes.last() == '/'.code.toByte()) ByteArray(0) else byteArrayOf('/'.code.toByte())
        val next = ByteArray(currentPathBytes.size + sep.size + childRaw.size)
        currentPathBytes.copyInto(next, 0)
        sep.copyInto(next, currentPathBytes.size)
        childRaw.copyInto(next, currentPathBytes.size + sep.size)
        return next
    }

    fun openDirectory(row: Int) {
        val snap = _state.value.snapshot ?: return
        if ((snap.entryFlags(row) and EntryFlag.IS_DIR) == 0) return
        loadPath(childPathBytes(snap.rawNameBytes(row)))
    }

    fun navigateToCrumb(crumb: PathCrumb) = loadPath(crumb.pathBytes)

    fun navigateUp(): Boolean {
        val crumbs = _state.value.breadcrumbs
        if (crumbs.size <= 1) return false
        loadPath(crumbs[crumbs.size - 2].pathBytes)
        return true
    }

    fun reload() = loadPath(currentPathBytes)

    fun toggleHidden() {
        val nextShow = !_state.value.showHidden
        _state.value = _state.value.copy(showHidden = nextShow)
        val snap = _state.value.snapshot
        if (snap != null && !nextShow) applyInPlaceSort(snap) else loadPath(currentPathBytes)
    }

    fun cycleSort() {
        val cur = _state.value
        val (nextField, nextDesc) = when {
            !cur.sortDesc -> cur.sortField to true
            cur.sortField == SortSpec.FIELD_NAME -> SortSpec.FIELD_SIZE to false
            cur.sortField == SortSpec.FIELD_SIZE -> SortSpec.FIELD_MTIME to false
            cur.sortField == SortSpec.FIELD_MTIME -> SortSpec.FIELD_EXT to false
            else -> SortSpec.FIELD_NAME to false
        }
        _state.value = cur.copy(sortField = nextField, sortDesc = nextDesc)
        val snap = cur.snapshot
        if (snap != null) applyInPlaceSort(snap) else loadPath(currentPathBytes)
    }

    private fun applyInPlaceSort(snap: DirSnapshot) {
        val sortMode = currentSortMode()
        val filterFlags = currentFilterFlags()
        scope.launch {
            val (status, updated) = bridge.sortDir(snap, sortMode, filterFlags)
            if (status == Errors.OK) {
                _state.value = _state.value.copy(snapshot = updated, errorCode = null, errorMessage = null)
            } else {
                loadPath(currentPathBytes)
            }
        }
    }

    private fun loadPath(pathBytes: ByteArray) {
        currentPathBytes = pathBytes
        val display = pathBytes.decodeToString()
        val crumbs = buildCrumbs(pathBytes)
        _state.value = _state.value.copy(
            currentPathDisplay = display,
            breadcrumbs = crumbs,
            selectedIds = emptySet(),
            isLoading = true,
            errorCode = null,
            errorMessage = null,
        )
        val parentId = pathBytes.contentHashCode().toLong()
        val sortMode = currentSortMode()
        val filterFlags = currentFilterFlags()
        scope.launch {
            val (status, snap) = bridge.listDir(pathBytes, parentId, sortMode, filterFlags)
            if (!currentPathBytes.contentEquals(pathBytes)) return@launch
            if (status == Errors.OK && snap != null) {
                rowCache.evictAll()
                _state.value = _state.value.copy(snapshot = snap, isLoading = false, errorCode = null, errorMessage = null)
            } else {
                _state.value = _state.value.copy(
                    snapshot = null,
                    isLoading = false,
                    errorCode = status,
                    errorMessage = "${Errors.nameOf(status)} · $display",
                )
            }
        }
    }

    // Multi-selection management (inv:BR-001 / Paper & Ink)
    fun toggleSelect(id: Long) {
        val cur = _state.value.selectedIds
        _state.value = _state.value.copy(selectedIds = if (cur.contains(id)) cur - id else cur + id)
    }

    fun selectAll() {
        val snap = _state.value.snapshot ?: return
        val all = (0 until snap.count).map { snap.id(it) }.toSet()
        _state.value = _state.value.copy(selectedIds = all)
    }

    fun clearSelection() {
        _state.value = _state.value.copy(selectedIds = emptySet())
    }

    // Dialog dispatch
    fun showNewFolderDialog() { _state.value = _state.value.copy(activeDialog = ActiveDialog.NewFolder) }
    fun showRenameDialog() {
        val snap = _state.value.snapshot ?: return
        val selId = _state.value.selectedIds.singleOrNull() ?: return
        val row = (0 until snap.count).firstOrNull { snap.id(it) == selId } ?: return
        _state.value = _state.value.copy(activeDialog = ActiveDialog.Rename(selId, snap.displayName(row)))
    }
    fun showDeleteDialog() { if (_state.value.selectedIds.isNotEmpty()) _state.value = _state.value.copy(activeDialog = ActiveDialog.Delete(_state.value.selectedIds.size)) }
    fun dismissDialog() { _state.value = _state.value.copy(activeDialog = null) }

    // Safe File Mutations (inv:FS-001..006 via bridge)
    fun createDirectory(name: String) {
        dismissDialog()
        val path = childPathBytes(name.encodeToByteArray())
        scope.launch {
            val (st, _) = bridge.mkdir(path)
            if (st == Errors.OK) loadPath(currentPathBytes) else _state.value = _state.value.copy(errorMessage = "MKDIR FAILED · ${Errors.nameOf(st)}")
        }
    }

    fun renameEntry(newName: String) {
        val diag = _state.value.activeDialog as? ActiveDialog.Rename ?: return
        dismissDialog()
        val snap = _state.value.snapshot ?: return
        val row = (0 until snap.count).firstOrNull { snap.id(it) == diag.id } ?: return
        val oldBytes = childPathBytes(snap.rawNameBytes(row))
        val newBytes = childPathBytes(newName.encodeToByteArray())
        scope.launch {
            val (st, _) = bridge.rename(oldBytes, newBytes, 0)
            clearSelection()
            if (st == Errors.OK) loadPath(currentPathBytes) else _state.value = _state.value.copy(errorMessage = "RENAME FAILED · ${Errors.nameOf(st)}")
        }
    }

    fun deleteSelected() {
        dismissDialog()
        val snap = _state.value.snapshot ?: return
        val sel = _state.value.selectedIds
        val toDelete = (0 until snap.count).filter { sel.contains(snap.id(it)) }.map {
            childPathBytes(snap.rawNameBytes(it)) to ((snap.entryFlags(it) and EntryFlag.IS_DIR) != 0)
        }
        clearSelection()
        scope.launch {
            for ((path, isDir) in toDelete) {
                bridge.deleteEntry(path, if (isDir) 1 else 0)
            }
            loadPath(currentPathBytes)
        }
    }

    fun copySelected() = stageClipboard(isCut = false)
    fun cutSelected() = stageClipboard(isCut = true)
    private fun stageClipboard(isCut: Boolean) {
        val snap = _state.value.snapshot ?: return
        val sel = _state.value.selectedIds
        val items = (0 until snap.count).filter { sel.contains(snap.id(it)) }.map { snap.displayName(it) to childPathBytes(snap.rawNameBytes(it)) }
        clearSelection()
        _state.value = _state.value.copy(clipboard = Clipboard(isCut = isCut, items = items))
    }

    fun cancelClipboard() { _state.value = _state.value.copy(clipboard = null) }
    fun pasteClipboard() {
        val clip = _state.value.clipboard ?: return
        _state.value = _state.value.copy(clipboard = null, isLoading = true)
        scope.launch {
            for ((name, srcPath) in clip.items) bridge.transfer(srcPath, childPathBytes(name.encodeToByteArray()), if (clip.isCut) 1 else 0)
            loadPath(currentPathBytes)
        }
    }

    // Search management (trigram index + live filter)
    fun openSearch() { _state.value = _state.value.copy(isSearchActive = true, searchQuery = "") }
    fun closeSearch() {
        _state.value = _state.value.copy(isSearchActive = false, searchQuery = "")
        loadPath(currentPathBytes)
    }

    fun updateSearchQuery(q: String) {
        _state.value = _state.value.copy(searchQuery = q)
        if (q.isBlank()) { loadPath(currentPathBytes); return }
        scope.launch {
            val (status, snap) = bridge.search(currentPathBytes, q)
            if (status == Errors.OK && snap != null) {
                rowCache.evictAll()
                _state.value = _state.value.copy(snapshot = snap, isLoading = false, errorCode = null, errorMessage = null)
            }
        }
    }

    fun rowFor(row: Int, snap: DirSnapshot): DecodedRow {
        val id = snap.id(row)
        rowCache.get(id)?.let { return it }
        val flags = snap.entryFlags(row)
        val isDir = (flags and EntryFlag.IS_DIR) != 0
        val name = snap.displayName(row)
        val decoded = DecodedRow(
            id = id, name = name, extTag = if (isDir) "" else extractExtTag(name),
            meta = snap.metaString(row), isDir = isDir,
            isSymlink = (flags and EntryFlag.IS_SYMLINK) != 0, isHidden = (flags and EntryFlag.IS_HIDDEN) != 0,
        )
        rowCache.put(id, decoded)
        return decoded
    }

    private fun extractExtTag(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0 && dot + 1 < name.length) name.substring(dot + 1).take(3).uppercase() else ""
    }

    private fun buildCrumbs(pathBytes: ByteArray): List<PathCrumb> {
        val rootLen = rootPathBytes.size
        if (pathBytes.size >= rootLen && pathBytes.sliceArray(0 until rootLen).contentEquals(rootPathBytes)) {
            val out = ArrayList<PathCrumb>()
            val rootName = rootPathBytes.decodeToString().substringAfterLast('/').ifEmpty { "ROOT" }
            out.add(PathCrumb(rootName, rootPathBytes))
            var idx = rootLen
            val slash = '/'.code.toByte()
            while (idx < pathBytes.size) {
                if (pathBytes[idx] == slash) { idx += 1; continue }
                var end = idx
                while (end < pathBytes.size && pathBytes[end] != slash) end += 1
                val sub = pathBytes.sliceArray(0 until end)
                out.add(PathCrumb(pathBytes.sliceArray(idx until end).decodeToString(), sub))
                idx = end
            }
            return out
        }
        return listOf(PathCrumb(pathBytes.decodeToString(), pathBytes))
    }

    fun setTestState(testState: DirUiState) { _state.value = testState }

    override fun close() {
        scope.cancel()
        rowCache.evictAll()
    }
}
