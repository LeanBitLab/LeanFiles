package org.leanbitlab.files2.ui.dialogs

import androidx.compose.runtime.key
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.leanbitlab.files2.data.model.ImageLoadResult
import org.leanbitlab.files2.data.model.ImageViewerState
import org.leanbitlab.files2.ui.state.ImageViewerController
import org.leanbitlab.files2.ui.state.ImageViewerGeometry
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun ImageViewerDialog(
    state: ImageViewerState,
    controller: ImageViewerController,
    onDismiss: () -> Unit,
) {
    val latestState by rememberUpdatedState(state)

    ViewerSystemBars(hideStatusBar = false)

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
            .background(Color.Black),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val viewportWPx = with(density) { maxWidth.toPx() }
            val viewportHPx = with(density) { maxHeight.toPx() }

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
                    .pointerInput(state.currentIndex, viewportWPx, viewportHPx, contentW, contentH) {
                        detectLiveViewerGestures(
                            getScale = { latestState.zoomPan.scale },
                            getOffset = { Offset(latestState.zoomPan.offsetX, latestState.zoomPan.offsetY) },
                            viewportW = viewportWPx,
                            viewportH = viewportHPx,
                            contentW = contentW,
                            contentH = contentH,
                            fitScale = fitScale,
                            onZoomPan = { scale, offset -> controller.updateZoomPan(scale, offset) },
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
                            onSingleTap = { tapOffset ->
                                if (latestState.zoomPan.scale <= 1.05f) {
                                    val edgeThreshold = viewportWPx * 0.20f
                                    when {
                                        tapOffset.x < edgeThreshold -> controller.previous()
                                        tapOffset.x > viewportWPx - edgeThreshold -> controller.next()
                                        else -> controller.toggleChrome()
                                    }
                                } else {
                                    controller.toggleChrome()
                                }
                            },
                            onSwipeNext = { controller.next() },
                            onSwipePrev = { controller.previous() },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                when (val res = state.loadResult) {
                    is ImageLoadResult.Success.Still -> {
                        // This state can be a step behind the controller, which may have freed the image.
                        if (!res.bitmap.isRecycled) {
                            DisposableEffect(res) {
                                controller.onImageShown(res)
                                onDispose { controller.onImageHidden(res) }
                            }
                            Image(
                                bitmap = res.bitmap.asImageBitmap(),
                                contentDescription = state.currentItem?.name ?: "Image",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = state.zoomPan.scale
                                        scaleY = state.zoomPan.scale
                                        translationX = state.zoomPan.offsetX
                                        translationY = state.zoomPan.offsetY
                                    },
                            )
                        }
                    }
                    is ImageLoadResult.Success.Animated -> {
                        key(res.drawable) {
                            AndroidView(
                                factory = { ctx ->
                                    ImageView(ctx).apply {
                                        scaleType = ImageView.ScaleType.FIT_CENTER
                                        setImageDrawable(res.drawable)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = state.zoomPan.scale
                                        scaleY = state.zoomPan.scale
                                        translationX = state.zoomPan.offsetX
                                        translationY = state.zoomPan.offsetY
                                    },
                            )
                        }
                    }
                    is ImageLoadResult.Loading -> {
                        BasicText(
                            text = "LOADING...",
                            style = PaperInkType.label.copy(color = Color.White.copy(alpha = 0.7f)),
                        )
                    }
                    is ImageLoadResult.Error -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp),
                        ) {
                            BasicText(
                                text = "FAILED TO LOAD IMAGE",
                                style = PaperInkType.label.copy(color = Color.White),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            BasicText(
                                text = res.message,
                                style = PaperInkType.meta.copy(color = Color.White.copy(alpha = 0.7f)),
                            )
                        }
                    }
                }
            }

            val sheetMaxHeight = (maxHeight * 0.55f).coerceAtLeast(180.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
            ) {
                if (state.showExifDrawer) {
                    ImageViewerExifSheet(
                        exif = state.exif,
                        onDismiss = controller::toggleExif,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = sheetMaxHeight)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .then(if (!state.showChrome) Modifier.navigationBarsPadding() else Modifier),
                    )
                }

                if (state.showChrome) {
                    ImageViewerBottomBar(
                        state = state,
                        controller = controller,
                        onDismiss = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
