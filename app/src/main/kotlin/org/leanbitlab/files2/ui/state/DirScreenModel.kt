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
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.data.repo.ArchiveRepository
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.data.repo.PropertiesRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.data.model.ImageFileItem
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.host.FileBridge
import java.io.File

class DirScreenModel(
    private val bridge: FileBridge,
    private val appFilesDir: File,
    private val externalRootDir: File?,
    metaRepo: MetadataRepository? = null,
    volumeProvider: (() -> List<StorageVolume>)? = null,
    archiveRepo: ArchiveRepository? = null,
    context: android.content.Context? = null,
) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(DirUiState())
    val state: StateFlow<DirUiState> = _state.asStateFlow()

    val dirPrefsStore = DirPrefsStore(metaRepo)
    val tabsController = TabsController(metaRepo, (externalRootDir ?: appFilesDir).absolutePath)
    val trashController = TrashController(bridge, metaRepo, scope)
    val clipboardController = ClipboardController(bridge, scope, _state, ::loadPath)
    val searchController = SearchController(bridge, scope, _state, ::reload, { rowCache.evictAll() })
    val fileMutationsController = FileMutationsController(bridge, scope, _state, appFilesDir, trashController, ::reload)
    val navigationController = NavigationController(metaRepo, appFilesDir, externalRootDir, volumeProvider)
    val transferController = metaRepo?.let { TransferController(bridge, it.transfers, scope) }
    val transferProgress: StateFlow<ActiveTransferProgress> = transferController?.progress ?: MutableStateFlow(ActiveTransferProgress())
    val transferConflictPrompt: StateFlow<ConflictPrompt?> = transferController?.conflictPrompt ?: MutableStateFlow(null)
    val propertiesController = metaRepo?.let { PropertiesController(PropertiesRepository(bridge, it.fileHashes), scope) }
    val archiveController = archiveRepo?.let { ArchiveController(it, scope) }
    val imageViewerController = context?.let { ImageViewerController(it, scope) }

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
        persistCurrentPrefs()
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
        persistCurrentPrefs()
        val snap = cur.snapshot
        if (snap != null) applyInPlaceSort(snap) else loadPath(currentPathBytes)
    }

    private fun persistCurrentPrefs() {
        val s = _state.value
        dirPrefsStore.savePrefs(s.currentPathDisplay, s.sortField, s.sortDesc, s.dirsFirst, s.showHidden)
    }

    private fun applyInPlaceSort(snap: DirSnapshot) {
        val sortMode = currentSortMode()
        val filterFlags = currentFilterFlags()
        scope.launch {
            val (status, updated) = bridge.sortDir(snap, sortMode, filterFlags)
            if (status == Errors.OK) {
                rowCache.evictAll()
                _state.value = _state.value.copy(snapshot = updated, errorCode = null, errorMessage = null)
            } else {
                loadPath(currentPathBytes)
            }
        }
    }

    private fun loadPath(pathBytes: ByteArray) {
        currentPathBytes = pathBytes
        val display = pathBytes.decodeToString()
        val crumbs = PathCrumbBuilder.buildCrumbs(pathBytes, rootPathBytes)
        tabsController.updateCurrentTabPath(display)

        val savedPrefs = dirPrefsStore.getPrefs(display)
        val sortField = savedPrefs?.sortField ?: _state.value.sortField
        val sortDesc = savedPrefs?.sortDesc ?: _state.value.sortDesc
        val showHidden = savedPrefs?.showHidden ?: _state.value.showHidden

        val isSaf = display.startsWith("saf:") || display.startsWith("content://")
        val mode = when {
            isSaf -> StorageMode.SAF_TREE
            _state.value.hasAllFilesAccess -> StorageMode.ALL_FILES
            else -> StorageMode.APP_SCOPED
        }

        _state.value = _state.value.copy(
            currentPathDisplay = display,
            breadcrumbs = crumbs,
            selectedIds = emptySet(),
            storageMode = mode,
            isLoading = true,
            sortField = sortField,
            sortDesc = sortDesc,
            showHidden = showHidden,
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

    fun toggleSelect(id: Long) {
        val cur = _state.value.selectedIds
        _state.value = _state.value.copy(selectedIds = if (cur.contains(id)) cur - id else cur + id)
    }

    fun selectAll() {
        val snap = _state.value.snapshot ?: return
        _state.value = _state.value.copy(selectedIds = (0 until snap.count).map { snap.id(it) }.toSet())
    }

    fun clearSelection() { _state.value = _state.value.copy(selectedIds = emptySet()) }
    fun showNewFolderDialog() = fileMutationsController.showNewFolderDialog()
    fun showRenameDialog() = fileMutationsController.showRenameDialog()
    fun showDeleteDialog() = fileMutationsController.showDeleteDialog()
    fun dismissDialog() {
        propertiesController?.dismiss()
        archiveController?.dismiss()
        imageViewerController?.close()
        fileMutationsController.dismissDialog()
    }
    fun showPropertiesDialog() {
        val selectedId = _state.value.selectedIds.firstOrNull() ?: return
        val snap = _state.value.snapshot ?: return
        val row = (0 until snap.count).firstOrNull { snap.id(it) == selectedId } ?: return
        val name = snap.displayName(row)
        val cur = _state.value.currentPathDisplay
        val path = if (cur == "/") "/$name" else "$cur/$name"
        propertiesController?.load(path)
        _state.value = _state.value.copy(activeDialog = ActiveDialog.Properties)
    }
    fun showArchiveCreateDialog() {
        val snap = _state.value.snapshot ?: return
        val cur = _state.value.currentPathDisplay
        val paths = (0 until snap.count).filter { _state.value.selectedIds.contains(snap.id(it)) }
            .map { if (cur == "/") "/${snap.displayName(it)}" else "$cur/${snap.displayName(it)}" }
        archiveController?.openCreate(paths, cur)
        _state.value = _state.value.copy(activeDialog = ActiveDialog.ArchiveCreate)
    }
    fun showArchiveExtractDialog(archivePath: String) {
        archiveController?.openExtract(archivePath, _state.value.currentPathDisplay)
        _state.value = _state.value.copy(activeDialog = ActiveDialog.ArchiveExtract)
    }
    fun showArchiveViewerDialog(archivePath: String) {
        archiveController?.openViewer(archivePath)
        _state.value = _state.value.copy(activeDialog = ActiveDialog.ArchiveViewer)
    }
    fun showImageViewerDialog(path: String) {
        val snap = _state.value.snapshot ?: return
        val cur = _state.value.currentPathDisplay
        val isSaf = cur.startsWith("saf:")
        val items = (0 until snap.count).map { row ->
            val name = snap.displayName(row)
            val fullPath = if (isSaf) "$cur/$name" else if (cur == "/") "/$name" else "$cur/$name"
            ImageFileItem(snap.id(row), name, fullPath, isSaf)
        }
        imageViewerController?.open(path, items)
        _state.value = _state.value.copy(activeDialog = ActiveDialog.ImageViewer(path))
    }
    fun createDirectory(name: String) = fileMutationsController.createDirectory(::childPathBytes, name)
    fun renameEntry(newName: String) = fileMutationsController.renameEntry(::childPathBytes, newName)
    fun deleteSelected() = fileMutationsController.deleteSelected(::childPathBytes)

    fun resolveCurrentTrashDir(): File? = fileMutationsController.resolveCurrentTrashDir(_state.value.currentPathDisplay)
    fun openTrashInspector() {
        resolveCurrentTrashDir()?.let { trashController.reconcileWithDisk(it) }
        trashController.loadTrashProjection()
        _state.value = _state.value.copy(activeDialog = ActiveDialog.TrashInspector)
    }
    private fun showConflictDialog(conflictPath: String, resolver: (ConflictResolution) -> Unit) {
        _state.value = _state.value.copy(
            activeDialog = ActiveDialog.Conflict(conflictPath, { dismissDialog(); resolver(ConflictResolution.REPLACE) }, { dismissDialog(); resolver(ConflictResolution.KEEP_BOTH) }, { dismissDialog(); resolver(ConflictResolution.CANCEL) })
        )
    }
    fun openTransferQueue() { _state.value = _state.value.copy(activeDialog = ActiveDialog.TransferQueue) }
    fun restoreTrashItem(id: Long) = resolveCurrentTrashDir()?.let { trashController.restoreItem(id = id, trashDir = it, onConflict = ::showConflictDialog, onRestored = ::reload) }
    fun undoLastTrash() = resolveCurrentTrashDir()?.let { trashController.undoLastTrash(trashDir = it, onConflict = ::showConflictDialog, onRestored = ::reload) }
    fun purgeTrashItem(id: Long) = resolveCurrentTrashDir()?.let { trashController.purgeItem(id, it) }
    fun emptyTrash() = resolveCurrentTrashDir()?.let { trashController.emptyTrash(it) }
    fun copySelected() = clipboardController.copySelected()
    fun cutSelected() = clipboardController.cutSelected()
    fun cancelClipboard() = clipboardController.cancelClipboard()
    fun pasteClipboard() = clipboardController.pasteClipboard(currentPathBytes, ::childPathBytes)
    fun openSearch() = searchController.openSearch()
    fun closeSearch() = searchController.closeSearch()
    fun updateSearchQuery(q: String) = searchController.updateSearchQuery(currentPathBytes, q)
    fun openDrawer() = navigationController.openDrawer()
    fun closeDrawer() = navigationController.closeDrawer()
    fun navigateToPath(path: String) = loadPath(path.encodeToByteArray())
    fun selectTab(index: Int) { tabsController.switchTab(index)?.let { loadPath(it.path.encodeToByteArray()) } }
    fun openNewTab() = tabsController.openTab(_state.value.currentPathDisplay)
    fun closeTab(index: Int) = tabsController.closeTab(index)

    fun rowFor(row: Int, snap: DirSnapshot): DecodedRow {
        val id = snap.id(row)
        rowCache.get(id)?.let { return it }
        val decoded = RowDecoder.decode(row, snap)
        rowCache.put(id, decoded)
        return decoded
    }

    fun setTestState(testState: DirUiState) { _state.value = testState }

    override fun close() {
        rowCache.evictAll()
        transferController?.close()
        imageViewerController?.close()
        scope.cancel()
    }
}
