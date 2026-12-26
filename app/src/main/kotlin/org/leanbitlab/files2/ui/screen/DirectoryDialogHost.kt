package org.leanbitlab.files2.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.flow.MutableStateFlow
import org.leanbitlab.files2.host.ExternalOpener
import org.leanbitlab.files2.ui.dialogs.AnalyzerDialog
import org.leanbitlab.files2.ui.dialogs.ArchiveCreateDialog
import org.leanbitlab.files2.ui.dialogs.ArchiveExtractDialog
import org.leanbitlab.files2.ui.dialogs.ArchivePasswordDialog
import org.leanbitlab.files2.ui.dialogs.ArchiveViewerDialog
import org.leanbitlab.files2.ui.dialogs.BatchRenameDialog
import org.leanbitlab.files2.ui.dialogs.ConflictDialog
import org.leanbitlab.files2.ui.dialogs.CrossVolumeDeleteDialog
import org.leanbitlab.files2.ui.dialogs.DeleteConfirmDialog
import org.leanbitlab.files2.ui.dialogs.GeneralSettingsState
import org.leanbitlab.files2.ui.dialogs.GrepDialog
import org.leanbitlab.files2.ui.dialogs.ImageViewerDialog
import org.leanbitlab.files2.ui.dialogs.NewFolderDialog
import org.leanbitlab.files2.ui.dialogs.PropertiesDialog
import org.leanbitlab.files2.ui.dialogs.RenameDialog
import org.leanbitlab.files2.ui.dialogs.SettingsDialog
import org.leanbitlab.files2.ui.dialogs.AudioPlayerDialog
import org.leanbitlab.files2.ui.dialogs.PdfViewerDialog
import org.leanbitlab.files2.ui.dialogs.HtmlViewerDialog
import org.leanbitlab.files2.ui.dialogs.TextViewerDialog
import org.leanbitlab.files2.ui.dialogs.TransferConflictDialog
import org.leanbitlab.files2.ui.dialogs.TrashDialog
import org.leanbitlab.files2.ui.dialogs.VideoPlayerDialog
import org.leanbitlab.files2.ui.state.ActiveDialog
import org.leanbitlab.files2.ui.state.ArchiveUiState
import org.leanbitlab.files2.ui.state.ConflictPrompt
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.PropertiesUiState
import org.leanbitlab.files2.ui.state.TransferConflictResolution

@Composable
fun DirectoryDialogHost(
    model: DirScreenModel,
    state: DirUiState,
    conflictPrompt: ConflictPrompt?,
) {
    val dialogs = model.dialogCoordinator
    val archiveUiState by (model.archiveController?.uiState ?: remember { MutableStateFlow(ArchiveUiState()) }).collectAsState()
    val propertiesUiState by (model.propertiesController?.uiState ?: remember { MutableStateFlow(PropertiesUiState()) }).collectAsState()
    val trashItems by model.trashController.trashItems.collectAsState()
    val transferProgress by model.transferProgress.collectAsState()

    // The search field stays behind a viewer and would still take the typing. Runs before a dialog focuses its own field.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(state.activeDialog != null) { if (state.activeDialog != null) focusManager.clearFocus() }

    when (val diag = state.activeDialog) {
        is ActiveDialog.NewFolder -> NewFolderDialog(
            onDismiss = dialogs::dismissDialog,
            onConfirm = dialogs::createDirectory,
        )
        is ActiveDialog.Rename -> RenameDialog(
            initialName = diag.currentName,
            onDismiss = dialogs::dismissDialog,
            onConfirm = dialogs::renameEntry,
        )
        is ActiveDialog.BatchRename -> BatchRenameDialog(
            sources = diag.sources,
            existingLower = diag.existingLower,
            onDismiss = dialogs::dismissDialog,
            onConfirm = dialogs::batchRename,
        )
        is ActiveDialog.Delete -> DeleteConfirmDialog(
            count = diag.count,
            onDismiss = dialogs::dismissDialog,
            onConfirm = { diag.onConfirm?.let { it() } ?: dialogs.deleteSelected() },
        )
        is ActiveDialog.CrossVolumeDelete -> CrossVolumeDeleteDialog(
            count = diag.items.size,
            onDismiss = dialogs::cancelCrossVolumeDelete,
            onConfirm = dialogs::confirmCrossVolumeDelete,
        )
        is ActiveDialog.TrashInspector -> TrashDialog(
            items = trashItems,
            onRestore = dialogs::restoreTrashItem,
            onPurge = dialogs::confirmPurgeTrashItem,
            onEmptyAll = dialogs::confirmEmptyTrash,
            onDismiss = dialogs::dismissDialog,
        )
        is ActiveDialog.Conflict -> ConflictDialog(
            existingPath = diag.existingPath,
            onReplace = diag.onReplace,
            onKeepBoth = diag.onKeepBoth,
            onCancel = diag.onCancel,
        )
        is ActiveDialog.TransferQueue -> {
            val items by produceState(emptyList(), transferProgress) {
                value = withContext(Dispatchers.IO) { model.transferController?.getAllActiveItems().orEmpty() }
            }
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
                onDismiss = dialogs::dismissDialog,
            )
        }
        is ActiveDialog.Properties -> PropertiesDialog(
            state = propertiesUiState,
            onDismiss = dialogs::dismissDialog,
        )
        is ActiveDialog.ArchiveCreate -> {
            val created = {
                dialogs.dismissDialog()
                model.reloadAfterMutation()
            }
            val existing = archiveUiState.existingDest
            if (existing != null) {
                ConflictDialog(
                    existingPath = existing,
                    onReplace = { model.archiveController?.confirmCreate(created, replace = true) },
                    onKeepBoth = { model.archiveController?.createKeepingBoth(created) },
                    onCancel = { model.archiveController?.cancelReplace() },
                )
            } else {
                ArchiveCreateDialog(
                    state = archiveUiState,
                    onNameChange = { model.archiveController?.updateCreateName(it) },
                    onSelectFormat = { model.archiveController?.selectCreateFormat(it) },
                    onSelectLevel = { model.archiveController?.selectCreateLevel(it) },
                    onPasswordChange = { model.archiveController?.updateCreatePassword(it) },
                    onConfirm = { model.archiveController?.confirmCreate(created) },
                    onCancel = dialogs::dismissDialog,
                )
            }
        }
        is ActiveDialog.ArchiveExtract -> ArchiveExtractDialog(
            state = archiveUiState,
            onPasswordChange = { model.archiveController?.updateExtractPassword(it) },
            onUnlockExtract = { model.archiveController?.retryExtractWithPassword() },
            onCancel = dialogs::dismissDialog,
        )
        is ActiveDialog.ArchiveViewer -> ArchiveViewerDialog(
            state = archiveUiState,
            onExtractAll = { dialogs.stageExtract(archiveUiState.viewerArchivePath) },
            onDismiss = dialogs::dismissDialog,
        )
        is ActiveDialog.ArchiveEntryPassword -> ArchivePasswordDialog(
            archiveName = diag.archiveName,
            entryName = diag.itemName,
            errorMessage = diag.errorMessage,
            onDismiss = dialogs::dismissDialog,
            onUnlock = { pw -> model.openArchiveEntry(diag.itemName, password = pw, onOpen = diag.onOpen) },
        )
        is ActiveDialog.ImageViewer -> {
            model.imageViewerController?.let { c ->
                val imgState by c.state.collectAsState()
                ImageViewerDialog(state = imgState, controller = c, onDismiss = dialogs::dismissDialog)
            }
        }
        is ActiveDialog.VideoViewer -> {
            model.videoPlayerController?.let { c ->
                val videoState by c.state.collectAsState()
                VideoPlayerDialog(state = videoState, controller = c, onDismiss = dialogs::dismissDialog)
            }
        }
        is ActiveDialog.AudioPlayer -> {
            model.audioPlayerController?.let { c ->
                val audioState by c.state.collectAsState()
                AudioPlayerDialog(state = audioState, controller = c, onDismiss = dialogs::dismissDialog)
            }
        }
        is ActiveDialog.TextViewer -> {
            val c = model.textViewerController
            val textState by c.state.collectAsState()
            TextViewerDialog(state = textState, controller = c, onDismiss = dialogs::dismissTextViewer)
        }
        is ActiveDialog.HtmlViewer -> {
            val context = LocalContext.current
            val c = model.htmlViewerController
            val htmlState by c.state.collectAsState()
            HtmlViewerDialog(
                state = htmlState,
                controller = c,
                onViewSource = { dialogs.showTextViewerDialog(htmlState.path) },
                onOpenExternal = {
                    if (!ExternalOpener.open(context, htmlState.path)) {
                        model.showTransientNotice("No app can open this file")
                    }
                },
                onDismiss = dialogs::dismissDialog,
            )
        }
        is ActiveDialog.PdfViewer -> {
            model.pdfViewerController?.let { c ->
                val pdfState by c.state.collectAsState()
                PdfViewerDialog(state = pdfState, controller = c, onDismiss = dialogs::dismissDialog)
            }
        }
        ActiveDialog.Grep -> {
            val c = model.grepController
            val grepState by c.state.collectAsState()
            GrepDialog(
                state = grepState,
                controller = c,
                onOpenHit = { hit -> dialogs.openGrepHit(hit.path, hit.offset, hit.line) },
                onDismiss = dialogs::dismissDialog,
            )
        }
        ActiveDialog.Analyzer -> {
            val c = model.analyzerController
            val analyzerState by c.state.collectAsState()
            AnalyzerDialog(
                state = analyzerState,
                controller = c,
                onReveal = { path ->
                    dialogs.dismissDialog()
                    model.navigateToPath(path.substringBeforeLast('/').ifEmpty { "/" })
                },
                onOpenFolder = { path ->
                    dialogs.dismissDialog()
                    model.navigateToPath(path)
                },
                onDismiss = dialogs::dismissDialog,
            )
        }
        ActiveDialog.Settings -> {
            val themeChoice by model.themeChoice.collectAsState()
            val trashRetention by model.trashController.retention.collectAsState()
            SettingsDialog(
                themeChoice = themeChoice,
                onThemeSelect = model::setThemeChoice,
                onDismiss = dialogs::dismissDialog,
                generalSettings = GeneralSettingsState(
                    viewMode = state.viewMode,
                    sortField = state.sortField,
                    showHidden = state.showHidden,
                    dirsFirst = state.dirsFirst,
                    trashRetention = trashRetention,
                ),
                onSelectViewMode = model::setViewMode,
                onSelectSortField = { field -> model.setSort(field, state.sortDesc) },
                onToggleShowHidden = model::toggleHidden,
                onToggleDirsFirst = model::toggleDirsFirst,
                onClearThumbnailCache = model::clearThumbnailCache,
                onSelectTrashRetention = model.trashController::setRetention,
            )
        }
        null -> {}
    }

    conflictPrompt?.let { prompt ->
        TransferConflictDialog(
            item = prompt.item,
            allowReplace = prompt.allowReplace,
            onResolve = { res, applyToAll -> prompt.onResolve(res, applyToAll) },
            onDismiss = { prompt.onResolve(TransferConflictResolution.SKIP, false) },
        )
    }
}
