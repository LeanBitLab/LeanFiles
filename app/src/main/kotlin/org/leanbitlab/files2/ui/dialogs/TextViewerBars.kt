package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.TextViewerState
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.icons.ChevronRightIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.screen.FloatingBar
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.theme.CategoryPalette
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkDisabledAlpha
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TextViewerBottomBar(
    state: TextViewerState,
    onDismiss: () -> Unit,
    onToggleHex: () -> Unit,
    onToggleEdit: () -> Unit,
    onSave: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val title = if (state.isEditing && state.isModified) "${state.name} *" else state.name
    val size = TransferFormatters.formatBytes(state.totalBytes)
    val meta = when {
        state.hexMode -> "$size · HEX"
        state.isEditing -> if (state.isModified) "$size · MODIFIED" else "$size · SAVED"
        else -> "$size · UTF-8"
    }
    val editPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val savePal = FileCategoryColors.paletteFor(FileCategory.IMAGES, colors.isDark)
    val hexPal = FileCategoryColors.paletteFor(FileCategory.ARCHIVES, colors.isDark)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = title,
                style = PaperInkType.label.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            BasicText(
                text = meta,
                style = PaperInkType.meta.copy(color = colors.inkMuted),
                maxLines = 1,
            )
        }
        FloatingBar(horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.isEditing) {
                    BarPillButton(label = "VIEW", palette = editPal, active = false, onClick = onToggleEdit)
                    Spacer(modifier = Modifier.width(8.dp))
                    BarPillButton(
                        label = "SAVE",
                        palette = savePal,
                        active = state.isModified,
                        enabled = state.isModified && !state.loading,
                        onClick = onSave,
                    )
                } else {
                    if (state.canEdit) {
                        BarPillButton(label = "EDIT", palette = editPal, active = true, onClick = onToggleEdit)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    BarPillButton(
                        label = if (state.hexMode) "TEXT" else "HEX",
                        palette = hexPal,
                        active = state.hexMode,
                        enabled = state.error == null,
                        onClick = onToggleHex,
                    )
                }
            }
            if (!state.isEditing && state.isPaged) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PageButton(enabled = state.hasPrev && !state.loading, onClick = onPrev) {
                        ChevronLeftIcon(tint = colors.ink, iconSize = 22.dp)
                    }
                    val end = state.pageOffset + state.pageLength
                    val pct = if (state.totalBytes > 0L) (end * 100 / state.totalBytes).toInt() else 100
                    BasicText(
                        text = "$pct%",
                        style = PaperInkType.meta.copy(color = colors.inkMuted),
                    )
                    PageButton(enabled = state.hasNext && !state.loading, onClick = onNext) {
                        ChevronRightIcon(tint = colors.ink, iconSize = 22.dp)
                    }
                }
            }
            IconAction(
                label = "Close viewer",
                contentColor = FileCategoryColors.closeStroke(colors.isDark),
                onClick = onDismiss,
            ) {
                CloseIcon(tint = it, size = 18.dp)
            }
        }
    }
}

@Composable
private fun BarPillButton(
    label: String,
    palette: CategoryPalette,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val activeBg = lerp(palette.bg, palette.border, if (colors.isDark) 0.24f else 0.20f)
    val bg = if (active) activeBg else colors.surfaceRaised
    val fg = if (active) palette.text else colors.ink
    Box(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(PaperInkShapes.button)
            .alpha(if (enabled) 1f else PaperInkDisabledAlpha)
            .background(bg, PaperInkShapes.button)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text = label, style = PaperInkType.label.copy(color = fg))
    }
}

@Composable
private fun PageButton(enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .alpha(if (enabled) 1f else PaperInkDisabledAlpha)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
