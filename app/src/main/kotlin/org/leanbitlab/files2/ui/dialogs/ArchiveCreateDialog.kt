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
import org.leanbitlab.files2.data.model.ArchiveCompressionLevel
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.state.ArchiveUiState
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun ArchiveCreateDialog(
    state: ArchiveUiState,
    onNameChange: (String) -> Unit,
    onSelectFormat: (ArchiveFormat) -> Unit,
    onSelectLevel: (ArchiveCompressionLevel) -> Unit,
    onPasswordChange: (String) -> Unit = {},
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalPaperInkColors.current

    PaperInkModal(onDismiss = if (state.isOperating) onCancel else onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            BasicText(
                text = if (state.isOperating) "CREATING ARCHIVE" else "NEW ARCHIVE",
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
                    DialogActionButton(label = "CANCEL", filled = false, onClick = onCancel)
                }
            } else {
                BasicText(text = "FILE NAME", style = PaperInkType.meta.copy(color = colors.inkMuted))
                Spacer(modifier = Modifier.height(6.dp))
                BasicTextField(
                    value = state.createName,
                    onValueChange = onNameChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .background(colors.surfaceRaised, PaperInkShapes.button)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    textStyle = PaperInkType.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.ink),
                    singleLine = true,
                )

                Spacer(modifier = Modifier.height(14.dp))
                BasicText(text = "FORMAT", style = PaperInkType.meta.copy(color = colors.inkMuted))
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ArchiveFormatChip(
                        label = "ZIP",
                        selected = state.createFormat == ArchiveFormat.ZIP,
                        onClick = { onSelectFormat(ArchiveFormat.ZIP) },
                    )
                    ArchiveFormatChip(
                        label = "TAR",
                        selected = state.createFormat == ArchiveFormat.TAR,
                        onClick = { onSelectFormat(ArchiveFormat.TAR) },
                    )
                    ArchiveFormatChip(
                        label = "TAR.GZ",
                        selected = state.createFormat == ArchiveFormat.TAR_GZ,
                        onClick = { onSelectFormat(ArchiveFormat.TAR_GZ) },
                    )
                }

                if (state.createFormat != ArchiveFormat.TAR) {
                    Spacer(modifier = Modifier.height(14.dp))
                    BasicText(text = "COMPRESSION LEVEL", style = PaperInkType.meta.copy(color = colors.inkMuted))
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ArchiveLevelChip("STORE", state.createLevel == ArchiveCompressionLevel.STORE) {
                            onSelectLevel(ArchiveCompressionLevel.STORE)
                        }
                        ArchiveLevelChip("FAST", state.createLevel == ArchiveCompressionLevel.FAST) {
                            onSelectLevel(ArchiveCompressionLevel.FAST)
                        }
                        ArchiveLevelChip("DEFAULT", state.createLevel == ArchiveCompressionLevel.DEFAULT) {
                            onSelectLevel(ArchiveCompressionLevel.DEFAULT)
                        }
                        ArchiveLevelChip("BEST", state.createLevel == ArchiveCompressionLevel.BEST) {
                            onSelectLevel(ArchiveCompressionLevel.BEST)
                        }
                    }
                }

                if (state.createFormat == ArchiveFormat.ZIP) {
                    Spacer(modifier = Modifier.height(14.dp))
                    BasicText(text = "PASSWORD (OPTIONAL)", style = PaperInkType.meta.copy(color = colors.inkMuted))
                    Spacer(modifier = Modifier.height(6.dp))
                    ArchivePasswordField(
                        password = state.createPassword,
                        onPasswordChange = onPasswordChange,
                        placeholder = "Leave blank for unencrypted ZIP",
                        contentDescription = "Optional ZIP password",
                        onDone = onConfirm,
                    )
                }

                state.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(12.dp))
                    BasicText(text = err, style = PaperInkType.meta.copy(color = colors.ink))
                }

                Spacer(modifier = Modifier.height(20.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    DialogActionButton(label = "CANCEL", filled = false, onClick = onCancel)
                    Spacer(modifier = Modifier.width(10.dp))
                    DialogActionButton(label = "CREATE", filled = true, onClick = onConfirm)
                }
            }
        }
    }
}

@Composable
private fun ArchiveFormatChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (selected) {
        Modifier.background(colors.inverseBg, PaperInkShapes.button)
    } else {
        Modifier.background(colors.surfaceRaised, PaperInkShapes.button)
    }
    Box(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .then(mod)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .semantics {
                role = Role.RadioButton
                contentDescription = "$label format ${if (selected) "selected" else "unselected"}"
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = PaperInkType.label.copy(color = if (selected) colors.inverseInk else colors.ink),
        )
    }
}

@Composable
private fun ArchiveLevelChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (selected) {
        Modifier.background(colors.inverseBg, PaperInkShapes.button)
    } else {
        Modifier.background(colors.surfaceRaised, PaperInkShapes.button)
    }
    Box(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .then(mod)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
            .semantics {
                role = Role.RadioButton
                contentDescription = "$label compression ${if (selected) "selected" else "unselected"}"
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = PaperInkType.meta.copy(color = if (selected) colors.inverseInk else colors.ink),
        )
    }
}

@Composable
private fun DialogActionButton(label: String, filled: Boolean, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (filled) {
        Modifier.background(colors.inverseBg, PaperInkShapes.button)
    } else {
        Modifier.background(colors.surfaceRaised, PaperInkShapes.button)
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
