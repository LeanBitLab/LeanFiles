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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.state.ArchiveUiState
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType
import java.io.File

@Composable
fun ArchiveExtractDialog(
    state: ArchiveUiState,
    onDestChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val archiveName = File(state.extractArchivePath).name

    PaperInkModal(onDismiss = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.ink, PaperInkShapes.dialog)
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            BasicText(
                text = if (state.isOperating) "EXTRACTING ARCHIVE" else "EXTRACT ARCHIVE",
                style = PaperInkType.label.copy(color = colors.ink),
            )
            Spacer(modifier = Modifier.height(14.dp))

            if (state.isOperating) {
                val p = state.progress
                val fraction = if (p.totalBytes > 0) (p.transferredBytes.toFloat() / p.totalBytes).coerceIn(0f, 1f) else 0f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(colors.hairline),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(2.dp)
                            .background(colors.ink),
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val transferredStr = TransferFormatters.formatBytes(p.transferredBytes)
                    val totalStr = if (p.totalBytes > 0) TransferFormatters.formatBytes(p.totalBytes) else "..."
                    BasicText(
                        text = "$transferredStr / $totalStr",
                        style = PaperInkType.meta.copy(color = colors.inkMuted),
                    )
                    BasicText(
                        text = TransferFormatters.formatSpeed(p.holtRate),
                        style = PaperInkType.meta.copy(color = colors.inkMuted),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(
                    text = TransferFormatters.formatEta(p.holtEta, false),
                    style = PaperInkType.meta.copy(color = colors.ink),
                )
                Spacer(modifier = Modifier.height(20.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ExtractActionButton(label = "CANCEL", filled = false, onClick = onCancel)
                }
            } else {
                BasicText(text = "ARCHIVE", style = PaperInkType.meta.copy(color = colors.inkMuted))
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(
                    text = archiveName,
                    style = PaperInkType.body.copy(color = colors.ink),
                )

                Spacer(modifier = Modifier.height(14.dp))
                BasicText(text = "EXTRACT TO", style = PaperInkType.meta.copy(color = colors.inkMuted))
                Spacer(modifier = Modifier.height(6.dp))
                BasicTextField(
                    value = state.extractDestDir,
                    onValueChange = onDestChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .border(1.dp, colors.hairline, PaperInkShapes.button)
                        .background(colors.bg, PaperInkShapes.button)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    textStyle = PaperInkType.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.ink),
                    singleLine = true,
                )

                state.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(12.dp))
                    BasicText(text = err, style = PaperInkType.meta.copy(color = colors.ink))
                }

                Spacer(modifier = Modifier.height(20.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ExtractActionButton(label = "CANCEL", filled = false, onClick = onCancel)
                    Spacer(modifier = Modifier.width(10.dp))
                    ExtractActionButton(label = "EXTRACT", filled = true, onClick = onConfirm)
                }
            }
        }
    }
}

@Composable
private fun ExtractActionButton(label: String, filled: Boolean, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (filled) {
        Modifier.background(colors.inverseBg, PaperInkShapes.button)
    } else {
        Modifier.border(1.dp, colors.hairline, PaperInkShapes.button)
    }
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .then(mod)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp)
            .semantics {
                role = Role.Button
                contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = PaperInkType.label.copy(color = if (filled) colors.inverseInk else colors.ink),
        )
    }
}
