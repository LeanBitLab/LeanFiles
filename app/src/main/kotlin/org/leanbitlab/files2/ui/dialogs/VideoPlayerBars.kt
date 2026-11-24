package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.AspectRatioMode
import org.leanbitlab.files2.data.model.VideoGestureFeedback
import org.leanbitlab.files2.data.model.VideoPlayerState
import org.leanbitlab.files2.ui.icons.AspectRatioIcon
import org.leanbitlab.files2.ui.icons.BrightnessIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.PauseIcon
import org.leanbitlab.files2.ui.icons.PlayIcon
import org.leanbitlab.files2.ui.icons.VolumeIcon
import org.leanbitlab.files2.ui.icons.VolumeMuteIcon
import org.leanbitlab.files2.ui.screen.IconAction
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

private val BarShape = RoundedCornerShape(16.dp)

@Composable
fun VideoTopBar(
    title: String,
    aspectRatio: AspectRatioMode,
    onToggleAspect: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .shadow(6.dp, BarShape)
            .clip(BarShape)
            .background(colors.surfaceRaised.copy(alpha = 0.94f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(label = "Close", onClick = onDismiss) {
            CloseIcon(tint = it, size = 20.dp)
        }
        BasicText(
            text = title,
            style = PaperInkType.bodyStrong.copy(color = colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        )
        Box(
            modifier = Modifier
                .clip(PaperInkShapes.chip)
                .background(colors.surface)
                .clickable(onClick = onToggleAspect)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AspectRatioIcon(tint = colors.ink, isFit = aspectRatio == AspectRatioMode.FIT, size = 16.dp)
                Spacer(modifier = Modifier.width(4.dp))
                BasicText(
                    text = if (aspectRatio == AspectRatioMode.FIT) "FIT" else "FILL",
                    style = PaperInkType.label.copy(color = colors.ink),
                )
            }
        }
    }
}

@Composable
fun VideoBottomBar(
    state: VideoPlayerState,
    onTogglePlay: () -> Unit,
    onSeek: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .shadow(6.dp, BarShape)
            .clip(BarShape)
            .background(colors.surfaceRaised.copy(alpha = 0.94f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction(label = if (state.isPlaying) "Pause" else "Play", onClick = onTogglePlay) {
                if (state.isPlaying) PauseIcon(tint = it, size = 20.dp) else PlayIcon(tint = it, size = 20.dp)
            }
            Spacer(modifier = Modifier.width(8.dp))
            BasicText(
                text = formatVideoTime(state.positionMs),
                style = PaperInkType.meta.copy(color = colors.ink),
            )
            Spacer(modifier = Modifier.width(8.dp))
            VideoScrubber(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                onSeek = onSeek,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            BasicText(
                text = formatVideoTime(state.durationMs),
                style = PaperInkType.meta.copy(color = colors.inkMuted),
            )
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
            .height(32.dp)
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
                .height(4.dp)
                .clip(PaperInkShapes.pill)
                .background(colors.surfaceSubtle),
        )
        // Progress fill
        Box(
            modifier = Modifier
                .width(totalWidth * progress)
                .height(4.dp)
                .clip(PaperInkShapes.pill)
                .background(colors.ink),
        )
        // Scrub thumb
        Box(
            modifier = Modifier
                .padding(start = ((totalWidth - 12.dp) * progress).coerceAtLeast(0.dp))
                .size(12.dp)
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
