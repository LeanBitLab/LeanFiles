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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.data.model.ImageFormats
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.EntryFlag
import org.leanbitlab.files2.ui.state.TransferAccessibilityAnnouncer
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun DirectoryScreen(model: DirScreenModel, onRequestStorageAccess: () -> Unit) {
    val state by model.state.collectAsState()
    val undoState by model.trashController.undoState.collectAsState()
    val isDrawerOpen by model.navigationController.isDrawerOpen.collectAsState()
    val volumes by model.navigationController.volumes.collectAsState()
    val bookmarks by model.navigationController.bookmarks.collectAsState()
    val tabs by model.tabsController.tabs.collectAsState()
    val activeTabIndex by model.tabsController.activeTabIndex.collectAsState()
    val transferProgress by model.transferProgress.collectAsState()
    val conflictPrompt by model.transferConflictPrompt.collectAsState()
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
                onOpenTrash = model.dialogCoordinator::openTrashInspector,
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
                                            model.dialogCoordinator.showArchiveViewerDialog(if (cur == "/") "/${item.name}" else "$cur/${item.name}")
                                        } else if (ImageFormats.isImageFilename(item.name)) {
                                            val cur = state.currentPathDisplay
                                            model.dialogCoordinator.showImageViewerDialog(if (cur == "/") "/${item.name}" else "$cur/${item.name}")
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
                UndoSnackbar(undoState = uState, onUndo = model.dialogCoordinator::undoLastTrash)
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
                    onExpand = model.dialogCoordinator::openTransferQueue,
                )
            }

            when {
                isSelecting -> SelectionActionBar(
                    selectedCount = state.selectedIds.size,
                    onClearSelection = model::clearSelection,
                    onSelectAll = model::selectAll,
                    onRename = model.dialogCoordinator::showRenameDialog,
                    onCopy = model::copySelected,
                    onMove = model::cutSelected,
                    onDelete = model.dialogCoordinator::showDeleteDialog,
                    onInfo = model.dialogCoordinator::showPropertiesDialog,
                    onArchive = model.dialogCoordinator::showArchiveCreateDialog,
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
                    onNewFolder = model.dialogCoordinator::showNewFolderDialog,
                    onOpenSearch = model::openSearch,
                )
            }
        }

        DirectoryDialogHost(
            model = model,
            state = state,
            conflictPrompt = conflictPrompt,
        )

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
                onOpenTrash = model.dialogCoordinator::openTrashInspector,
                onClose = model::closeDrawer,
            )
        }
    }
}
