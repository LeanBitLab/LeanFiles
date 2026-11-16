package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun SelectionActionBar(
    selectedCount: Int,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onInfo: () -> Unit = {},
    onArchive: () -> Unit = {},
) {
    val colors = LocalPaperInkColors.current
    ColumnBarWrapper {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceRaised)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clickable(onClick = onClearSelection)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CloseIcon(tint = colors.ink, size = 18.dp)
                }
                Spacer(modifier = Modifier.width(4.dp))
                BasicText(
                    text = "$selectedCount SELECTED",
                    style = PaperInkType.label.copy(color = colors.ink),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                BarButton(label = "ALL", onClick = onSelectAll)
                if (selectedCount == 1) {
                    BarButton(label = "INFO", onClick = onInfo)
                    BarButton(label = "RENAME", onClick = onRename)
                }
                BarButton(label = "COPY", onClick = onCopy)
                BarButton(label = "MOVE", onClick = onMove)
                BarButton(label = "ZIP", onClick = onArchive)
                BarButton(label = "DELETE", filled = true, onClick = onDelete)
            }
        }
    }
}

@Composable
fun ClipboardActionBar(
    itemCount: Int,
    isCut: Boolean,
    onPaste: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val verb = if (isCut) "MOVE" else "COPY"
    ColumnBarWrapper {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceRaised)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = "$itemCount TO $verb",
                style = PaperInkType.label.copy(color = colors.ink),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                BarButton(label = "CANCEL", onClick = onCancel)
                Spacer(modifier = Modifier.width(6.dp))
                BarButton(label = "PASTE HERE", filled = true, onClick = onPaste)
            }
        }
    }
}

@Composable
fun SearchActionBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val focusRequester = remember { FocusRequester() }
    ColumnBarWrapper {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceRaised)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clickable(onClick = onClose)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                CloseIcon(tint = colors.ink, size = 18.dp)
            }
            Spacer(modifier = Modifier.width(4.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .border(1.dp, colors.hairline, PaperInkShapes.chip)
                    .background(colors.bg, PaperInkShapes.chip)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .focusRequester(focusRequester),
                textStyle = PaperInkType.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                singleLine = true,
            )
        }
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

@Composable
private fun ColumnBarWrapper(content: @Composable () -> Unit) {
    val colors = LocalPaperInkColors.current
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.ink))
    content()
}

@Composable
private fun BarButton(label: String, filled: Boolean = false, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (filled) {
        Modifier.background(colors.inverseBg, PaperInkShapes.chip)
    } else {
        Modifier.border(1.dp, colors.hairline, PaperInkShapes.chip)
    }
    Box(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .padding(horizontal = 3.dp)
            .then(mod)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = PaperInkType.label.copy(color = if (filled) colors.inverseInk else colors.ink),
        )
    }
}
