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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.ArchiveEntry
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.state.ArchiveUiState
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType
import java.io.File

@Composable
fun ArchiveViewerDialog(
    state: ArchiveUiState,
    onExtractAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val archiveName = File(state.viewerArchivePath).name

    PaperInkModal(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.ink, PaperInkShapes.dialog)
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            BasicText(
                text = archiveName,
                style = PaperInkType.label.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (state.isViewerLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "READING ARCHIVE...",
                        style = PaperInkType.meta.copy(color = colors.inkMuted),
                    )
                }
            } else if (state.viewerResult != null) {
                val res = state.viewerResult
                val summary = "${res.entries.size} entries | " +
                    "${TransferFormatters.formatBytes(res.totalUncompressedBytes)} uncompressed | " +
                    "${TransferFormatters.formatBytes(res.totalCompressedBytes)} compressed"

                BasicText(
                    text = summary,
                    style = PaperInkType.meta.copy(color = colors.inkMuted),
                )
                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .border(1.dp, colors.hairline, PaperInkShapes.button)
                        .background(colors.bg, PaperInkShapes.button)
                        .padding(vertical = 4.dp),
                ) {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(res.entries) { entry ->
                            ArchiveEntryRow(entry = entry)
                        }
                    }
                }
            } else {
                state.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(12.dp))
                    BasicText(text = err, style = PaperInkType.meta.copy(color = colors.ink))
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ViewerActionButton(label = "CLOSE", filled = false, onClick = onDismiss)
                if (state.viewerResult != null && state.viewerResult.entries.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(10.dp))
                    ViewerActionButton(label = "EXTRACT ALL", filled = true, onClick = onExtractAll)
                }
            }
        }
    }
}

@Composable
private fun ArchiveEntryRow(entry: ArchiveEntry) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val prefix = if (entry.isDirectory) "[DIR] " else ""
        BasicText(
            text = "$prefix${entry.path}",
            style = PaperInkType.meta.copy(color = colors.ink),
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!entry.isDirectory) {
            Spacer(modifier = Modifier.width(8.dp))
            BasicText(
                text = TransferFormatters.formatBytes(entry.size),
                style = PaperInkType.meta.copy(color = colors.inkMuted),
            )
        }
    }
}

@Composable
private fun ViewerActionButton(label: String, filled: Boolean, onClick: () -> Unit) {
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
