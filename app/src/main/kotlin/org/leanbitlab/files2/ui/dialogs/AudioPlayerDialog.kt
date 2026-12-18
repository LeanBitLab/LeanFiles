package org.leanbitlab.files2.ui.dialogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.AudioPlayerState
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.icons.ChevronRightIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.screen.FloatingBar
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.state.AudioPlayerController
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkDisabledAlpha
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun AudioPlayerDialog(
    state: AudioPlayerState,
    controller: AudioPlayerController,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val closeAll = {
        controller.release()
        onDismiss()
    }
    BackHandler(onBack = closeAll)
    DisposableEffect(Unit) {
        onDispose { controller.release() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(PaperInkShapes.dialog)
                    .background(colors.surface)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(PaperInkShapes.bar)
                        .background(colors.surfaceRaised),
                    contentAlignment = Alignment.Center,
                ) {
                    MusicNoteGlyph(tint = colors.ink)
                }
                Spacer(Modifier.height(18.dp))
                BasicText(
                    text = state.title,
                    style = PaperInkType.title.copy(color = colors.ink),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val subtitle = when {
                    state.error != null -> state.error
                    state.trackCount > 1 -> "TRACK ${state.trackIndex + 1} OF ${state.trackCount}"
                    else -> "AUDIO PLAYER"
                }
                BasicText(
                    text = subtitle,
                    style = PaperInkType.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
                Spacer(Modifier.height(22.dp))
                AudioScrubber(
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    enabled = state.isPrepared,
                    onSeek = controller::seekTo,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(formatVideoTime(state.positionMs.toInt()), style = PaperInkType.meta.copy(color = colors.inkMuted))
                    BasicText(formatVideoTime(state.durationMs.toInt()), style = PaperInkType.meta.copy(color = colors.inkMuted))
                }
            }
        }

        FloatingBar(horizontalArrangement = Arrangement.SpaceBetween) {
            Box(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(PaperInkShapes.button)
                    .background(if (state.repeatOne) colors.inverseBg else colors.surfaceRaised)
                    .clickable(role = Role.Button, onClick = controller::toggleRepeat)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = if (state.repeatOne) "1x ON" else "1x",
                    style = PaperInkType.label.copy(color = if (state.repeatOne) colors.inverseInk else colors.ink),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrackStepButton(enabled = state.hasPrev, onClick = controller::previousTrack) {
                    ChevronLeftIcon(tint = colors.ink, iconSize = 22.dp)
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(PaperInkShapes.button)
                        .background(colors.inverseBg)
                        .clickable(enabled = state.isPrepared, role = Role.Button, onClick = controller::togglePlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    PlayPauseGlyph(isPlaying = state.isPlaying, tint = colors.inverseInk)
                }
                Spacer(Modifier.width(8.dp))
                TrackStepButton(enabled = state.hasNext, onClick = controller::nextTrack) {
                    ChevronRightIcon(tint = colors.ink, iconSize = 22.dp)
                }
            }
            IconAction(
                label = "Close player",
                contentColor = FileCategoryColors.closeStroke(colors.isDark),
                onClick = closeAll,
            ) {
                CloseIcon(tint = it, size = 18.dp)
            }
        }
    }
}

@Composable
private fun TrackStepButton(enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .alpha(if (enabled) 1f else PaperInkDisabledAlpha)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun AudioScrubber(
    positionMs: Long,
    durationMs: Long,
    enabled: Boolean,
    onSeek: (Long) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    var widthPx by remember { mutableFloatStateOf(1f) }
    val fraction = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled, durationMs) {
                if (!enabled || durationMs <= 0L) return@pointerInput
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                    onSeek((frac * durationMs).toLong())
                }
            }
            .pointerInput(enabled, durationMs) {
                if (!enabled || durationMs <= 0L) return@pointerInput
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val frac = (change.position.x / widthPx).coerceIn(0f, 1f)
                    onSeek((frac * durationMs).toLong())
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(PaperInkShapes.pill)
                .background(colors.surfaceRaised),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .clip(PaperInkShapes.pill)
                    .background(colors.ink),
            )
        }
    }
}

@Composable
private fun PlayPauseGlyph(isPlaying: Boolean, tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        if (isPlaying) {
            val barW = size.width * 0.22f
            val h = size.height * 0.7f
            val top = (size.height - h) / 2f
            drawRect(tint, Offset(size.width * 0.22f, top), androidx.compose.ui.geometry.Size(barW, h))
            drawRect(tint, Offset(size.width * 0.56f, top), androidx.compose.ui.geometry.Size(barW, h))
        } else {
            val path = Path().apply {
                moveTo(size.width * 0.25f, size.height * 0.15f)
                lineTo(size.width * 0.85f, size.height * 0.5f)
                lineTo(size.width * 0.25f, size.height * 0.85f)
                close()
            }
            drawPath(path, color = tint)
        }
    }
}

@Composable
private fun MusicNoteGlyph(tint: Color) {
    Canvas(modifier = Modifier.size(28.dp)) {
        val sw = 2.dp.toPx()
        val stemX = size.width * 0.58f
        drawLine(tint, Offset(stemX, size.height * 0.2f), Offset(stemX, size.height * 0.72f), strokeWidth = sw, cap = StrokeCap.Round)
        val flag = Path().apply {
            moveTo(stemX, size.height * 0.2f)
            lineTo(size.width * 0.82f, size.height * 0.34f)
        }
        drawPath(flag, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(tint, radius = size.width * 0.16f, center = Offset(size.width * 0.42f, size.height * 0.72f))
    }
}
