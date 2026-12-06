package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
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
    onPasswordChange: (String) -> Unit = {},
    onUnlockExtract: () -> Unit = {},
    onCancel: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val archiveName = File(state.extractArchivePath).name
    val focusRequester = remember { FocusRequester() }

    PaperInkModal(onDismiss = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
            } else if (state.needsExtractPassword) {
                BasicText(text = "PASSWORD REQUIRED", style = PaperInkType.meta.copy(color = colors.inkMuted))
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(text = archiveName, style = PaperInkType.body.copy(color = colors.ink))
                Spacer(modifier = Modifier.height(12.dp))
                ArchivePasswordField(
                    password = state.extractPassword,
                    onPasswordChange = onPasswordChange,
                    placeholder = "Enter archive password",
                    contentDescription = "Extract archive password",
                    focusRequester = focusRequester,
                    onDone = { if (state.extractPassword.isNotEmpty()) onUnlockExtract() },
                )
                state.extractPasswordError?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    BasicText(text = err, style = PaperInkType.meta.copy(color = colors.ink))
                }
                Spacer(modifier = Modifier.height(20.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ExtractActionButton(label = "CANCEL", filled = false, onClick = onCancel)
                    Spacer(modifier = Modifier.width(10.dp))
                    ExtractActionButton(
                        label = "EXTRACT",
                        filled = true,
                        enabled = state.extractPassword.isNotEmpty(),
                        onClick = onUnlockExtract,
                    )
                }
                LaunchedEffect(state.extractArchivePath, state.needsExtractPassword) {
                    runCatching { focusRequester.requestFocus() }
                }
            } else {
                BasicText(text = "ARCHIVE", style = PaperInkType.meta.copy(color = colors.inkMuted))
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(
                    text = archiveName,
                    style = PaperInkType.body.copy(color = colors.ink),
                )

                state.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(12.dp))
                    BasicText(text = err, style = PaperInkType.meta.copy(color = colors.ink))
                }

                Spacer(modifier = Modifier.height(20.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ExtractActionButton(label = "CANCEL", filled = false, onClick = onCancel)
                }
            }
        }
    }
}

@Composable
private fun ExtractActionButton(label: String, filled: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (filled) {
        Modifier.background(colors.inverseBg, PaperInkShapes.button)
    } else {
        Modifier.background(colors.surfaceRaised, PaperInkShapes.button)
    }
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .then(mod)
            .clickable(enabled = enabled, onClick = onClick)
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
