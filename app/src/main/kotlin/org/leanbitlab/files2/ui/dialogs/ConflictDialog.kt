package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.WarningIcon
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConflictDialog(
    existingPath: String,
    onReplace: () -> Unit,
    onKeepBoth: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val fileName = existingPath.substringAfterLast('/').ifEmpty { existingPath }

    PaperInkModal(onDismiss = onCancel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WarningIcon(tint = colors.ink, size = 22.dp)
                BasicText(
                    text = "FILE ALREADY EXISTS",
                    style = PaperInkType.title.copy(color = colors.ink),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            BasicText(
                text = "An item with this name already exists at destination:",
                style = PaperInkType.body.copy(color = colors.inkMuted),
            )
            Spacer(modifier = Modifier.height(4.dp))
            BasicText(
                text = fileName,
                style = PaperInkType.label.copy(color = colors.ink),
            )
            Spacer(modifier = Modifier.height(20.dp))
            // Wraps, so large fonts never push a choice off the dialog.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DialogIconButton(label = "CANCEL", filled = false, onClick = onCancel)
                DialogIconButton(label = "KEEP BOTH", filled = false, onClick = onKeepBoth)
                DialogIconButton(label = "REPLACE", filled = true, onClick = onReplace)
            }
        }
    }
}
