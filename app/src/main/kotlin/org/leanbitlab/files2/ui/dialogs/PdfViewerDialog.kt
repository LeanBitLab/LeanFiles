package org.leanbitlab.files2.ui.dialogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.PdfViewerState
import org.leanbitlab.files2.host.ExternalOpener
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.icons.ChevronRightIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.screen.FloatingBar
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.state.ImageViewerGeometry
import org.leanbitlab.files2.ui.state.PdfViewerController
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkDisabledAlpha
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
    val latestState by rememberUpdatedState(state)
    val closeAll = {
        controller.close()
        onDismiss()
    }
    BackHandler(onBack = closeAll)
    DisposableEffect(Unit) {
        onDispose { controller.close() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .imePadding(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            val density = LocalDensity.current
            val viewportWPx = with(density) { maxWidth.toPx() }
            val viewportHPx = with(density) { maxHeight.toPx() }
            val error = state.error
            val bmp = state.bitmap
            when {
                state.isEncrypted && bmp == null -> {
                    PdfUnlockCard(
                        state = state,
                        onUnlock = controller::unlock,
                        onOpenExternal = {
                            ExternalOpener.open(context, state.path)
                            closeAll()
                        },
                    )
                }
                error != null -> {
                    val btnPal = FileCategoryColors.uiAccentPalette(colors.isDark)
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
                                .background(btnPal.bg)
                                .clickable(role = Role.Button) {
                                    ExternalOpener.open(context, state.path)
                                    closeAll()
                                }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText("OPEN EXTERNALLY", style = PaperInkType.label.copy(color = btnPal.text))
                        }
                    }
                }
                bmp == null -> {
                    BasicText("LOADING...", style = PaperInkType.label.copy(color = colors.inkMuted))
                }
                else -> {
                    val contentW = bmp.width.toFloat()
                    val contentH = bmp.height.toFloat()
                    val padPx = with(density) { 8.dp.toPx() }
                    val imgViewportW = (viewportWPx - 2f * padPx).coerceAtLeast(1f)
                    val imgViewportH = (viewportHPx - 2f * padPx).coerceAtLeast(1f)
                    val fitScale = ImageViewerGeometry.calculateFitScale(imgViewportW, imgViewportH, contentW, contentH)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(state.pageIndex, viewportWPx, viewportHPx, contentW, contentH) {
                                detectLiveViewerGestures(
                                    getScale = { latestState.zoom },
                                    getOffset = { Offset(latestState.offsetX, latestState.offsetY) },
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
                                    onSingleTap = {},
                                    onSwipeNext = controller::nextPage,
                                    onSwipePrev = controller::previousPage,
                                    maxZoom = PdfViewerController.MAX_ZOOM,
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        // The controller recycles the previous page, which can still be on screen for one frame.
                        if (!bmp.isRecycled) Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Page ${state.pageIndex + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp)
                                .graphicsLayer {
                                    scaleX = state.zoom
                                    scaleY = state.zoom
                                    translationX = state.offsetX
                                    translationY = state.offsetY
                                },
                        )
                    }
                }
            }
        }
        PdfViewerBottomBar(
            state = state,
            onDismiss = closeAll,
            onPrev = controller::previousPage,
            onNext = controller::nextPage,
            onResetZoom = controller::resetZoom,
        )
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
    val zoomPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val zoomed = state.zoom > 1.05f
    val zoomBg = if (zoomed) lerp(zoomPal.bg, zoomPal.border, if (colors.isDark) 0.24f else 0.20f) else colors.surfaceRaised
    val meta = when {
        state.pageCount > 0 -> "PAGE ${state.pageIndex + 1} / ${state.pageCount} · ${String.format("%.1fx", state.zoom)}"
        state.isEncrypted -> "LOCKED PDF"
        state.loading -> "OPENING PDF"
        else -> "PDF"
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = state.name,
                style = PaperInkType.label.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            BasicText(meta, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1)
        }
        FloatingBar(horizontalArrangement = Arrangement.SpaceBetween) {
            Box(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(PaperInkShapes.button)
                    .alpha(if (zoomed) 1f else PaperInkDisabledAlpha)
                    .background(zoomBg, PaperInkShapes.button)
                    .clickable(enabled = zoomed, role = Role.Button, onClick = onResetZoom)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("1.0x", style = PaperInkType.label.copy(color = if (zoomed) zoomPal.text else colors.ink))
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
            IconAction(
                label = "Close PDF",
                contentColor = FileCategoryColors.closeStroke(colors.isDark),
                onClick = onDismiss,
            ) {
                CloseIcon(tint = it, size = 18.dp)
            }
        }
    }
}

@Composable
private fun PdfPageButton(enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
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
