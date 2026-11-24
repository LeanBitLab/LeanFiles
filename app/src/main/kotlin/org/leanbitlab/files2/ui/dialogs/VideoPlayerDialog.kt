package org.leanbitlab.files2.ui.dialogs

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.leanbitlab.files2.data.model.AspectRatioMode
import org.leanbitlab.files2.data.model.VideoPlayerState
import org.leanbitlab.files2.ui.state.VideoPlayerController
import org.leanbitlab.files2.ui.state.findActivity
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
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

    BackHandler {
        controller.release()
        onDismiss()
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.release()
        }
    }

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
                            val seekStep = (delta * 60).toInt().coerceIn(-120, 120)
                            controller.skipRelative(seekStep)
                        },
                        onDragEnd = { controller.pingControls() },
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
                        .shadow(6.dp, PaperInkShapes.chip)
                        .clip(PaperInkShapes.chip)
                        .background(colors.surfaceRaised.copy(alpha = 0.9f))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText("Loading...", style = PaperInkType.label.copy(color = colors.ink))
                }
            }

            // Error banner
            state.errorMessage?.let { msg ->
                Box(
                    modifier = Modifier
                        .shadow(8.dp, PaperInkShapes.dialog)
                        .clip(PaperInkShapes.dialog)
                        .background(colors.surfaceRaised)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        BasicText("Playback Error", style = PaperInkType.bodyStrong.copy(color = colors.ink))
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

        // Overlay Controls
        AnimatedVisibility(
            visible = state.showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            VideoTopBar(
                title = state.title,
                aspectRatio = state.aspectRatio,
                onToggleAspect = { controller.toggleAspectRatio() },
                onDismiss = {
                    controller.release()
                    onDismiss()
                },
            )
        }

        AnimatedVisibility(
            visible = state.showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            VideoBottomBar(
                state = state,
                onTogglePlay = { controller.togglePlayPause() },
                onSeek = { pos -> controller.seekTo(pos) },
            )
        }
    }
}
