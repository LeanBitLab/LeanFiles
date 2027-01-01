package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.ui.icons.ArchiveIcon
import org.leanbitlab.files2.ui.icons.BookmarkIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.CopyIcon
import org.leanbitlab.files2.ui.icons.DeleteIcon
import org.leanbitlab.files2.ui.icons.DownIcon
import org.leanbitlab.files2.ui.icons.InfoIcon
import org.leanbitlab.files2.ui.icons.MoveIcon
import org.leanbitlab.files2.ui.icons.RenameIcon
import org.leanbitlab.files2.ui.icons.RetryIcon
import org.leanbitlab.files2.ui.icons.SelectAllIcon
import org.leanbitlab.files2.ui.icons.ShareIcon
import org.leanbitlab.files2.ui.theme.barDp
import org.leanbitlab.files2.ui.theme.FileCategoryColors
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
    onShare: () -> Unit = {},
    canShare: Boolean = false,
    bookmarked: Boolean? = null,
    onToggleBookmark: () -> Unit = {},
    onArchive: () -> Unit = {},
    toOtherPane: Boolean = false,
    isTrash: Boolean = false,
    isArchive: Boolean = false,
    onRestoreSelected: () -> Unit = {},
    onPurgeSelected: () -> Unit = {},
    onExtractSelected: () -> Unit = {},
    path: (@Composable () -> Unit)? = null,
) {
    val colors = LocalPaperInkColors.current
    val extraIcons = (if (selectedCount == 1) 1 else 0) + (if (canShare) 1 else 0) + (if (bookmarked != null) 1 else 0)
    val actionCount = 6 + extraIcons
    val btnSize = if (!isTrash && !isArchive && actionCount >= 7) 36.dp else barDp(40.dp, 36.dp)
    val minWidth = if (isTrash || isArchive) 260.dp else 320.dp
    FloatingBar(horizontalArrangement = Arrangement.SpaceBetween, minFullWidth = minWidth, path = path) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(
                label = "Clear selection",
                buttonSize = btnSize,
                contentColor = FileCategoryColors.closeStroke(colors.isDark),
                onClick = onClearSelection,
            ) {
                CloseIcon(tint = it, size = 20.dp)
            }
            BasicText(
                text = "$selectedCount",
                style = PaperInkType.bodyStrong.copy(color = colors.ink),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        IconAction(label = "Select all", buttonSize = btnSize, onClick = onSelectAll) { SelectAllIcon(tint = it) }
        when {
            isTrash -> {
                IconAction(label = "RESTORE", buttonSize = btnSize, filled = true, onClick = onRestoreSelected) { RetryIcon(tint = it) }
                PillButton(label = "PURGE", destructive = true, icon = { DeleteIcon(tint = it) }, onClick = onPurgeSelected)
            }
            isArchive -> {
                IconAction(label = "EXTRACT", buttonSize = btnSize, filled = true, onClick = onExtractSelected) { ArchiveIcon(tint = it) }
            }
            else -> {
                val infoTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.DOCUMENTS, colors.isDark), colors.isDark)
                val shareTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.APPS, colors.isDark), colors.isDark)
                val renameTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.CODE, colors.isDark), colors.isDark)
                val copyTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.IMAGES, colors.isDark), colors.isDark)
                val moveTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.AUDIO, colors.isDark), colors.isDark)
                val arcTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.ARCHIVES, colors.isDark), colors.isDark)
                val delTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.VIDEO, colors.isDark), colors.isDark)
                if (selectedCount == 1) {
                    IconAction(label = "Info", buttonSize = btnSize, contentColor = infoTint, onClick = onInfo) { InfoIcon(tint = it) }
                }
                if (canShare) {
                    IconAction(label = "Share", buttonSize = btnSize, contentColor = shareTint, onClick = onShare) { ShareIcon(tint = it) }
                }
                if (bookmarked != null) {
                    IconAction(
                        label = if (bookmarked) "Remove bookmark" else "Add bookmark",
                        buttonSize = btnSize,
                        active = bookmarked,
                        contentColor = FileCategoryColors.iconStroke(FileCategoryColors.folderPalette(colors.isDark), colors.isDark),
                        onClick = onToggleBookmark,
                    ) { BookmarkIcon(tint = it, filled = bookmarked) }
                }
                IconAction(label = "Rename", buttonSize = btnSize, contentColor = renameTint, onClick = onRename) { RenameIcon(tint = it) }
                IconAction(
                    label = if (toOtherPane) "Copy to other pane" else "Copy",
                    buttonSize = btnSize,
                    contentColor = copyTint,
                    onClick = onCopy,
                ) { CopyIcon(tint = it) }
                IconAction(
                    label = if (toOtherPane) "Move to other pane" else "Cut",
                    buttonSize = btnSize,
                    contentColor = moveTint,
                    onClick = onMove,
                ) { MoveIcon(tint = it) }
                IconAction(label = "Archive", buttonSize = btnSize, contentColor = arcTint, onClick = onArchive) { ArchiveIcon(tint = it) }
                IconAction(label = "Delete", buttonSize = btnSize, contentColor = delTint, onClick = onDelete) { DeleteIcon(tint = it) }
            }
        }
    }
}


@Composable
fun ClipboardActionBar(
    itemCount: Int,
    isCut: Boolean,
    canPaste: Boolean,
    onPaste: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val verb = if (isCut) "MOVE" else "COPY"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = barDp(6.dp, 3.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(
            label = "Cancel clipboard",
            contentColor = FileCategoryColors.closeStroke(colors.isDark),
            onClick = onCancel,
        ) { CloseIcon(tint = it, size = 18.dp) }
        BasicText(
            text = "$itemCount TO $verb",
            style = PaperInkType.label.copy(color = colors.ink),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        if (canPaste) IconAction(label = "PASTE HERE", filled = true, onClick = onPaste) { DownIcon(tint = it) }
    }
}

@Composable
fun PillButton(
    label: String,
    filled: Boolean = false,
    destructive: Boolean = false,
    icon: (@Composable (Color) -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val pal = when {
        destructive -> FileCategoryColors.paletteFor(FileCategory.VIDEO, colors.isDark)
        filled -> FileCategoryColors.uiAccentPalette(colors.isDark)
        else -> null
    }
    val mod = if (pal != null) {
        Modifier
            .background(pal.bg, PaperInkShapes.pill)
    } else {
        Modifier.background(colors.surfaceRaised, PaperInkShapes.pill)
    }
    Box(
        modifier = Modifier
            .heightIn(min = barDp(40.dp, 32.dp))
            .clip(PaperInkShapes.pill)
            .then(mod)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val fg = pal?.text ?: colors.ink
        if (icon != null) icon(fg) else BasicText(text = label, style = PaperInkType.label.copy(color = fg))
    }
}
