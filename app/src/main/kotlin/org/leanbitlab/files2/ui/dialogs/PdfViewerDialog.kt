package org.leanbitlab.files2.ui.dialogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.PdfViewerState
import org.leanbitlab.files2.host.ExternalOpener
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.icons.ChevronRightIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.screen.FloatingBar
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.state.PdfViewerController
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun PdfViewerDialog(
    state: PdfViewerState,
    controller: PdfViewerController,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val context = LocalContext.current
    val closeAll = {
        controller.close()
        onDismiss()
    }
    BackHandler(onBack = closeAll)
    DisposableEffect(Unit) {
        onDispose { controller.close() }
    }

    var panX by remember(state.pageIndex) { mutableFloatStateOf(0f) }
    var panY by remember(state.pageIndex) { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding(),
    ) {
        PdfViewerTopBar(state)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            val error = state.error
            val bmp = state.bitmap
            when {
                error != null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        BasicText(error, style = PaperInkType.body.copy(color = colors.inkMuted))
                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(PaperInkShapes.button)
                                .background(colors.inverseBg)
                                .clickable(role = Role.Button) {
                                    ExternalOpener.open(context, state.path)
                                    closeAll()
                                }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText("OPEN EXTERNALLY", style = PaperInkType.label.copy(color = colors.inverseInk))
                        }
                    }
                }
                bmp == null -> {
                    BasicText("LOADING", style = PaperInkType.label.copy(color = colors.inkMuted))
                }
                else -> {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Page ${state.pageIndex + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .pointerInput(state.pageIndex) {
                                detectTransformGestures { _, pan, zoomDelta, _ ->
                                    val nextZoom = (state.zoom * zoomDelta).coerceIn(1f, 4f)
                                    controller.setZoom(nextZoom)
                                    if (nextZoom > 1f) {
                                        panX += pan.x
                                        panY += pan.y
                                    } else {
                                        panX = 0f
                                        panY = 0f
                                    }
                                }
                            }
                            .pointerInput(state.pageIndex) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        val next = if (state.zoom > 1.2f) 1f else 2f
                                        controller.setZoom(next)
                                        if (next == 1f) {
                                            panX = 0f
                                            panY = 0f
                                        }
                                    },
                                )
                            }
                            .graphicsLayer {
                                scaleX = state.zoom
                                scaleY = state.zoom
                                translationX = panX
                                translationY = panY
                            },
                    )
                }
            }
        }
        PdfViewerBottomBar(
            state = state,
            onDismiss = closeAll,
            onPrev = controller::previousPage,
            onNext = controller::nextPage,
            onResetZoom = {
                controller.setZoom(1f)
                panX = 0f
                panY = 0f
            },
        )
    }
}

@Composable
private fun PdfViewerTopBar(state: PdfViewerState) {
    val colors = LocalPaperInkColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        BasicText(
            text = state.name,
            style = PaperInkType.label.copy(color = colors.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = when {
            state.pageCount > 0 -> "PAGE ${state.pageIndex + 1} / ${state.pageCount} · ${String.format("%.1fx", state.zoom)}"
            state.loading -> "OPENING PDF"
            else -> "PDF"
        }
        BasicText(meta, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1)
    }
}

@Composable
private fun PdfViewerBottomBar(
    state: PdfViewerState,
    onDismiss: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onResetZoom: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    FloatingBar(horizontalArrangement = Arrangement.SpaceBetween) {
        Box(
            modifier = Modifier
                .heightIn(min = 38.dp)
                .clip(PaperInkShapes.button)
                .alpha(if (state.zoom > 1.05f) 1f else 0.4f)
                .background(colors.surfaceRaised, PaperInkShapes.button)
                .clickable(enabled = state.zoom > 1.05f, role = Role.Button, onClick = onResetZoom)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText("1.0x", style = PaperInkType.label.copy(color = colors.ink))
        }
        if (state.pageCount > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PdfPageButton(enabled = state.hasPrev && !state.loading, onClick = onPrev) {
                    ChevronLeftIcon(tint = colors.ink, iconSize = 22.dp)
                }
                BasicText(
                    text = "${state.pageIndex + 1} / ${state.pageCount}",
                    style = PaperInkType.meta.copy(color = colors.ink),
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                PdfPageButton(enabled = state.hasNext && !state.loading, onClick = onNext) {
                    ChevronRightIcon(tint = colors.ink, iconSize = 22.dp)
                }
            }
        }
        IconAction(label = "Close PDF", onClick = onDismiss) {
            CloseIcon(tint = it, size = 18.dp)
        }
    }
}

@Composable
private fun PdfPageButton(enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .alpha(if (enabled) 1f else 0.3f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
