package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.state.UndoTrashState
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun UndoSnackbar(
    undoState: UndoTrashState,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    val fileName = undoState.origPath.substringAfterLast('/').ifEmpty { "Item" }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .background(colors.inverseBg, PaperInkShapes.chip)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "TRASHED: $fileName",
                style = PaperInkType.body.copy(color = colors.inverseInk),
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .background(colors.inverseInk.copy(alpha = 0.2f), PaperInkShapes.pill)
                    .clickable(role = Role.Button, onClick = onUndo)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .heightIn(min = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = "UNDO",
                    style = PaperInkType.label.copy(color = colors.inverseInk),
                )
            }
        }
    }
}

@Composable
fun NoticeSnackbar(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .background(colors.inverseBg, PaperInkShapes.chip)
            .clickable(role = Role.Button, onClick = onDismiss)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        BasicText(
            text = message,
            style = PaperInkType.body.copy(color = colors.inverseInk),
            modifier = Modifier.fillMaxWidth(),
            maxLines = 2,
        )
    }
}
