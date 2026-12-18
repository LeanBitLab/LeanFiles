package org.leanbitlab.files2.ui.dialogs

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.leanbitlab.files2.data.model.AspectRatioMode
import org.leanbitlab.files2.data.model.VideoPlayerState
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.icons.ChevronRightIcon
import org.leanbitlab.files2.ui.icons.PauseIcon
import org.leanbitlab.files2.ui.icons.PlayIcon
import org.leanbitlab.files2.ui.state.VideoPlayerController
import org.leanbitlab.files2.ui.state.findActivity
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkDisabledAlpha
import org.leanbitlab.files2.ui.theme.PaperInkElevation
import org.leanbitlab.files2.ui.theme.PaperInkMotion
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun VideoPlayerDialog(
    state: VideoPlayerState,
    controller: VideoPlayerController,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val context = LocalContext.current
    val activity = remember(context) { findActivity(context) }

    DisposableEffect(activity) {
        controller.bindActivity(activity)
        onDispose {
            controller.unbindActivity()
        }
    }

    ViewerSystemBars(hideStatusBar = !state.showControls)

    BackHandler {
        controller.release()
        onDismiss()
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.release()
        }
    }

    var dragRemainderMs by remember { mutableFloatStateOf(0f) }
    var dragTotalSec by remember { mutableIntStateOf(0) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectVideoPlayerGestures(
                        onToggleControls = { controller.toggleControls() },
                        onDoubleTapLeft = { controller.skipRelative(-10) },
                        onDoubleTapRight = { controller.skipRelative(10) },
                        onDoubleTapCenter = { controller.togglePlayPause() },
                        onVerticalDragLeft = { delta -> controller.adjustBrightness(delta) },
                        onVerticalDragRight = { delta -> controller.adjustVolume(delta) },
                        onHorizontalDrag = { delta ->
                            // A drag event moves a few pixels: keep the fraction of a second left over so
                            // short swipes still seek. A full-width swipe is two minutes.
                            dragRemainderMs += delta * 120_000f
                            val whole = (dragRemainderMs / 1000f).toInt()
                            if (whole != 0) {
                                dragRemainderMs -= whole * 1000f
                                dragTotalSec += whole
                                controller.scrubRelative(whole, dragTotalSec)
                            }
                        },
                        onDragEnd = {
                            dragRemainderMs = 0f
                            dragTotalSec = 0
                            controller.pingControls()
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            val density = LocalDensity.current
            val viewportWPx = with(density) { maxWidth.toPx() }
            val viewportHPx = with(density) { maxHeight.toPx() }

            val vw = if (state.videoWidth > 0) state.videoWidth.toFloat() else viewportWPx
            val vh = if (state.videoHeight > 0) state.videoHeight.toFloat() else viewportHPx

            val widthRatio = viewportWPx / vw
            val heightRatio = viewportHPx / vh

            val scale = when (state.aspectRatio) {
                AspectRatioMode.FIT -> minOf(widthRatio, heightRatio)
                AspectRatioMode.FILL -> maxOf(widthRatio, heightRatio)
            }

            val renderWidthDp = with(density) { (vw * scale).toDp() }
            val renderHeightDp = with(density) { (vh * scale).toDp() }

            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                controller.setSurface(holder.surface)
                            }
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {}
                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                controller.setSurface(null)
                            }
                        })
                    }
                },
                modifier = Modifier.size(renderWidthDp, renderHeightDp),
            )

            // Buffering indicator
            if (state.isBuffering) {
                Box(
                    modifier = Modifier
                        .shadow(PaperInkElevation.bar, PaperInkShapes.chip)
                        .clip(PaperInkShapes.chip)
                        .background(colors.surfaceRaised.copy(alpha = 0.9f))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("LOADING...", style = PaperInkType.label.copy(color = colors.ink))
                }
            }

            // Error banner
            state.errorMessage?.let { msg ->
                Box(
                    modifier = Modifier
                        .shadow(PaperInkElevation.overlay, PaperInkShapes.dialog)
                        .clip(PaperInkShapes.dialog)
                        .background(colors.surfaceRaised)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        BasicText("PLAYBACK ERROR", style = PaperInkType.bodyStrong.copy(color = colors.ink))
                        Spacer(modifier = Modifier.height(4.dp))
                        BasicText(msg, style = PaperInkType.meta.copy(color = colors.inkMuted))
                    }
                }
            }

            // Transient gesture feedback HUD
            state.gestureFeedback?.let { feedback ->
                VideoGestureHUD(feedback = feedback, modifier = Modifier.align(Alignment.Center))
            }
        }

        // Bottom overlay bar
        AnimatedVisibility(
            visible = state.showControls,
            enter = fadeIn(tween(PaperInkMotion.EnterMs)),
            exit = fadeOut(tween(PaperInkMotion.ExitMs)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            VideoBottomBar(
                state = state,
                onSeek = { pos -> controller.seekTo(pos) },
                onPrev = { controller.previousVideo() },
                onTogglePlay = { controller.togglePlayPause() },
                onNext = { controller.nextVideo() },
                onToggleOrientationLock = { controller.toggleOrientationLock() },
                onToggleAspect = { controller.toggleAspectRatio() },
                onToggleMute = { controller.toggleMute() },
                onDismiss = {
                    controller.release()
                    onDismiss()
                },
            )
        }
    }
}

@Composable
fun VideoCenterControls(
    isPlaying: Boolean,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CenterStepButton(label = "Previous video", enabled = hasPrev, onClick = onPrev) { tint ->
            ChevronLeftIcon(tint = tint, iconSize = 20.dp)
        }
        PlayPauseButton(isPlaying = isPlaying, onClick = onTogglePlay)
        CenterStepButton(label = "Next video", enabled = hasNext, onClick = onNext) { tint ->
            ChevronRightIcon(tint = tint, iconSize = 20.dp)
        }
    }
}

@Composable
internal fun PlayPauseButton(isPlaying: Boolean, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(colors.surfaceRaised.copy(alpha = 0.90f))
            .border(1.dp, colors.hairline, CircleShape)
            .semantics { contentDescription = if (isPlaying) "Pause" else "Play" }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (isPlaying) PauseIcon(tint = colors.ink, size = 20.dp) else PlayIcon(tint = colors.ink, size = 20.dp)
    }
}

@Composable
internal fun CenterStepButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    size: Dp = 36.dp,
    icon: @Composable (Color) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Box(
        modifier = Modifier
            .size(size)
            .alpha(if (enabled) 1f else PaperInkDisabledAlpha)
            .clip(CircleShape)
            .background(colors.surfaceRaised.copy(alpha = 0.85f))
            .border(1.dp, colors.hairline, CircleShape)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon(colors.ink)
    }
}
