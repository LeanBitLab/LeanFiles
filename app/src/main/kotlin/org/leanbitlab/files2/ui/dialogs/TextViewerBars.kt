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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.TextViewerState
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.icons.ChevronRightIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.screen.FloatingBar
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TextViewerTopBar(
    state: TextViewerState,
) {
    val colors = LocalPaperInkColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        val title = if (state.isEditing && state.isModified) "${state.name} *" else state.name
        BasicText(
            text = title,
            style = PaperInkType.label.copy(color = colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val size = TransferFormatters.formatBytes(state.totalBytes)
        val meta = when {
            state.hexMode -> "$size · HEX"
            state.isEditing -> if (state.isModified) "$size · MODIFIED" else "$size · SAVED"
            else -> "$size · UTF-8"
        }
        BasicText(
            text = meta,
            style = PaperInkType.meta.copy(color = colors.inkMuted),
            maxLines = 1,
        )
    }
}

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
    FloatingBar(horizontalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.isEditing) {
                BarPillButton(
                    label = "VIEW",
                    filled = false,
                    onClick = onToggleEdit,
                )
                Spacer(modifier = Modifier.width(8.dp))
                BarPillButton(
                    label = "SAVE",
                    filled = state.isModified,
                    enabled = state.isModified && !state.loading,
                    onClick = onSave,
                )
            } else {
                if (state.canEdit) {
                    BarPillButton(
                        label = "EDIT",
                        filled = false,
                        onClick = onToggleEdit,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                BarPillButton(
                    label = if (state.hexMode) "TEXT" else "HEX",
                    filled = false,
                    enabled = state.error == null,
                    onClick = onToggleHex,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.isEditing) {
                val statusText = if (state.isModified) "MODIFIED" else "SAVED"
                BasicText(
                    text = statusText,
                    style = PaperInkType.meta.copy(color = if (state.isModified) colors.ink else colors.inkMuted),
                    modifier = Modifier.padding(end = 8.dp),
                )
            } else if (state.isPaged) {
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
                Spacer(modifier = Modifier.width(4.dp))
            }
            IconAction(label = "Close viewer", onClick = onDismiss) {
                CloseIcon(tint = it, size = 18.dp)
            }
        }
    }
}

@Composable
private fun BarPillButton(
    label: String,
    filled: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val bg = if (filled) colors.inverseBg else colors.surfaceRaised
    val fg = if (filled) colors.inverseInk else colors.ink
    Box(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(PaperInkShapes.button)
            .alpha(if (enabled) 1f else 0.35f)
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
            .size(40.dp)
            .alpha(if (enabled) 1f else 0.3f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
