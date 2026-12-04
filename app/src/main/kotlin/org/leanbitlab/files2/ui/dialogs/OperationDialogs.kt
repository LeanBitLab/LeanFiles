package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.ui.icons.WarningIcon
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun PaperInkModal(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val colors = LocalPaperInkColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = false,
                    onClick = {},
                )
        ) {
            content()
        }
    }
}

@Composable
fun NewFolderDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val colors = LocalPaperInkColors.current
    var name by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    PaperInkModal(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            BasicText("NEW FOLDER", style = PaperInkType.label.copy(color = colors.ink))
            Spacer(modifier = Modifier.height(14.dp))
            BasicTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .background(colors.surfaceRaised, PaperInkShapes.button)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .focusRequester(focusRequester),
                textStyle = PaperInkType.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                singleLine = true,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                DialogButton(label = "CANCEL", filled = false, onClick = onDismiss)
                Spacer(modifier = Modifier.width(10.dp))
                DialogButton(
                    label = "CREATE",
                    filled = true,
                    onClick = {
                        val trimmed = name.trim()
                        if (trimmed.isNotEmpty()) onConfirm(trimmed)
                    },
                )
            }
        }
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

@Composable
fun RenameDialog(initialName: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val colors = LocalPaperInkColors.current
    val dotIdx = initialName.lastIndexOf('.')
    val selEnd = if (dotIdx > 0) dotIdx else initialName.length
    var tfv by remember {
        mutableStateOf(TextFieldValue(initialName, selection = TextRange(0, selEnd)))
    }
    val focusRequester = remember { FocusRequester() }

    PaperInkModal(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            BasicText("RENAME ENTRY", style = PaperInkType.label.copy(color = colors.ink))
            Spacer(modifier = Modifier.height(14.dp))
            BasicTextField(
                value = tfv,
                onValueChange = { tfv = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .background(colors.surfaceRaised, PaperInkShapes.button)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .focusRequester(focusRequester),
                textStyle = PaperInkType.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                singleLine = true,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                DialogButton(label = "CANCEL", filled = false, onClick = onDismiss)
                Spacer(modifier = Modifier.width(10.dp))
                DialogButton(
                    label = "RENAME",
                    filled = true,
                    onClick = {
                        val trimmed = tfv.text.trim()
                        if (trimmed.isNotEmpty() && trimmed != initialName) onConfirm(trimmed)
                    },
                )
            }
        }
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

@Composable
fun DeleteConfirmDialog(count: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val colors = LocalPaperInkColors.current
    PaperInkModal(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WarningIcon(tint = colors.ink, size = 20.dp)
                Spacer(modifier = Modifier.width(8.dp))
                BasicText("DELETE $count ITEM${if (count > 1) "S" else ""}", style = PaperInkType.label.copy(color = colors.ink))
            }
            Spacer(modifier = Modifier.height(10.dp))
            BasicText(
                text = "Permanently delete $count selected entry(ies)? This action writes a WAL journal entry before modifying storage.",
                style = PaperInkType.meta.copy(color = colors.inkMuted),
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                DialogButton(label = "CANCEL", filled = false, onClick = onDismiss)
                Spacer(modifier = Modifier.width(10.dp))
                DialogButton(label = "DELETE", filled = true, destructive = true, onClick = onConfirm)
            }
        }
    }
}

@Composable
fun CrossVolumeDeleteDialog(count: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val colors = LocalPaperInkColors.current
    PaperInkModal(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WarningIcon(tint = colors.ink, size = 20.dp)
                Spacer(modifier = Modifier.width(8.dp))
                BasicText("CANNOT MOVE TO TRASH", style = PaperInkType.label.copy(color = colors.ink))
            }
            Spacer(modifier = Modifier.height(10.dp))
            BasicText(
                text = "$count ITEMS CAN ONLY BE DELETED PERMANENTLY",
                style = PaperInkType.meta.copy(color = colors.inkMuted),
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                DialogButton(label = "CANCEL", filled = false, onClick = onDismiss)
                Spacer(modifier = Modifier.width(10.dp))
                DialogButton(label = "DELETE PERMANENTLY", filled = true, destructive = true, onClick = onConfirm)
            }
        }
    }
}

@Composable
private fun DialogButton(label: String, filled: Boolean, destructive: Boolean = false, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val pal = when {
        destructive -> FileCategoryColors.paletteFor(FileCategory.VIDEO, colors.isDark)
        filled -> FileCategoryColors.uiAccentPalette(colors.isDark)
        else -> null
    }
    val mod = if (pal != null) {
        Modifier
            .background(pal.bg, PaperInkShapes.button)
    } else {
        Modifier.background(colors.surfaceRaised, PaperInkShapes.button)
    }
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .then(mod)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = PaperInkType.label.copy(color = pal?.text ?: colors.ink),
        )
    }
}
