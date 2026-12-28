package org.leanbitlab.files2.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.host.ExternalOpener
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.TransferAccessibilityAnnouncer
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkMotion
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun DirectoryScreen(model: DirScreenModel, onRequestStorageAccess: () -> Unit, onAddFolder: () -> Unit = {}) {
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
    val gridState = rememberLazyGridState()
    val isSelecting = state.selectedIds.isNotEmpty()
    // Two panes on tablets, foldables and phone landscape (PLAN: WindowSizeClass >= Medium or landscape).
    val isDual = LocalConfiguration.current.screenWidthDp >= DUAL_PANE_MIN_WIDTH_DP
    LaunchedEffect(isDual) { model.setDualPane(isDual) }

    // Composed always: the "complete" state arrives after the transfer stops running.
    val view = LocalView.current
    val announcer = remember { TransferAccessibilityAnnouncer() }
    LaunchedEffect(transferProgress) {
        announcer.evaluateAnnouncement(transferProgress)?.let { view.announceForAccessibility(it) }
    }

    BackHandler(enabled = isDrawerOpen || isSelecting || state.isSearchActive || model.canNavigateBack()) {
        when {
            isDrawerOpen -> model.closeDrawer()
            isSelecting -> model.clearSelection()
            state.isSearchActive -> model.closeSearch()
            else -> model.navigateUp()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.bg)) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            TopLocationHeader(
                state = state,
                onRequestStorageAccess = onRequestStorageAccess,
                tabs = tabs,
                activeTabIndex = activeTabIndex,
                onSelectTab = model::selectTab,
                onNewTab = model::openNewTab,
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
                                    when {
                                        totalDragX < -threshold && isDrawerOpen -> model.closeDrawer()
                                        totalDragX < -threshold && activeTabIndex < tabs.lastIndex -> model.selectTab(activeTabIndex + 1)
                                        totalDragX < -threshold && activeTabIndex == tabs.lastIndex -> model.openNewTab()
                                        totalDragX > threshold && activeTabIndex > 0 -> model.selectTab(activeTabIndex - 1)
                                        totalDragX > threshold && activeTabIndex == 0 && !isDrawerOpen -> model.openDrawer()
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
                    !state.isLoading -> EmptyPanel(
                        showHidden = state.showHidden,
                        onShowHidden = model::toggleHidden,
                        isSearchActive = state.isSearchActive,
                        searchQuery = state.searchQuery,
                        onClearSearch = model::closeSearch,
                    )
                    else -> Box(
                        modifier = Modifier.fillMaxSize().padding(20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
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
                BarSlideVisibility(state.transientNotice != null) {
                    state.transientNotice?.let { NoticeSnackbar(message = it, onDismiss = model::dismissTransientNotice) }
                }
                BarSlideVisibility(undoState != null) {
                    undoState?.let { UndoSnackbar(undoState = it, onUndo = model.dialogCoordinator::undoLastTrash) }
                }
                BarSlideVisibility(transferProgress.isRunning || transferProgress.isPaused) {
                    TransferStrip(
                        progress = transferProgress,
                        onPauseResume = {
                            if (transferProgress.isPaused) model.transferController?.resumeQueue()
                            else model.transferController?.pauseQueue()
                        },
                        onCancel = { model.transferController?.cancelJob(transferProgress.jobId) },
                        onExpand = model.dialogCoordinator::openTransferQueue,
                    )
                }
                PendingActionBars(model, state, visible = !isSelecting && !state.isSearchActive)

                if (!state.isHome) {
                    BreadcrumbBar(
                        state = state,
                        onNavigatePath = model::navigateToPath,
                        onNavigateUp = {
                            state.breadcrumbs.getOrNull(state.breadcrumbs.size - 2)?.let(model::navigateToCrumb)
                        },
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
                        val context = LocalContext.current
                        val sharePaths = remember(state.selectedIds, state.snapshot, state.currentPathDisplay) {
                            ExternalOpener.resolveSelectedFilePaths(state, model.homeRepository)
                        }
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
                            canShare = sharePaths.isNotEmpty(),
                            onShare = {
                                if (!ExternalOpener.share(context, sharePaths)) {
                                    model.showTransientNotice("No app can share this file")
                                }
                            },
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
                            onGoHome = { model.navigateToPath("home:") },
                            onToggleHidden = model::toggleHidden,
                            onOpenSearch = model::openSearch,
                            onSetSort = model::setSort,
                            onSetViewMode = model::setViewMode,
                            onNewFolder = model.dialogCoordinator::showNewFolderDialog,
                            onExtractArchive = model::extractCurrentArchive,
                            onEmptyTrash = model::emptyTrash,
                            onAnalyzeHome = {
                                val root = volumes.firstOrNull { it.isAvailable && it.id != "app_private" }?.path ?: "/storage/emulated/0"
                                model.dialogCoordinator.showAnalyzer(root)
                            },
                            onOpenSettings = model.dialogCoordinator::showSettingsDialog,
                        )
                    }
                }
            }
        }

        // A page covers the folder but leaves gaps, such as beside a bar's buttons; taps there must not reach it.
        if (state.activeDialog != null) Box(Modifier.fillMaxSize().pointerInput(Unit) {})

        DirectoryDialogHost(
            model = model,
            state = state,
            conflictPrompt = conflictPrompt,
        )

        AnimatedVisibility(
            visible = isDrawerOpen,
            enter = fadeIn(tween(PaperInkMotion.EnterMs)),
            exit = fadeOut(tween(PaperInkMotion.ExitMs)),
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
                onAddFolder = onAddFolder,
                onClose = model::closeDrawer,
                visibilityScope = this,
            )
        }
    }
}

@Composable
internal fun BarSlideVisibility(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(PaperInkMotion.EnterMs)) + expandVertically(tween(PaperInkMotion.EnterMs)),
        exit = fadeOut(tween(PaperInkMotion.ExitMs)) + shrinkVertically(tween(PaperInkMotion.ExitMs)),
        content = { content() },
    )
}

private const val DUAL_PANE_MIN_WIDTH_DP = 600
