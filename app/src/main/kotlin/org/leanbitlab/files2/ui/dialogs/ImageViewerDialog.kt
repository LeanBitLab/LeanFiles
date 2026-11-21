package org.leanbitlab.files2.ui.dialogs

import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.leanbitlab.files2.data.model.ImageLoadResult
import org.leanbitlab.files2.data.model.ImageViewerState
import org.leanbitlab.files2.ui.state.ImageViewerController
import org.leanbitlab.files2.ui.state.ImageViewerGeometry
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun ImageViewerDialog(
    state: ImageViewerState,
    controller: ImageViewerController,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current

    BackHandler {
        when {
            state.showExifDrawer -> controller.toggleExif()
            state.zoomPan.scale > 1.05f -> controller.resetZoom()
            else -> onDismiss()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val viewportWPx = with(density) { maxWidth.toPx() }
            val viewportHPx = with(density) { maxHeight.toPx() }

            var dragAccumulatorX by remember { mutableFloatStateOf(0f) }

            val contentW = when (val res = state.loadResult) {
                is ImageLoadResult.Success.Still -> res.width.toFloat()
                is ImageLoadResult.Success.Animated -> res.width.toFloat()
                else -> viewportWPx
            }
            val contentH = when (val res = state.loadResult) {
                is ImageLoadResult.Success.Still -> res.height.toFloat()
                is ImageLoadResult.Success.Animated -> res.height.toFloat()
                else -> viewportHPx
            }
            val fitScale = ImageViewerGeometry.calculateFitScale(viewportWPx, viewportHPx, contentW, contentH)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .pointerInput(state.currentIndex, state.zoomPan.scale, viewportWPx) {
                        detectTapGestures(
                            onTap = { offset ->
                                if (state.zoomPan.scale <= 1.05f) {
                                    val edgeThreshold = viewportWPx * 0.20f
                                    when {
                                        offset.x < edgeThreshold -> controller.previous()
                                        offset.x > viewportWPx - edgeThreshold -> controller.next()
                                        else -> controller.toggleChrome()
                                    }
                                } else {
                                    controller.toggleChrome()
                                }
                            },
                            onDoubleTap = { tapOffset ->
                                controller.toggleDoubleTapZoom(
                                    tapOffset = tapOffset,
                                    viewportW = viewportWPx,
                                    viewportH = viewportHPx,
                                    contentW = contentW,
                                    contentH = contentH,
                                    fitScale = fitScale,
                                )
                            },
                        )
                    }
                    .pointerInput(state.currentIndex, state.zoomPan.scale, state.zoomPan.offsetX, state.zoomPan.offsetY) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val oldScale = state.zoomPan.scale
                            val newScale = (oldScale * zoom).coerceIn(1.0f, 5.0f)

                            if (oldScale <= 1.05f && newScale <= 1.05f) {
                                dragAccumulatorX += pan.x
                                if (dragAccumulatorX > 160f) {
                                    dragAccumulatorX = 0f
                                    controller.previous()
                                } else if (dragAccumulatorX < -160f) {
                                    dragAccumulatorX = 0f
                                    controller.next()
                                }
                            } else {
                                dragAccumulatorX = 0f
                                val clamped = ImageViewerGeometry.calculateFocalZoomPan(
                                    oldScale = oldScale,
                                    newScale = newScale,
                                    pan = pan,
                                    centroid = centroid,
                                    currentOffset = androidx.compose.ui.geometry.Offset(state.zoomPan.offsetX, state.zoomPan.offsetY),
                                    viewportW = viewportWPx,
                                    viewportH = viewportHPx,
                                    contentW = contentW,
                                    contentH = contentH,
                                    fitScale = fitScale,
                                )
                                controller.updateZoomPan(newScale, clamped)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                when (val res = state.loadResult) {
                    is ImageLoadResult.Success.Still -> {
                        Image(
                            bitmap = res.bitmap.asImageBitmap(),
                            contentDescription = state.currentItem?.name ?: "Image",
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = state.zoomPan.scale
                                    scaleY = state.zoomPan.scale
                                    translationX = state.zoomPan.offsetX
                                    translationY = state.zoomPan.offsetY
                                },
                        )
                    }
                    is ImageLoadResult.Success.Animated -> {
                        AndroidView(
                            factory = { ctx ->
                                ImageView(ctx).apply {
                                    adjustViewBounds = true
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                    setImageDrawable(res.drawable)
                                }
                            },
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = state.zoomPan.scale
                                    scaleY = state.zoomPan.scale
                                    translationX = state.zoomPan.offsetX
                                    translationY = state.zoomPan.offsetY
                                },
                        )
                    }
                    is ImageLoadResult.Loading -> {
                        BasicText(
                            text = "LOADING IMAGE...",
                            style = PaperInkType.label.copy(color = colors.inkMuted),
                        )
                    }
                    is ImageLoadResult.Error -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp),
                        ) {
                            BasicText(
                                text = "FAILED TO LOAD IMAGE",
                                style = PaperInkType.label.copy(color = colors.ink),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            BasicText(
                                text = res.message,
                                style = PaperInkType.meta.copy(color = colors.inkMuted),
                            )
                        }
                    }
                }
            }

            if (state.showChrome) {
                ImageViewerBottomBar(
                    state = state,
                    controller = controller,
                    onDismiss = onDismiss,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }

            if (state.showExifDrawer) {
                ImageViewerExifSheet(
                    exif = state.exif,
                    onDismiss = controller::toggleExif,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (state.showChrome) 64.dp else 0.dp),
                )
            }
        }
    }
}
