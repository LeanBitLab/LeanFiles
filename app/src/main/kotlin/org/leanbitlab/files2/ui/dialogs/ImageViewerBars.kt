package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.ImageViewerState
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.icons.ChevronRightIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.InfoIcon
import org.leanbitlab.files2.ui.state.ImageViewerController
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun ImageViewerTopBar(
    state: ImageViewerState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface.copy(alpha = 0.92f))
            .border(1.dp, colors.hairline)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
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
        Box(
            modifier = Modifier
                .size(36.dp)
                .clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            CloseIcon(tint = colors.ink, size = 20.dp)
        }
    }
}

@Composable
fun ImageViewerBottomBar(
    state: ImageViewerState,
    controller: ImageViewerController,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface.copy(alpha = 0.92f))
            .border(1.dp, colors.hairline)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val canPrev = state.currentIndex > 0
        Box(
            modifier = Modifier
                .size(40.dp)
                .alpha(if (canPrev) 1f else 0.3f)
                .clickable(enabled = canPrev, onClick = controller::previous),
            contentAlignment = Alignment.Center,
        ) {
            ChevronLeftIcon(tint = colors.ink, iconSize = 22.dp)
        }

        Box(
            modifier = Modifier
                .border(1.dp, colors.hairline, PaperInkShapes.button)
                .background(colors.surfaceRaised, PaperInkShapes.button)
                .clickable(onClick = controller::resetZoom)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            val pct = (state.zoomPan.scale * 100).toInt()
            BasicText(
                text = "$pct%",
                style = PaperInkType.label.copy(color = colors.ink),
            )
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .clickable(onClick = controller::toggleExif),
            contentAlignment = Alignment.Center,
        ) {
            InfoIcon(tint = if (state.showExifDrawer) colors.ink else colors.inkMuted, iconSize = 22.dp)
        }

        val canNext = state.currentIndex < state.items.size - 1
        Box(
            modifier = Modifier
                .size(40.dp)
                .alpha(if (canNext) 1f else 0.3f)
                .clickable(enabled = canNext, onClick = controller::next),
            contentAlignment = Alignment.Center,
        ) {
            ChevronRightIcon(tint = colors.ink, iconSize = 22.dp)
        }
    }
}
