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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import org.leanbitlab.files2.ui.icons.FolderIcon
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
    var folderMenuOpen by remember { mutableStateOf(false) }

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        text = TransferFormatters.formatEta(p.holtEta, false),
                        style = PaperInkType.meta.copy(color = colors.ink),
                    )
                    if (p.processedEntries > 0) {
                        BasicText(
                            text = "${p.processedEntries} files",
                            style = PaperInkType.meta.copy(color = colors.inkMuted),
                        )
                    }
                }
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = state.extractDestDir,
                        onValueChange = onDestChange,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .border(1.dp, colors.hairline, PaperInkShapes.button)
                            .background(colors.bg, PaperInkShapes.button)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        textStyle = PaperInkType.body.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.ink),
                        singleLine = true,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .border(1.dp, colors.hairline, PaperInkShapes.button)
                                .background(colors.surface, PaperInkShapes.button)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "Choose destination folder",
                                    onClick = { folderMenuOpen = true },
                                )
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Choose destination folder"
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            FolderIcon(tint = colors.ink, size = 20.dp)
                        }

                        if (folderMenuOpen) {
                            val offsetY = with(LocalDensity.current) { 48.dp.roundToPx() }
                            Popup(
                                alignment = Alignment.TopEnd,
                                offset = IntOffset(0, offsetY),
                                onDismissRequest = { folderMenuOpen = false },
                                properties = PopupProperties(focusable = true),
                            ) {
                                DestinationFolderMenu(
                                    archivePath = state.extractArchivePath,
                                    onSelectBaseDir = { baseDir ->
                                        folderMenuOpen = false
                                        val targetSubdir = File(state.extractArchivePath).nameWithoutExtension.ifEmpty { "extracted" }
                                        val newDest = if (baseDir.endsWith('/')) "$baseDir$targetSubdir" else "$baseDir/$targetSubdir"
                                        onDestChange(newDest)
                                    },
                                )
                            }
                        }
                    }
                }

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
