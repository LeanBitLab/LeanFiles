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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.WarningIcon
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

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
                .border(1.dp, colors.hairline, PaperInkShapes.dialog)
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clickable(role = Role.Button, onClick = onCancel)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .heightIn(min = 38.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("CANCEL", style = PaperInkType.label.copy(color = colors.inkMuted))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .border(1.dp, colors.hairline, PaperInkShapes.button)
                        .background(colors.bg, PaperInkShapes.button)
                        .clickable(role = Role.Button, onClick = onKeepBoth)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .heightIn(min = 38.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("KEEP BOTH", style = PaperInkType.label.copy(color = colors.ink))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .background(colors.inverseBg, PaperInkShapes.button)
                        .border(1.dp, colors.ink, PaperInkShapes.button)
                        .clickable(role = Role.Button, onClick = onReplace)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .heightIn(min = 38.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("REPLACE", style = PaperInkType.label.copy(color = colors.inverseInk))
                }
            }
        }
    }
}
