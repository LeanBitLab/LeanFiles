package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.ArchiveIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.CopyIcon
import org.leanbitlab.files2.ui.icons.DeleteIcon
import org.leanbitlab.files2.ui.icons.InfoIcon
import org.leanbitlab.files2.ui.icons.MoveIcon
import org.leanbitlab.files2.ui.icons.RenameIcon
import org.leanbitlab.files2.ui.icons.SelectAllIcon
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun SelectionActionBar(
    selectedCount: Int,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onInfo: () -> Unit = {},
    onArchive: () -> Unit = {},
    toOtherPane: Boolean = false,
    isTrash: Boolean = false,
    isArchive: Boolean = false,
    onRestoreSelected: () -> Unit = {},
    onPurgeSelected: () -> Unit = {},
    onExtractSelected: () -> Unit = {},
) {
    val colors = LocalPaperInkColors.current
    FloatingBar {
        IconAction(label = "Clear selection", onClick = onClearSelection) { CloseIcon(tint = it, size = 20.dp) }
        BasicText(
            text = "$selectedCount",
            style = PaperInkType.bodyStrong.copy(color = colors.ink),
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction(label = "Select all", onClick = onSelectAll) { SelectAllIcon(tint = it) }
            when {
                isTrash -> {
                    PillButton(label = "RESTORE", filled = true, onClick = onRestoreSelected)
                    PillButton(label = "PURGE", onClick = onPurgeSelected)
                }
                isArchive -> {
                    PillButton(label = "EXTRACT", filled = true, onClick = onExtractSelected)
                }
                else -> {
                    if (selectedCount == 1) IconAction(label = "Info", onClick = onInfo) { InfoIcon(tint = it) }
                    IconAction(label = "Rename", onClick = onRename) { RenameIcon(tint = it) }
                    IconAction(label = if (toOtherPane) "Copy to other pane" else "Copy", onClick = onCopy) { CopyIcon(tint = it) }
                    IconAction(label = if (toOtherPane) "Move to other pane" else "Cut", onClick = onMove) { MoveIcon(tint = it) }
                    IconAction(label = "Archive", onClick = onArchive) { ArchiveIcon(tint = it) }
                    IconAction(label = "Delete", onClick = onDelete) { DeleteIcon(tint = it) }
                }
            }
        }
    }
}

private val ClipboardStripShape = RoundedCornerShape(12.dp)

@Composable
fun ClipboardActionBar(
    itemCount: Int,
    isCut: Boolean,
    onPaste: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val verb = if (isCut) "MOVE" else "COPY"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .shadow(4.dp, ClipboardStripShape)
            .clip(ClipboardStripShape)
            .background(colors.surfaceRaised)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(label = "Cancel clipboard", onClick = onCancel) { CloseIcon(tint = it, size = 18.dp) }
        BasicText(
            text = "$itemCount TO $verb",
            style = PaperInkType.label.copy(color = colors.ink),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        PillButton(label = "PASTE HERE", filled = true, onClick = onPaste)
    }
}

@Composable
fun PillButton(label: String, filled: Boolean = false, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (filled) {
        Modifier.background(colors.inverseBg, PaperInkShapes.pill)
    } else {
        Modifier.background(colors.surface, PaperInkShapes.pill)
    }
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(PaperInkShapes.pill)
            .then(mod)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = PaperInkType.label.copy(color = if (filled) colors.inverseInk else colors.ink),
        )
    }
}
