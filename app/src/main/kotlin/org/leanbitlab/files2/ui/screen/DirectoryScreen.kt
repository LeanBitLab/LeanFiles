package org.leanbitlab.files2.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.data.model.ImageFormats
import org.leanbitlab.files2.ui.dialogs.ArchiveCreateDialog
import org.leanbitlab.files2.ui.dialogs.ArchiveExtractDialog
import org.leanbitlab.files2.ui.dialogs.ArchiveViewerDialog
import org.leanbitlab.files2.ui.dialogs.ConflictDialog
import org.leanbitlab.files2.ui.dialogs.DeleteConfirmDialog
import org.leanbitlab.files2.ui.dialogs.ImageViewerDialog
import org.leanbitlab.files2.ui.dialogs.NewFolderDialog
import org.leanbitlab.files2.ui.dialogs.PropertiesDialog
import org.leanbitlab.files2.ui.dialogs.RenameDialog
import org.leanbitlab.files2.ui.dialogs.TransferConflictDialog
import org.leanbitlab.files2.ui.dialogs.TrashDialog
import org.leanbitlab.files2.ui.state.ActiveDialog
import org.leanbitlab.files2.ui.state.ActiveTransferProgress
import org.leanbitlab.files2.ui.state.ArchiveUiState
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.EntryFlag
import org.leanbitlab.files2.ui.state.PropertiesUiState
import org.leanbitlab.files2.ui.state.TransferAccessibilityAnnouncer
import org.leanbitlab.files2.ui.state.TransferConflictResolution
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun DirectoryScreen(model: DirScreenModel, onRequestStorageAccess: () -> Unit) {
    val state by model.state.collectAsState()
    val undoState by model.trashController.undoState.collectAsState()
    val trashItems by model.trashController.trashItems.collectAsState()
    val isDrawerOpen by model.navigationController.isDrawerOpen.collectAsState()
    val volumes by model.navigationController.volumes.collectAsState()
    val bookmarks by model.navigationController.bookmarks.collectAsState()
    val tabs by model.tabsController.tabs.collectAsState()
    val activeTabIndex by model.tabsController.activeTabIndex.collectAsState()
    val transferProgress by model.transferProgress.collectAsState()
    val conflictPrompt by model.transferConflictPrompt.collectAsState()
    val propertiesUiState by (model.propertiesController?.uiState ?: remember { MutableStateFlow(PropertiesUiState()) }).collectAsState()
    val archiveUiState by (model.archiveController?.uiState ?: remember { MutableStateFlow(ArchiveUiState()) }).collectAsState()
    val colors = LocalPaperInkColors.current
    val listState = rememberLazyListState()
    val isSelecting = state.selectedIds.isNotEmpty()

    if (transferProgress.isRunning || transferProgress.isPaused) {
        val view = LocalView.current
        val announcer = remember { TransferAccessibilityAnnouncer() }
        LaunchedEffect(transferProgress) {
            announcer.evaluateAnnouncement(transferProgress)?.let { message ->
                view.announceForAccessibility(message)
            }
        }
    }

    BackHandler(enabled = isDrawerOpen || isSelecting || state.isSearchActive || state.breadcrumbs.size > 1) {
        when {
            isDrawerOpen -> model.closeDrawer()
            isSelecting -> model.clearSelection()
            state.isSearchActive -> model.closeSearch()
            else -> model.navigateUp()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .safeDrawingPadding(),
        ) {
            TopLocationHeader(
                state = state,
                onRequestStorageAccess = onRequestStorageAccess,
                onOpenTrash = model::openTrashInspector,
                onOpenDrawer = model::openDrawer,
                tabs = tabs,
                activeTabIndex = activeTabIndex,
                onSelectTab = model::selectTab,
                onCloseTab = model::closeTab,
                onCycleSort = model::cycleSort,
            )

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val snap = state.snapshot
                when {
                    state.errorMessage != null -> ErrorPanel(message = state.errorMessage!!, onRetry = model::reload)
                    snap != null && snap.count > 0 -> {
                        val permRev = snap.permRev
                        LazyColumn(modifier = Modifier.fillMaxSize(), state = listState) {
                            items(
                                count = snap.count,
                                key = { row -> snap.id(row) },
                                contentType = { row -> if ((snap.entryFlags(row) and EntryFlag.IS_DIR) != 0) 0 else 1 },
                            ) { row ->
                                val item = model.rowFor(row, snap)
                                DirectoryRow(
                                    item = item,
                                    permRev = permRev,
                                    isSelected = state.selectedIds.contains(item.id),
                                    onClick = {
                                        if (isSelecting) model.toggleSelect(item.id)
                                        else if (item.isDir) model.openDirectory(row)
                                        else if (ArchiveFormat.fromPath(item.name) != null) {
                                            val cur = state.currentPathDisplay
                                            model.showArchiveViewerDialog(if (cur == "/") "/${item.name}" else "$cur/${item.name}")
                                        } else if (ImageFormats.isImageFilename(item.name)) {
                                            val cur = state.currentPathDisplay
                                            model.showImageViewerDialog(if (cur == "/") "/${item.name}" else "$cur/${item.name}")
                                        }
                                    },
                                    onLongClick = { model.toggleSelect(item.id) },
                                )
                            }
                        }
                    }
                    !state.isLoading -> EmptyPanel(showHidden = state.showHidden, onShowHidden = model::toggleHidden)
                    else -> Box(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                        BasicText("READING DIRECTORY", style = PaperInkType.label.copy(color = colors.inkMuted))
                    }
                }
            }

            undoState?.let { uState ->
                UndoSnackbar(
                    undoState = uState,
                    onUndo = model::undoLastTrash,
                )
            }

            if (transferProgress.isRunning || transferProgress.isPaused) {
                TransferStrip(
                    progress = transferProgress,
                    onPauseResume = {
                        if (transferProgress.isPaused) model.transferController?.resumeQueue()
                        else model.transferController?.pauseQueue()
                    },
                    onCancel = {
                        model.transferController?.cancelJob(transferProgress.jobId)
                    },
                    onExpand = model::openTransferQueue,
                )
            }

            when {
                isSelecting -> SelectionActionBar(
                    selectedCount = state.selectedIds.size,
                    onClearSelection = model::clearSelection,
                    onSelectAll = model::selectAll,
                    onRename = model::showRenameDialog,
                    onCopy = model::copySelected,
                    onMove = model::cutSelected,
                    onDelete = model::showDeleteDialog,
                    onInfo = model::showPropertiesDialog,
                    onArchive = model::showArchiveCreateDialog,
                )
                state.isSearchActive -> SearchActionBar(
                    query = state.searchQuery,
                    onQueryChange = model::updateSearchQuery,
                    onClose = model::closeSearch,
                )
                state.clipboard != null -> ClipboardActionBar(
                    itemCount = state.clipboard!!.items.size,
                    isCut = state.clipboard!!.isCut,
                    onPaste = model::pasteClipboard,
                    onCancel = model::cancelClipboard,
                )
                else -> BottomActionBar(
                    state = state,
                    onNavigateUp = { model.navigateUp() },
                    onSelectCrumb = model::navigateToCrumb,
                    onToggleHidden = model::toggleHidden,
                    onCycleSort = model::cycleSort,
                    onNewFolder = model::showNewFolderDialog,
                    onOpenSearch = model::openSearch,
                )
            }
        }

        when (val diag = state.activeDialog) {
            is ActiveDialog.NewFolder -> NewFolderDialog(onDismiss = model::dismissDialog, onConfirm = model::createDirectory)
            is ActiveDialog.Rename -> RenameDialog(initialName = diag.currentName, onDismiss = model::dismissDialog, onConfirm = model::renameEntry)
            is ActiveDialog.Delete -> DeleteConfirmDialog(count = diag.count, onDismiss = model::dismissDialog, onConfirm = model::deleteSelected)
            is ActiveDialog.TrashInspector -> TrashDialog(
                items = trashItems,
                onRestore = model::restoreTrashItem,
                onPurge = model::purgeTrashItem,
                onEmptyAll = model::emptyTrash,
                onDismiss = model::dismissDialog,
            )
            is ActiveDialog.Conflict -> ConflictDialog(
                existingPath = diag.existingPath,
                onReplace = diag.onReplace,
                onKeepBoth = diag.onKeepBoth,
                onCancel = diag.onCancel,
            )
            is ActiveDialog.TransferQueue -> {
                val items = model.transferController?.getAllActiveItems() ?: emptyList()
                val isPaused = transferProgress.isPaused
                TransferQueueSheet(
                    items = items,
                    isPaused = isPaused,
                    onPauseResumeAll = {
                        if (isPaused) model.transferController?.resumeQueue()
                        else model.transferController?.pauseQueue()
                    },
                    onRetryItem = { itemId ->
                        model.transferController?.retryFailedItem(itemId)
                    },
                    onDismiss = model::dismissDialog,
                )
            }
            is ActiveDialog.Properties -> PropertiesDialog(
                state = propertiesUiState,
                onDismiss = model::dismissDialog,
            )
            is ActiveDialog.ArchiveCreate -> ArchiveCreateDialog(
                state = archiveUiState,
                onNameChange = { model.archiveController?.updateCreateName(it) },
                onSelectFormat = { model.archiveController?.selectCreateFormat(it) },
                onSelectLevel = { model.archiveController?.selectCreateLevel(it) },
                onConfirm = { model.archiveController?.confirmCreate(onSuccess = model::reload) },
                onCancel = model::dismissDialog,
            )
            is ActiveDialog.ArchiveExtract -> ArchiveExtractDialog(
                state = archiveUiState,
                onDestChange = { model.archiveController?.updateExtractDest(it) },
                onConfirm = { model.archiveController?.confirmExtract(onSuccess = model::reload) },
                onCancel = model::dismissDialog,
            )
            is ActiveDialog.ArchiveViewer -> ArchiveViewerDialog(
                state = archiveUiState,
                onExtractAll = { model.showArchiveExtractDialog(archiveUiState.viewerArchivePath) },
                onDismiss = model::dismissDialog,
            )
            is ActiveDialog.ImageViewer -> {
                model.imageViewerController?.let { c ->
                    val imgState by c.state.collectAsState()
                    ImageViewerDialog(state = imgState, controller = c, onDismiss = model::dismissDialog)
                }
            }
            null -> {}
        }

        conflictPrompt?.let { prompt ->
            TransferConflictDialog(
                item = prompt.item,
                onResolve = { res, applyToAll -> prompt.onResolve(res, applyToAll) },
                onDismiss = { prompt.onResolve(TransferConflictResolution.SKIP, false) },
            )
        }

        if (isDrawerOpen) {
            NavigationDrawer(
                volumes = volumes,
                bookmarks = bookmarks,
                tabs = tabs,
                activeTabIndex = activeTabIndex,
                currentPath = state.currentPathDisplay,
                onNavigateToPath = model::navigateToPath,
                onSelectTab = model::selectTab,
                onCloseTab = model::closeTab,
                onNewTab = model::openNewTab,
                onOpenTrash = model::openTrashInspector,
                onClose = model::closeDrawer,
            )
        }
    }
}
