package org.leanbitlab.files2.ui.state

import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.data.repo.ArchiveRepository
import org.leanbitlab.files2.data.repo.HomeRepository
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.data.repo.PropertiesRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.host.FileBridge
import org.leanbitlab.files2.ui.theme.ThemeChoice
import java.io.File

class DirScreenModel(
    private val bridge: FileBridge,
    private val appFilesDir: File,
    private val externalRootDir: File?,
    metaRepo: MetadataRepository? = null,
    volumeProvider: (() -> List<StorageVolume>)? = null,
    private val archiveRepo: ArchiveRepository? = null,
    private val context: android.content.Context? = null,
) : AutoCloseable {
    /** Only the newest load may publish: a bridge call cannot be cancelled. */
    private var loadGen = 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(DirUiState())
    val state: StateFlow<DirUiState> = _state.asStateFlow()

    private val rowCache = LruCache<Long, DecodedRow>(512)
    val sortFilterController = SortFilterController(bridge, metaRepo, scope, _state, rowCache, ::reload)
    val dirPrefsStore get() = sortFilterController.dirPrefsStore

    val tabsController = TabsController(metaRepo, "home:")
    val trashController = TrashController(bridge, metaRepo, scope).also { it.knownTrashDirs = TrashFolders.known(appFilesDir, externalRootDir); it.volumeTrashDirs = { TrashFolders.volumeDirs(context) } }
    val transferController = metaRepo?.let { TransferController(bridge, it.transfers, scope) }
    val transferProgress: StateFlow<ActiveTransferProgress> = transferController?.progress ?: MutableStateFlow(ActiveTransferProgress())
    val transferConflictPrompt: StateFlow<ConflictPrompt?> = transferController?.conflictPrompt ?: MutableStateFlow(null)
    val clipboardController = ClipboardController(bridge, scope, _state, ::loadPath, transferController) { homeRepository.resolvePath(it) }
    val searchController = SearchController(bridge, scope, _state, ::reload, { rowCache.evictAll() })
    val fileMutationsController = FileMutationsController(bridge, scope, _state, appFilesDir, trashController, ::reloadAfterMutation, externalRootDir, ::showTransientNotice, context?.contentResolver) { homeRepository.resolvePath(it) }
        .also { transferController?.connect(trashController, it, scope, ::showTransientNotice) }
    val navigationController = NavigationController(metaRepo, appFilesDir, externalRootDir, volumeProvider)
    val propertiesController = metaRepo?.let { PropertiesController(PropertiesRepository(bridge, it.fileHashes, context?.contentResolver), scope) }
    val archiveController = archiveRepo?.let { ArchiveController(it, scope) }
    val imageViewerController = context?.let { ImageViewerController(it, scope) }
    val videoPlayerController = context?.let { VideoPlayerController(it, scope) }
    val audioPlayerController = context?.let { AudioPlayerController(it, scope) }
    val pdfViewerController = context?.let { PdfViewerController(it, scope, bridge) }
    val textViewerController = TextViewerController(context?.contentResolver, scope)
    val htmlViewerController = HtmlViewerController(bridge, context?.contentResolver, scope)
    val analyzerController = AnalyzerController(scope)
    val grepController = GrepController(scope)
    private val uiPrefs = context?.getSharedPreferences("lf_ui", android.content.Context.MODE_PRIVATE)?.also { trashController.attachPrefs(it) }
    val homeRepository = HomeRepository(uiPrefs)
    val dialogCoordinator = DialogCoordinator(
        stateFlow = _state, fileMutationsController = fileMutationsController, trashController = trashController,
        propertiesController = propertiesController, archiveController = archiveController, imageViewerController = imageViewerController,
        videoPlayerController = videoPlayerController, audioPlayerController = audioPlayerController, pdfViewerController = pdfViewerController,
        textViewerController = textViewerController, htmlViewerController = htmlViewerController, analyzerController = analyzerController,
        grepController = grepController, reloadCallback = ::reloadAfterMutation, childPathBytes = ::childPathBytes, onNotice = ::showTransientNotice, onShowFolder = ::showArchiveFolder, resolveVirtualPath = homeRepository::resolvePath,
    )

    private var rootPathBytes: ByteArray = appFilesDir.absolutePath.encodeToByteArray()
    private var currentPathBytes: ByteArray = tabsController.activePath().encodeToByteArray()
    val dualPane = DualPaneController(
        bridge, scope, _state, { rootPathBytes }, sortFilterController::sortModeFor,
        sortFilterController::currentFilterFlags, transferController, ::loadVirtual, { refreshHome(force = false) },
    )

    init {
        val savedView = ViewMode.entries.firstOrNull { it.name == uiPrefs?.getString(KEY_VIEW_MODE, null) } ?: _state.value.viewMode
        val savedHidden = uiPrefs?.getBoolean(KEY_SHOW_HIDDEN, _state.value.showHidden) ?: _state.value.showHidden
        val savedDirs = uiPrefs?.getBoolean(KEY_DIRS_FIRST, _state.value.dirsFirst) ?: _state.value.dirsFirst
        _state.value = _state.value.copy(viewMode = savedView, showHidden = savedHidden, dirsFirst = savedDirs)
        uiPrefs?.let(sortFilterController::attachPrefs)
        transferController?.onQueueCompleted = { scope.launch { reloadAfterMutation(keepSelection = true) } }
    }

    fun cycleViewMode() = setViewMode(ViewMode.entries[(_state.value.viewMode.ordinal + 1) % ViewMode.entries.size])

    /** Pinch step: [denser] moves toward DENSE, otherwise toward GRID; clamps at both ends. */
    fun stepViewMode(denser: Boolean) {
        val next = (_state.value.viewMode.ordinal + if (denser) 1 else -1).coerceIn(0, ViewMode.entries.lastIndex)
        setViewMode(ViewMode.entries[next])
    }

    fun setViewMode(mode: ViewMode) {
        if (mode == _state.value.viewMode) return
        _state.value = _state.value.copy(viewMode = mode)
        uiPrefs?.edit()?.putString(KEY_VIEW_MODE, mode.name)?.apply()
    }

    fun refreshAccessAndLoad(hasAllFiles: Boolean) {
        val extReadable = externalRootDir != null && externalRootDir.exists() && externalRootDir.canRead()
        val chosenRoot = if (hasAllFiles || extReadable) externalRootDir ?: appFilesDir else appFilesDir
        val mode = if (hasAllFiles) StorageMode.ALL_FILES else StorageMode.APP_SCOPED
        val newRootBytes = chosenRoot.absolutePath.encodeToByteArray()
        val rootChanged = !newRootBytes.contentEquals(rootPathBytes)
        rootPathBytes = newRootBytes
        val isHome = currentPathBytes.decodeToString() == "home:"
        // A pending load (e.g. an open_path intent on cold start) keeps its target; only a failed one falls back to root.
        val failed = !isHome && _state.value.snapshot == null && !_state.value.isLoading
        // On the first load the path is the saved tab's own folder, so the new root must not replace it.
        val firstLoad = _state.value.currentPathDisplay.isEmpty()
        if (!firstLoad && (failed || (!isHome && rootChanged))) currentPathBytes = newRootBytes
        _state.value = _state.value.copy(storageMode = mode, hasAllFilesAccess = hasAllFiles)
        loadPath(currentPathBytes)
    }

    private fun childPathBytes(childRaw: ByteArray): ByteArray {
        val cur = currentPathBytes.decodeToString()
        if (cur.startsWith("zip:") || cur.startsWith("archive:")) {
            val child = childRaw.decodeToString()
            return (if (!cur.contains('!')) "$cur!$child" else "$cur/$child").encodeToByteArray()
        }
        return joinPath(currentPathBytes, childRaw)
    }

    fun openDirectory(row: Int) {
        val snap = _state.value.snapshot?.takeIf { !_state.value.rowsStale } ?: return
        if ((snap.entryFlags(row) and EntryFlag.IS_DIR) == 0) return
        loadPath(childPathBytes(snap.rawNameBytes(row)))
    }

    fun navigateToCrumb(crumb: PathCrumb) = loadPath(crumb.pathBytes)

    fun canNavigateBack(): Boolean {
        val active = tabsController.activeTabIndex.value
        val s = _state.value
        return tabsController.hasHistory(active) ||
            (tabsController.tabs.value.size > 1 && tabsController.isChildTab(active)) ||
            s.breadcrumbs.size > 1 || s.isArchive || s.isTrash || s.isHomeCategory
    }

    fun navigateUp(): Boolean {
        val target = tabsController.resolveBackTarget(_state.value, rootPathBytes) ?: return false
        loadPath(target, recordHistory = false)
        return true
    }

    /** A category lists cached scan results, which a change makes stale. */
    fun reloadAfterMutation(keepSelection: Boolean = false) { if (_state.value.isHomeCategory) homeRepository.invalidateCache(); reload(keepSelection) }

    fun reload(keepSelection: Boolean = false) {
        if (!_state.value.isHomeCategory) homeRepository.invalidateCache()
        val s = _state.value
        val load = { loadPath(currentPathBytes, keepSelection = keepSelection) }
        if (s.isSearchActive && s.searchQuery.isNotBlank()) {
            if (!keepSelection) clearSelection()
            searchController.updateSearchQuery(currentPathBytes, s.searchQuery, onFailed = load)
        } else {
            load()
        }
        dualPane.reload()
    }

    fun setDualPane(on: Boolean) {
        val wasOn = dualPane.enabled
        val pane = dualPane.pane.value.pathBytes
        if (!on && wasOn && pane.isNotEmpty()) tabsController.releaseSecondPane(pane.decodeToString())
        if (on && !wasOn) {
            val storageRoot = navigationController.volumes.value.firstOrNull { it.isAvailable }?.path ?: "/storage/emulated/0"
            dualPane.load(tabsController.bindSecondPane(storageRoot).encodeToByteArray())
        }
        dualPane.setEnabled(on, currentPathBytes)
    }

    /** Moves focus to the other pane after [navigate] has run in it. Each pane keeps its own Back history. */
    fun focusOtherPane(navigate: () -> Unit = {}) {
        val before = dualPane.pane.value.pathBytes
        navigate()
        if (!dualPane.pane.value.pathBytes.contentEquals(before)) tabsController.pushPaneHistory(before.decodeToString())
        dualPane.swap(currentPathBytes)?.let { tabsController.swapPaneHistory(); loadPath(it, recordHistory = false) }
    }

    /** F5 (copy) / F6 (move) to the other pane; false when not in dual mode or nothing is selected. */
    fun transferToOtherPane(isCut: Boolean): Boolean = dualPane.transferSelected(isCut, currentPathBytes, ::reload)

    fun toggleHidden() { sortFilterController.toggleHidden(); uiPrefs?.edit()?.putBoolean(KEY_SHOW_HIDDEN, _state.value.showHidden)?.apply() }
    fun toggleDirsFirst() { sortFilterController.toggleDirsFirst(); uiPrefs?.edit()?.putBoolean(KEY_DIRS_FIRST, _state.value.dirsFirst)?.apply() }
    fun cycleSort() = sortFilterController.cycleSort()
    fun setSort(field: Int, desc: Boolean) = sortFilterController.setSort(field, desc)
    fun clearThumbnailCache() { org.leanbitlab.files2.data.repo.ThumbnailCache.clear(); showTransientNotice("Thumbnail cache cleared") }

    private fun loadPath(pathBytes: ByteArray, recordHistory: Boolean = true, keepSelection: Boolean = false) {
        val prevDisplay = _state.value.currentPathDisplay
        val display = pathBytes.decodeToString()
        if (recordHistory && prevDisplay.isNotEmpty() && prevDisplay != display) {
            tabsController.pushHistory(tabsController.activeTabIndex.value, prevDisplay)
        }
        currentPathBytes = pathBytes
        if (prevDisplay != display) searchController.endSearch()
        val crumbs = PathCrumbBuilder.buildCrumbs(pathBytes, rootPathBytes)
        tabsController.updateCurrentTabPath(display)

        val savedPrefs = dirPrefsStore.getPrefs(display)
        val (sortField, sortDesc) = sortFilterController.orderFor(display)
        val showHidden = savedPrefs?.showHidden ?: _state.value.showHidden
        val dirsFirst = savedPrefs?.dirsFirst ?: _state.value.dirsFirst

        val isSaf = display.startsWith("saf:") || display.startsWith("content://")
        val mode = when {
            isSaf -> StorageMode.SAF_TREE
            _state.value.hasAllFilesAccess -> StorageMode.ALL_FILES
            else -> StorageMode.APP_SCOPED
        }

        if (display == "home:") {
            val initialRoots = homeRootDirs()
            homeRepository.refresh(initialRoots, scope)
            scope.launch(Dispatchers.IO) {
                navigationController.detectVolumes()
                val updated = homeRootDirs()
                if (updated.map { it.absolutePath } != initialRoots.map { it.absolutePath }) homeRepository.refresh(updated, scope, force = true)
            }
            _state.value = _state.value.copy(currentPathDisplay = display, breadcrumbs = crumbs, selectedIds = emptySet(), snapshot = null, rowsStale = false, storageMode = mode, isLoading = false, errorCode = null, errorMessage = null)
            return
        }
        _state.value = _state.value.copy(
            currentPathDisplay = display, breadcrumbs = crumbs, selectedIds = if (keepSelection) _state.value.selectedIds else emptySet(),
            rowsStale = _state.value.snapshot != null && (_state.value.rowsStale || prevDisplay != display),
            storageMode = mode, isLoading = true, sortField = sortField, sortDesc = sortDesc,
            showHidden = showHidden, dirsFirst = dirsFirst, errorCode = null, errorMessage = null,
        )
        val parentId = pathBytes.contentHashCode().toLong()
        val sortMode = sortFilterController.currentSortMode()
        val filterFlags = sortFilterController.currentFilterFlags()
        val gen = ++loadGen
        scope.launch {
            val vRes = loadVirtual(display, sortMode, filterFlags)
            val (status, snap, errStr) = if (vRes != null) {
                vRes.fold(
                    onSuccess = { Triple(Errors.OK, it, null) },
                    onFailure = { Triple(Errors.ERR_IO, null, it.message ?: "Virtual load failed") }
                )
            } else {
                val (st, s) = bridge.listDir(pathBytes, parentId, sortMode, filterFlags)
                Triple(st, s, if (st != Errors.OK) "${Errors.nameOf(st)} · $display" else null)
            }
            if (gen != loadGen || !currentPathBytes.contentEquals(pathBytes)) return@launch
            if (status == Errors.OK && snap != null) {
                rowCache.evictAll()
                _state.value = _state.value.withListing(snap)
            } else {
                _state.value = _state.value.copy(snapshot = null, rowsStale = false, selectedIds = emptySet(), isLoading = false, errorCode = status, errorMessage = errStr)
            }
        }
    }

    private suspend fun loadVirtual(display: String, sort: Int, filter: Int): Result<DirSnapshot>? =
        VirtualDirectoryHandler.loadVirtualSnapshot(display, trashController.knownTrashDirs, trashController, archiveRepo, homeRepository, externalRootDir ?: appFilesDir, sort, filter, homeRootDirs())

    private fun homeRootDirs(): List<File> = HomeRepository.posixRoots(navigationController.volumes.value, externalRootDir ?: appFilesDir)

    fun refreshHome(force: Boolean = true) {
        scope.launch(Dispatchers.IO) { navigationController.detectVolumes(); homeRepository.refresh(homeRootDirs(), scope, force = force) }
    }

    fun toggleSelect(id: Long) { if (_state.value.rowsStale) return; val cur = _state.value.selectedIds; _state.value = _state.value.copy(selectedIds = if (cur.contains(id)) cur - id else cur + id) }
    fun selectAll() { if (_state.value.rowsStale) return; val s = _state.value.snapshot ?: return; _state.value = _state.value.copy(selectedIds = (0 until s.count).map { s.id(it) }.toSet()) }
    fun clearSelection() { _state.value = _state.value.copy(selectedIds = emptySet()) }
    fun copySelected() = clipboardController.copySelected()
    fun cutSelected() = clipboardController.cutSelected()
    fun cancelClipboard() = clipboardController.cancelClipboard()
    fun pasteClipboard() = clipboardController.pasteClipboard(currentPathBytes, ::childPathBytes)
    /** True when unsaved text is on screen: the viewer asks first and [open] runs only if the text is discarded. */
    fun holdForUnsavedText(open: () -> Unit): Boolean = _state.value.activeDialog is ActiveDialog.TextViewer &&
        textViewerController.holdIfUnsaved { dialogCoordinator.dismissDialog(); open() }
    fun openSearch() = searchController.openSearch(); fun closeSearch() = searchController.closeSearch()
    fun updateSearchQuery(q: String) = searchController.updateSearchQuery(currentPathBytes, q)
    fun openDrawer() = navigationController.openDrawer(); fun closeDrawer() = navigationController.closeDrawer()
    fun navigateToPath(path: String) = loadPath(path.encodeToByteArray())
    /** Takes an added folder off the menu, leaves it where it is open, and gives its access back to Android. */
    fun removeAddedFolder(path: String) {
        navigationController.removeFolder(path)
        tabsController.leaveFolder(path)
        if (TabsController.isInside(currentPathBytes.decodeToString(), path)) loadPath("home:".encodeToByteArray(), recordHistory = false)
        if (TabsController.isInside(dualPane.pane.value.pathBytes.decodeToString(), path)) dualPane.load("home:".encodeToByteArray())
        val resolver = context?.contentResolver ?: return
        resolver.persistedUriPermissions.filter { "saf:${it.uri}" == path }.forEach {
            val read = if (it.isReadPermission) android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION else 0
            val write = if (it.isWritePermission) android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0
            resolver.releasePersistableUriPermission(it.uri, read or write)
        }
    }
    fun selectTab(index: Int) { tabsController.switchTab(index)?.let { loadPath(it.path.encodeToByteArray(), recordHistory = false) } }
    fun openNewTab() = loadPath(tabsController.createNewTab("home:").path.encodeToByteArray(), recordHistory = false)
    fun closeTab(index: Int) { tabsController.closeTab(index)?.let { loadPath(it.path.encodeToByteArray(), recordHistory = false) } }
    fun openArchiveTab(path: String) { tabsController.openTab("zip:$path", File(path).name, recordOpener = true); loadPath("zip:$path".encodeToByteArray(), recordHistory = false) }
    fun openTrashTab() { tabsController.openTab("trash:/", "Trash", recordOpener = true); loadPath("trash:/".encodeToByteArray(), recordHistory = false) }
    fun restoreSelectedTrash() = dialogCoordinator.restoreSelectedTrash(); fun purgeSelectedTrash() = dialogCoordinator.purgeSelectedTrash(); fun emptyTrash() = dialogCoordinator.confirmEmptyTrash()
    private fun showArchiveFolder(archive: String) {
        if (_state.value.isArchive) closeTab(tabsController.activeTabIndex.value)
        if (archive.startsWith("/")) navigateToPath(archive.substringBeforeLast('/').ifEmpty { "/" })
    }
    fun extractCurrentArchive() = dialogCoordinator.extractArchive(_state.value.currentPathDisplay)
    fun openArchiveEntry(itemName: String, password: String? = null, onOpen: (File) -> Unit) {
        val ctrl = archiveController ?: return
        val (arc, entry) = org.leanbitlab.files2.vfs.ArchiveVirtualTree.resolveArchiveAndEntry(_state.value.currentPathDisplay, itemName)
        ctrl.openEntry(
            arc, entry, password,
            onSuccess = { f -> if (_state.value.activeDialog is ActiveDialog.ArchiveEntryPassword) dialogCoordinator.dismissDialog(); onOpen(f) },
            onNeedsPassword = {
                _state.value = _state.value.copy(
                    activeDialog = ActiveDialog.ArchiveEntryPassword(File(arc).name, itemName, if (password != null) "Incorrect password" else null, onOpen),
                )
            },
            onError = ::showTransientNotice,
        )
    }

    fun rowFor(row: Int, snap: DirSnapshot): DecodedRow { val id = snap.id(row); return rowCache.get(id) ?: RowDecoder.decode(row, snap).also { rowCache.put(id, it) } }
    fun setTestState(testState: DirUiState) { _state.value = testState }
    private var noticeJob: Job? = null
    fun showTransientNotice(msg: String) {
        noticeJob?.cancel(); _state.value = _state.value.copy(transientNotice = msg)
        noticeJob = scope.launch { delay(2500); if (_state.value.transientNotice == msg) _state.value = _state.value.copy(transientNotice = null) }
    }
    fun dismissTransientNotice() { noticeJob?.cancel(); _state.value = _state.value.copy(transientNotice = null) }

    private val _themeChoice = MutableStateFlow(uiPrefs?.getString(KEY_THEME_CHOICE, null)?.let { name -> runCatching { ThemeChoice.valueOf(name) }.getOrNull() } ?: ThemeChoice.SYSTEM)
    val themeChoice: StateFlow<ThemeChoice> = _themeChoice.asStateFlow()

    fun setThemeChoice(choice: ThemeChoice) { _themeChoice.value = choice; uiPrefs?.edit()?.putString(KEY_THEME_CHOICE, choice.name)?.apply() }
    override fun close() { rowCache.evictAll(); transferController?.close(); dialogCoordinator.close(); archiveRepo?.clearPreviewCache(); scope.cancel() }

    private companion object {
        const val KEY_VIEW_MODE = "view_mode"; const val KEY_THEME_CHOICE = "theme_choice"
        const val KEY_SHOW_HIDDEN = "default_show_hidden"; const val KEY_DIRS_FIRST = "default_dirs_first"
    }
}
