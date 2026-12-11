package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.AspectRatioMode
import org.leanbitlab.files2.data.model.VideoGestureFeedback
import org.leanbitlab.files2.data.model.VideoPlayerState
import org.leanbitlab.files2.ui.icons.AspectRatioIcon
import org.leanbitlab.files2.ui.icons.BrightnessIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.OrientationLockIcon
import org.leanbitlab.files2.ui.icons.VolumeIcon
import org.leanbitlab.files2.ui.icons.VolumeMuteIcon
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType
import java.util.Locale

fun formatVideoTime(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return if (hours > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

private val BarShape = RoundedCornerShape(14.dp)

@Composable
fun VideoBottomBar(
    state: VideoPlayerState,
    onSeek: (Int) -> Unit,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onToggleOrientationLock: () -> Unit,
    onToggleAspect: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .shadow(6.dp, BarShape, clip = false)
            .clip(BarShape)
            .background(colors.surfaceRaised.copy(alpha = 0.94f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        BasicText(
            text = state.title,
            style = PaperInkType.meta.copy(color = colors.inkMuted, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        )
        VideoControlRow(
            state = state,
            onPrev = onPrev,
            onTogglePlay = onTogglePlay,
            onNext = onNext,
            onToggleOrientationLock = onToggleOrientationLock,
            onToggleAspect = onToggleAspect,
            onDismiss = onDismiss,
        )
        // One thin row: elapsed, scrubber, duration
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(formatVideoTime(state.positionMs), style = PaperInkType.meta.copy(color = colors.inkMuted))
            Spacer(modifier = Modifier.width(8.dp))
            VideoScrubber(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                onSeek = onSeek,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            BasicText(formatVideoTime(state.durationMs), style = PaperInkType.meta.copy(color = colors.inkMuted))
        }
    }
}

/** Close and rotation lock sit left of the step buttons, fit or fill on the right; the cluster stays centred. */
@Composable
private fun VideoControlRow(
    state: VideoPlayerState,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onToggleOrientationLock: () -> Unit,
    onToggleAspect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val side = 40.dp
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CenterStepButton(label = "Close", enabled = true, onClick = onDismiss, size = side) {
                CloseIcon(tint = FileCategoryColors.closeStroke(colors.isDark), size = 18.dp)
            }
            CenterStepButton(
                label = if (state.isOrientationLocked) "Unlock rotation" else "Lock rotation",
                enabled = true,
                onClick = onToggleOrientationLock,
                size = side,
            ) { OrientationLockIcon(tint = it, isLocked = state.isOrientationLocked, size = 20.dp) }
        }
        Spacer(modifier = Modifier.width(14.dp))
        VideoCenterControls(
            isPlaying = state.isPlaying,
            hasPrev = state.hasPrev,
            hasNext = state.hasNext,
            onPrev = onPrev,
            onTogglePlay = onTogglePlay,
            onNext = onNext,
        )
        Spacer(modifier = Modifier.width(14.dp))
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.Start),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CenterStepButton(
                label = if (state.aspectRatio == AspectRatioMode.FIT) "Fit to screen" else "Fill screen",
                enabled = true,
                onClick = onToggleAspect,
                size = side,
            ) { AspectRatioIcon(tint = it, isFit = state.aspectRatio == AspectRatioMode.FIT, size = 20.dp) }
        }
    }
}

@Composable
private fun VideoScrubber(
    positionMs: Int,
    durationMs: Int,
    onSeek: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    BoxWithConstraints(
        modifier = modifier
            .height(12.dp)
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0) {
                        val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                        onSeek((fraction * durationMs).toInt())
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val totalWidth = maxWidth
        // Background track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .clip(PaperInkShapes.pill)
                .background(colors.surfaceSubtle),
        )
        // Progress fill
        Box(
            modifier = Modifier
                .width(totalWidth * progress)
                .height(2.5.dp)
                .clip(PaperInkShapes.pill)
                .background(colors.ink),
        )
        // Scrub thumb
        Box(
            modifier = Modifier
                .padding(start = ((totalWidth - 6.dp) * progress).coerceAtLeast(0.dp))
                .size(6.dp)
                .clip(PaperInkShapes.pill)
                .background(colors.ink),
        )
    }
}

@Composable
fun VideoGestureHUD(feedback: VideoGestureFeedback, modifier: Modifier = Modifier) {
    val colors = LocalPaperInkColors.current
    Box(
        modifier = modifier
            .shadow(8.dp, PaperInkShapes.dialog)
            .clip(PaperInkShapes.dialog)
            .background(colors.surfaceRaised.copy(alpha = 0.94f))
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (feedback) {
            is VideoGestureFeedback.Brightness -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BrightnessIcon(tint = colors.ink, size = 22.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        BasicText("${feedback.percent}%", style = PaperInkType.title.copy(color = colors.ink))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(modifier = Modifier.width(100.dp).height(4.dp).background(colors.surfaceSubtle, PaperInkShapes.pill)) {
                        Box(modifier = Modifier.width((100 * (feedback.percent / 100f)).dp).height(4.dp).background(colors.ink, PaperInkShapes.pill))
                    }
                }
            }
            is VideoGestureFeedback.Volume -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (feedback.percent == 0) {
                            VolumeMuteIcon(tint = colors.ink, size = 22.dp)
                        } else {
                            VolumeIcon(tint = colors.ink, size = 22.dp)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        BasicText("${feedback.percent}%", style = PaperInkType.title.copy(color = colors.ink))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(modifier = Modifier.width(100.dp).height(4.dp).background(colors.surfaceSubtle, PaperInkShapes.pill)) {
                        Box(modifier = Modifier.width((100 * (feedback.percent / 100f)).dp).height(4.dp).background(colors.ink, PaperInkShapes.pill))
                    }
                }
            }
            is VideoGestureFeedback.Seek -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val deltaStr = if (feedback.deltaSec >= 0) "+${feedback.deltaSec}s" else "${feedback.deltaSec}s"
                    BasicText(deltaStr, style = PaperInkType.title.copy(color = colors.ink))
                    Spacer(modifier = Modifier.height(4.dp))
                    BasicText(formatVideoTime(feedback.targetMs), style = PaperInkType.label.copy(color = colors.inkMuted))
                }
            }
        }
    }
}
