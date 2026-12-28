package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.ItemStatus
import org.leanbitlab.files2.data.model.TransferItem
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.RetryIcon
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TransferQueueSheet(
    items: List<TransferItem>,
    isPaused: Boolean,
    onPauseResumeAll: () -> Unit,
    onRetryItem: (Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onDismiss,
                onClickLabel = "Dismiss queue sheet",
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.75f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = false,
                    onClick = {},
                )
                .clip(PaperInkShapes.sheetTop)
                .background(colors.bg)
                .navigationBarsPadding(),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "TRANSFERS (${items.size})",
                    style = PaperInkType.title.copy(color = colors.ink),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (items.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .background(colors.surfaceRaised, PaperInkShapes.button)
                                .clickable(
                                    role = Role.Button,
                                    onClick = onPauseResumeAll,
                                    onClickLabel = if (isPaused) "Resume all" else "Pause all",
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .heightIn(min = 36.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = if (isPaused) "RESUME ALL" else "PAUSE ALL",
                                style = PaperInkType.label.copy(color = colors.ink),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(
                                role = Role.Button,
                                onClick = onDismiss,
                                onClickLabel = "Close queue sheet",
                            )
                            .semantics { contentDescription = "Close queue sheet" },
                        contentAlignment = Alignment.Center,
                    ) {
                        CloseIcon(tint = FileCategoryColors.closeStroke(colors.isDark), size = 20.dp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "No active transfers in queue",
                        style = PaperInkType.body.copy(color = colors.inkMuted),
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(items, key = { it.id }) { item ->
                        TransferQueueItemRow(
                            item = item,
                            onRetry = { onRetryItem(item.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferQueueItemRow(
    item: TransferItem,
    onRetry: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val fileName = item.srcPath.substringAfterLast('/').ifEmpty { item.srcPath }
    val sizeText = TransferFormatters.formatBytes(item.size)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = fileName,
                style = PaperInkType.bodyStrong.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = "$sizeText  ${item.srcPath}",
                style = PaperInkType.meta.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        when (item.status) {
            ItemStatus.FAILED -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .background(colors.surfaceRaised, PaperInkShapes.chip)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        BasicText("FAILED", style = PaperInkType.label.copy(color = colors.inkMuted))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(
                                role = Role.Button,
                                onClick = onRetry,
                                onClickLabel = "Retry failed transfer",
                            )
                            .semantics { contentDescription = "Retry failed transfer: $fileName" },
                        contentAlignment = Alignment.Center,
                    ) {
                        RetryIcon(tint = colors.ink, size = 18.dp)
                    }
                }
            }
            ItemStatus.RUNNING -> {
                val accent = FileCategoryColors.uiAccentPalette(colors.isDark)
                Box(
                    modifier = Modifier
                        .background(accent.bg, PaperInkShapes.chip)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    BasicText("RUNNING", style = PaperInkType.label.copy(color = accent.text))
                }
            }
            ItemStatus.PAUSED -> {
                Box(
                    modifier = Modifier
                        .background(colors.surfaceRaised, PaperInkShapes.chip)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    BasicText("PAUSED", style = PaperInkType.label.copy(color = colors.inkMuted))
                }
            }
            ItemStatus.COMPLETED -> {
                Box(
                    modifier = Modifier
                        .background(colors.surfaceRaised, PaperInkShapes.chip)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    BasicText("DONE", style = PaperInkType.label.copy(color = colors.inkMuted))
                }
            }
            ItemStatus.SKIPPED -> {
                Box(
                    modifier = Modifier
                        .background(colors.surfaceRaised, PaperInkShapes.chip)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    BasicText("SKIPPED", style = PaperInkType.label.copy(color = colors.inkMuted))
                }
            }
            ItemStatus.QUEUED -> {
                Box(
                    modifier = Modifier
                        .background(colors.surfaceRaised, PaperInkShapes.chip)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    BasicText("QUEUED", style = PaperInkType.label.copy(color = colors.inkMuted))
                }
            }
        }
    }
}
