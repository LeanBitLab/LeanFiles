package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.PauseIcon
import org.leanbitlab.files2.ui.icons.PlayIcon
import org.leanbitlab.files2.ui.state.ActiveTransferProgress
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TransferStrip(
    progress: ActiveTransferProgress,
    onPauseResume: () -> Unit,
    onCancel: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    val fraction = if (progress.totalBytes > 0L) {
        (progress.transferredBytes.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val percent = (fraction * 100).toInt()
    val bytesProgress = if (progress.totalBytes > 0L) {
        "${TransferFormatters.formatBytes(progress.transferredBytes)} / ${TransferFormatters.formatBytes(progress.totalBytes)}"
    } else {
        TransferFormatters.formatBytes(progress.transferredBytes)
    }
    val speedText = TransferFormatters.formatSpeed(progress.speedBytesPerSec)
    val etaText = TransferFormatters.formatEta(progress.etaSeconds, progress.isPaused)
    val telemetry = "$percent% · $bytesProgress · $speedText · $etaText"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised)
            .clickable(
                role = Role.Button,
                onClick = onExpand,
                onClickLabel = "Expand transfer queue",
            )
            .semantics { contentDescription = "Active transfer progress. Tap to expand queue." },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 6.dp, end = 12.dp, bottom = 4.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.hairline),
        ) {
            val fill = if (fraction > 0f) fraction else 0.02f
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fill)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.ink),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (progress.totalItems > 0) {
                BasicText(
                    text = "[${progress.activeItemIndex}/${progress.totalItems}]",
                    style = PaperInkType.meta.copy(color = colors.ink),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                BasicText(
                    text = progress.currentFileName.ifEmpty { "Transferring..." },
                    style = PaperInkType.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = telemetry,
                    style = PaperInkType.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(
                        role = Role.Button,
                        onClick = onPauseResume,
                        onClickLabel = if (progress.isPaused) "Resume transfer" else "Pause transfer",
                    )
                    .semantics {
                        contentDescription = if (progress.isPaused) "Resume transfer" else "Pause transfer"
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (progress.isPaused) {
                    PlayIcon(tint = colors.ink, size = 18.dp)
                } else {
                    PauseIcon(tint = colors.ink, size = 18.dp)
                }
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(
                        role = Role.Button,
                        onClick = onCancel,
                        onClickLabel = "Cancel transfer",
                    )
                    .semantics { contentDescription = "Cancel transfer" },
                contentAlignment = Alignment.Center,
            ) {
                CloseIcon(tint = colors.ink, size = 18.dp)
            }
        }
    }
}
