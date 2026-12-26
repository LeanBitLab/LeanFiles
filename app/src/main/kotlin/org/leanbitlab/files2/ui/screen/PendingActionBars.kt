package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.ArchiveIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkElevation
import org.leanbitlab.files2.ui.theme.PaperInkType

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
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .shadow(PaperInkElevation.bar, ClipboardStripShape)
            .clip(ClipboardStripShape)
            .background(colors.surfaceRaised)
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
