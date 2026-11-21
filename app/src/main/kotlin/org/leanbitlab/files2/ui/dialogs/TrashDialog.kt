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
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TrashDialog(
    items: List<TrashProjectionEntry>,
    onRestore: (Long) -> Unit,
    onPurge: (Long) -> Unit,
    onEmptyAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current

    PaperInkModal(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.hairline, PaperInkShapes.dialog)
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "TRASH (${items.size})",
                    style = PaperInkType.title.copy(color = colors.ink),
                )
                if (items.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .border(1.dp, colors.hairline, PaperInkShapes.button)
                            .background(colors.bg, PaperInkShapes.button)
                            .clickable(role = Role.Button, onClick = onEmptyAll)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .heightIn(min = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText("EMPTY ALL", style = PaperInkType.label.copy(color = colors.ink))
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("Trash is empty.", style = PaperInkType.meta.copy(color = colors.inkMuted))
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id }) { item ->
                        TrashRow(
                            entry = item,
                            onRestore = { onRestore(item.id) },
                            onPurge = { onPurge(item.id) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Box(
                    modifier = Modifier
                        .border(1.dp, colors.hairline, PaperInkShapes.button)
                        .background(colors.bg, PaperInkShapes.button)
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .heightIn(min = 38.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("CLOSE", style = PaperInkType.label.copy(color = colors.ink))
                }
            }
        }
    }
}

@Composable
private fun TrashRow(
    entry: TrashProjectionEntry,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val name = entry.origPath.substringAfterLast('/').ifEmpty { entry.origPath }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, colors.hairline, PaperInkShapes.chip)
            .background(colors.bg, PaperInkShapes.chip)
            .padding(12.dp),
    ) {
        BasicText(
            text = name,
            style = PaperInkType.label.copy(color = colors.ink),
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        BasicText(
            text = entry.origPath,
            style = PaperInkType.meta.copy(color = colors.inkFaint),
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onPurge)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("PURGE", style = PaperInkType.label.copy(color = colors.inkMuted))
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .border(1.dp, colors.hairline, PaperInkShapes.button)
                    .background(colors.surfaceRaised, PaperInkShapes.button)
                    .clickable(role = Role.Button, onClick = onRestore)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .heightIn(min = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("RESTORE", style = PaperInkType.label.copy(color = colors.ink))
            }
        }
    }
}
