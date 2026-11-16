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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.TransferItem
import org.leanbitlab.files2.ui.icons.CheckIcon
import org.leanbitlab.files2.ui.icons.WarningIcon
import org.leanbitlab.files2.ui.state.TransferConflictResolution
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TransferConflictDialog(
    item: TransferItem,
    onResolve: (TransferConflictResolution, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val fileName = item.dstPath.substringAfterLast('/').ifEmpty { item.dstPath }
    var applyToAll by remember { mutableStateOf(false) }

    PaperInkModal(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.hairline, PaperInkShapes.dialog)
                .background(colors.bg, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WarningIcon(tint = colors.ink, size = 22.dp)
                BasicText(
                    text = "TRANSFER CONFLICT",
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

            Spacer(modifier = Modifier.height(16.dp))

            // Apply to all conflicts checkbox row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(
                        role = Role.Checkbox,
                        onClick = { applyToAll = !applyToAll },
                        onClickLabel = "Apply to all conflicts",
                    )
                    .semantics { contentDescription = "Apply to all conflicts checkbox" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .border(1.dp, colors.ink, PaperInkShapes.chip)
                        .background(if (applyToAll) colors.inverseBg else colors.bg, PaperInkShapes.chip),
                    contentAlignment = Alignment.Center,
                ) {
                    if (applyToAll) {
                        CheckIcon(tint = colors.inverseInk, size = 16.dp)
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                BasicText(
                    text = "Apply to all remaining conflicts",
                    style = PaperInkType.body.copy(color = colors.ink),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Action buttons: SKIP, KEEP BOTH, REPLACE
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clickable(role = Role.Button, onClick = { onResolve(TransferConflictResolution.SKIP, applyToAll) })
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .heightIn(min = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("SKIP", style = PaperInkType.label.copy(color = colors.inkMuted))
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .border(1.dp, colors.hairline, PaperInkShapes.button)
                        .clickable(role = Role.Button, onClick = { onResolve(TransferConflictResolution.KEEP_BOTH, applyToAll) })
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .heightIn(min = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("KEEP BOTH", style = PaperInkType.label.copy(color = colors.ink))
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .background(colors.inverseBg, PaperInkShapes.button)
                        .border(1.dp, colors.ink, PaperInkShapes.button)
                        .clickable(role = Role.Button, onClick = { onResolve(TransferConflictResolution.REPLACE, applyToAll) })
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .heightIn(min = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("REPLACE", style = PaperInkType.label.copy(color = colors.inverseInk))
                }
            }
        }
    }
}
