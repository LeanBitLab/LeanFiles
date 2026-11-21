package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.ImageViewerState
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.InfoIcon
import org.leanbitlab.files2.ui.state.ImageViewerController
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun ImageViewerBottomBar(
    state: ImageViewerState,
    controller: ImageViewerController,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface.copy(alpha = 0.94f))
            .border(1.dp, colors.hairline)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            BasicText(
                text = state.currentItem?.name ?: "",
                style = PaperInkType.label.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.items.isNotEmpty()) {
                BasicText(
                    text = "${state.currentIndex + 1} / ${state.items.size}",
                    style = PaperInkType.meta.copy(color = colors.inkMuted),
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .border(1.dp, colors.hairline, PaperInkShapes.button)
                    .background(colors.surfaceRaised, PaperInkShapes.button)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Reset zoom",
                        onClick = controller::resetZoom,
                    )
                    .semantics {
                        role = Role.Button
                        contentDescription = "Reset zoom"
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                val pct = (state.zoomPan.scale * 100).toInt()
                BasicText(
                    text = "$pct%",
                    style = PaperInkType.label.copy(color = colors.ink),
                )
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Toggle file info",
                        onClick = controller::toggleExif,
                    )
                    .semantics {
                        role = Role.Button
                        contentDescription = "Toggle file info"
                    },
                contentAlignment = Alignment.Center,
            ) {
                InfoIcon(
                    tint = if (state.showExifDrawer) colors.ink else colors.inkMuted,
                    iconSize = 22.dp,
                )
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Close viewer",
                        onClick = onDismiss,
                    )
                    .semantics {
                        role = Role.Button
                        contentDescription = "Close viewer"
                    },
                contentAlignment = Alignment.Center,
            ) {
                CloseIcon(tint = colors.ink, size = 20.dp)
            }
        }
    }
}
