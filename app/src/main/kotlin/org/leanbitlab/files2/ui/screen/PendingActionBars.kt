package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.ArchiveIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.state.ActiveTransferProgress
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.UndoTrashState
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType

/** What the app has to say or is doing. All of it shares one panel on the bar, so the curved feet are there once. */
@Composable
internal fun ColumnScope.BarPanels(
    model: DirScreenModel,
    state: DirUiState,
    undoState: UndoTrashState?,
    transferProgress: ActiveTransferProgress,
    pendingVisible: Boolean,
) {
    Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp).fillMaxWidth().grown()) {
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
        PendingActionBars(model, state, pendingVisible)
    }
}

/** The paste bar and the extract bar. Only one of the two can be staged at a time. */
@Composable
fun PendingActionBars(model: DirScreenModel, state: DirUiState, visible: Boolean) {
    val clip = state.clipboard
    BarSlideVisibility(clip != null && visible) {
        clip?.let {
            ClipboardActionBar(
                itemCount = it.items.size,
                isCut = it.isCut,
                canPaste = !state.isVirtual,
                onPaste = model::pasteClipboard,
                onCancel = model::cancelClipboard,
            )
        }
    }
    BarSlideVisibility(state.pendingExtract != null && visible) {
        ExtractActionBar(
            canExtractHere = state.canExtractHere,
            onExtract = model.dialogCoordinator::extractHere,
            onCancel = model.dialogCoordinator::cancelExtract,
        )
    }
}

@Composable
fun ExtractActionBar(canExtractHere: Boolean, onExtract: () -> Unit, onCancel: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(
            label = "Cancel extract",
            contentColor = FileCategoryColors.closeStroke(colors.isDark),
            onClick = onCancel,
        ) { CloseIcon(tint = it, size = 18.dp) }
        BasicText(
            text = "1 ARCHIVE TO EXTRACT",
            style = PaperInkType.label.copy(color = colors.ink),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        if (canExtractHere) IconAction(label = "EXTRACT HERE", filled = true, onClick = onExtract) { ArchiveIcon(tint = it) }
    }
}
