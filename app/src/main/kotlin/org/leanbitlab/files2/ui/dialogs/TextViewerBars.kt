package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.TextViewerState
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.icons.ChevronRightIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TextViewerTopBar(
    state: TextViewerState,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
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
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(36.dp)
                .clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            CloseIcon(tint = colors.ink, size = 20.dp)
        }
    }
}

@Composable
fun TextViewerBottomBar(
    state: TextViewerState,
    onToggleHex: () -> Unit,
    onToggleEdit: () -> Unit,
    onSave: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.isEditing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .background(if (state.isModified) colors.inverseBg else colors.surfaceRaised, PaperInkShapes.button)
                        .clickable(enabled = state.isModified && !state.loading, role = Role.Button, onClick = onSave)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    BasicText(
                        text = "SAVE",
                        style = PaperInkType.label.copy(color = if (state.isModified) colors.inverseInk else colors.ink),
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .background(colors.surfaceRaised, PaperInkShapes.button)
                        .clickable(role = Role.Button, onClick = onToggleEdit)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    BasicText(
                        text = "VIEW",
                        style = PaperInkType.label.copy(color = colors.ink),
                    )
                }
            }
            val statusText = if (state.isModified) "MODIFIED" else "SAVED"
            BasicText(
                text = statusText,
                style = PaperInkType.meta.copy(color = if (state.isModified) colors.ink else colors.inkMuted),
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.canEdit) {
                    Box(
                        modifier = Modifier
                            .background(colors.surfaceRaised, PaperInkShapes.button)
                            .clickable(role = Role.Button, onClick = onToggleEdit)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        BasicText(
                            text = "EDIT",
                            style = PaperInkType.label.copy(color = colors.ink),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Box(
                    modifier = Modifier
                        .alpha(if (state.error == null) 1f else 0.3f)
                        .background(colors.surfaceRaised, PaperInkShapes.button)
                        .clickable(enabled = state.error == null, role = Role.Button, onClick = onToggleHex)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    BasicText(
                        text = if (state.hexMode) "TEXT" else "HEX",
                        style = PaperInkType.label.copy(color = colors.ink),
                    )
                }
            }
            if (state.isPaged) {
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
        }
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
