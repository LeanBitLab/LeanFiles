package org.leanbitlab.files2.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.leanbitlab.files2.ui.state.DirScreenModel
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
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val isSelecting = state.selectedIds.isNotEmpty()
    // Two panes on tablets, foldables and phone landscape (PLAN: WindowSizeClass >= Medium or landscape).
    val isDual = LocalConfiguration.current.screenWidthDp >= DUAL_PANE_MIN_WIDTH_DP
    LaunchedEffect(isDual) { model.setDualPane(isDual) }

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

    Box(modifier = Modifier.fillMaxSize().background(colors.bg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            TopLocationHeader(
                state = state,
                onRequestStorageAccess = onRequestStorageAccess,
                onOpenDrawer = model::openDrawer,
                tabs = tabs,
                activeTabIndex = activeTabIndex,
                onSelectTab = model::selectTab,
                onCloseTab = model::closeTab,
                onNewTab = model::openNewTab,
                onOpenSearch = model::openSearch,
                onSearchQueryChange = model::updateSearchQuery,
                onCloseSearch = model::closeSearch,
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(tabs.size, activeTabIndex, isDual, isDrawerOpen) {
                        if (!isDual) {
                            var totalDragX = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { totalDragX = 0f },
                                onDragEnd = {
                                    val threshold = 100f
                                    if (totalDragX < -threshold) {
                                        if (isDrawerOpen) {
                                            model.closeDrawer()
                                        } else if (activeTabIndex < tabs.lastIndex) {
                                            model.selectTab(activeTabIndex + 1)
                                        } else if (activeTabIndex == tabs.lastIndex) {
                                            model.openNewTab()
                                        }
                                    } else if (totalDragX > threshold) {
                                        if (activeTabIndex > 0) {
                                            model.selectTab(activeTabIndex - 1)
                                        } else if (activeTabIndex == 0 && !isDrawerOpen) {
                                            model.openDrawer()
                                        }
                                    }
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    change.consume()
                                    totalDragX += dragAmount
                                },
                            )
                        }
                    },
            ) {
            val snap = state.snapshot
            val error = state.errorMessage
            val homeOverview by model.homeRepository.overview.collectAsState()
            val body: @Composable () -> Unit = {
                when {
                    state.isHome -> HomePage(
                        overview = homeOverview,
                        volumes = volumes,
                        bookmarks = bookmarks,
                        rootPath = volumes.firstOrNull { it.isAvailable }?.path ?: "/storage/emulated/0",
                        onOpenCategory = { cat -> model.navigateToPath("home:cat/${cat.routeKey}") },
                        onOpenPath = model::navigateToPath,
                    )
                    error != null -> ErrorPanel(message = error, onRetry = model::reload)
                    snap != null && snap.count > 0 -> DirectoryListing(model, state, snap, listState, gridState)
                    !state.isLoading -> EmptyPanel(showHidden = state.showHidden, onShowHidden = model::toggleHidden)
                    else -> Box(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                        BasicText("READING DIRECTORY", style = PaperInkType.label.copy(color = colors.inkMuted))
                    }
                }
            }
                if (isDual) DualPaneBody(model, state.breadcrumbs, body) else body()
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding(),
            ) {
                state.transientNotice?.let { notice ->
                    NoticeSnackbar(message = notice, onDismiss = model::dismissTransientNotice)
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

                val clip = state.clipboard
                if (clip != null && !isSelecting && !state.isSearchActive) {
                    ClipboardActionBar(
                        itemCount = clip.items.size,
                        isCut = clip.isCut,
                        onPaste = model::pasteClipboard,
                        onCancel = model::cancelClipboard,
                    )
                }

                when {
                    state.isSearchActive && !isSelecting -> {
                        SearchStrip(
                            query = state.searchQuery,
                            onQueryChange = model::updateSearchQuery,
                            onClose = model::closeSearch,
                        )
                    }
                    isSelecting -> {
                        SelectionActionBar(
                            selectedCount = state.selectedIds.size,
                            onClearSelection = model::clearSelection,
                            onSelectAll = model::selectAll,
                            onRename = model.dialogCoordinator::showRenameDialog,
                            onCopy = { if (isDual) model.transferToOtherPane(isCut = false) else model.copySelected() },
                            onMove = { if (isDual) model.transferToOtherPane(isCut = true) else model.cutSelected() },
                            toOtherPane = isDual,
                            onDelete = model.dialogCoordinator::showDeleteDialog,
                            onInfo = model.dialogCoordinator::showPropertiesDialog,
                            onArchive = model.dialogCoordinator::showArchiveCreateDialog,
                            isTrash = state.isTrash,
                            isArchive = state.isArchive,
                            onRestoreSelected = model::restoreSelectedTrash,
                            onPurgeSelected = model::purgeSelectedTrash,
                            onExtractSelected = model::extractCurrentArchive,
                        )
                    }
                    else -> {
                        BottomActionBar(
                            state = state,
                            onOpenDrawer = model::openDrawer,
                            canCloseTab = tabs.size > 1,
                            onCloseTab = { model.closeTab(activeTabIndex) },
                            onToggleHidden = model::toggleHidden,
                            onOpenSearch = model::openSearch,
                            onSetSort = model::setSort,
                            onSetViewMode = model::setViewMode,
                            onNewFolder = model.dialogCoordinator::showNewFolderDialog,
                            onExtractArchive = model::extractCurrentArchive,
                            onEmptyTrash = model::emptyTrash,
                        )
                    }
                }
            }
        }

        DirectoryDialogHost(
            model = model,
            state = state,
            conflictPrompt = conflictPrompt,
        )

        AnimatedVisibility(
            visible = isDrawerOpen,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140)),
        ) {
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
                onOpenTrash = { model.openTrashTab(); model.closeDrawer() },
                onAnalyze = { model.dialogCoordinator.showAnalyzer(state.currentPathDisplay) },
                onFindInFiles = { model.dialogCoordinator.showGrep(state.currentPathDisplay) },
                onOpenSettings = model.dialogCoordinator::showSettingsDialog,
                onClose = model::closeDrawer,
            )
        }
    }
}

private const val DUAL_PANE_MIN_WIDTH_DP = 600
