package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.AspectRatioMode
import org.leanbitlab.files2.data.model.VideoPlayerState
import org.leanbitlab.files2.ui.icons.AspectRatioIcon
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.icons.ChevronRightIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.OrientationLockIcon
import org.leanbitlab.files2.ui.icons.VolumeIcon
import org.leanbitlab.files2.ui.icons.VolumeMuteIcon
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors

/** Seven controls spread evenly over the full width, Play in the exact middle: Close, rotation lock, Previous | Play | Next, fit or fill, mute. */
@Composable
internal fun VideoControlRow(
    state: VideoPlayerState,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onToggleOrientationLock: () -> Unit,
    onToggleAspect: () -> Unit,
    onToggleMute: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    // Three equal-size buttons on each side of Play and SpaceEvenly keep Play centred with equal gaps.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CenterStepButton(label = "Close", enabled = true, onClick = onDismiss) {
            CloseIcon(tint = FileCategoryColors.closeStroke(colors.isDark), size = 16.dp)
        }
        CenterStepButton(
            label = if (state.isOrientationLocked) "Unlock rotation" else "Lock rotation",
            enabled = true,
            onClick = onToggleOrientationLock,
        ) { OrientationLockIcon(tint = it, isLocked = state.isOrientationLocked, size = 18.dp) }
        CenterStepButton(label = "Previous video", enabled = state.hasPrev, onClick = onPrev) { ChevronLeftIcon(tint = it, iconSize = 20.dp) }
        PlayPauseButton(isPlaying = state.isPlaying, onClick = onTogglePlay)
        CenterStepButton(label = "Next video", enabled = state.hasNext, onClick = onNext) { ChevronRightIcon(tint = it, iconSize = 20.dp) }
        CenterStepButton(
            label = if (state.aspectRatio == AspectRatioMode.FIT) "Fit to screen" else "Fill screen",
            enabled = true,
            onClick = onToggleAspect,
        ) { AspectRatioIcon(tint = it, isFit = state.aspectRatio == AspectRatioMode.FIT, size = 18.dp) }
        CenterStepButton(
            label = if (state.isMuted) "Unmute" else "Mute",
            enabled = true,
            onClick = onToggleMute,
        ) { if (state.isMuted) VolumeMuteIcon(tint = it, size = 18.dp) else VolumeIcon(tint = it, size = 18.dp) }
    }
}
