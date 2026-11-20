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

    private val rowCache = LruCache<Long, DecodedRow>(512)
    val sortFilterController = SortFilterController(bridge, metaRepo, scope, _state, rowCache, ::reload)
    val dirPrefsStore get() = sortFilterController.dirPrefsStore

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
    val dialogCoordinator = DialogCoordinator(
        stateFlow = _state,
        fileMutationsController = fileMutationsController,
        trashController = trashController,
        propertiesController = propertiesController,
        archiveController = archiveController,
        imageViewerController = imageViewerController,
        reloadCallback = ::reload,
        childPathBytes = ::childPathBytes,
    )

    private var rootPathBytes: ByteArray = appFilesDir.absolutePath.encodeToByteArray()
    private var currentPathBytes: ByteArray = rootPathBytes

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
    fun toggleHidden() = sortFilterController.toggleHidden()
    fun cycleSort() = sortFilterController.cycleSort()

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
        val sortMode = sortFilterController.currentSortMode()
        val filterFlags = sortFilterController.currentFilterFlags()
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
    fun closeTab(index: Int) { tabsController.closeTab(index)?.let { loadPath(it.path.encodeToByteArray()) } }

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
        dialogCoordinator.close()
        scope.cancel()
    }
}
