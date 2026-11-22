package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.PointerInputScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.leanbitlab.files2.ui.state.ImageViewerGeometry
import kotlin.math.hypot

/**
 * Continuous live multi-touch gesture detector for image viewer.
 *
 * Supports:
 * - Immediate live 2-finger focal pinch-to-zoom and pan on every pointer move event.
 * - Single-finger panning when zoomed in (> 1.05x).
 * - Single-finger horizontal swiping when at fit scale (<= 1.05x).
 * - Double-tap zoom toggle at tap point.
 * - Single-tap (edge tap for prev/next, center for chrome toggle).
 */
suspend fun PointerInputScope.detectLiveViewerGestures(
    getScale: () -> Float,
    getOffset: () -> Offset,
    viewportW: Float,
    viewportH: Float,
    contentW: Float,
    contentH: Float,
    fitScale: Float,
    onZoomPan: (scale: Float, offset: Offset) -> Unit,
    onDoubleTap: (tapOffset: Offset) -> Unit,
    onSingleTap: (tapOffset: Offset) -> Unit,
    onSwipeNext: () -> Unit,
    onSwipePrev: () -> Unit,
) {
    coroutineScope {
        var pendingTapJob: Job? = null
        var lastTapTime = 0L
        var lastTapOffset = Offset.Zero

        awaitEachGesture {
            val firstDown = awaitFirstDown(requireUnconsumed = false)
            val startPos = firstDown.position
            var prevPos = startPos
            var isMultiTouch = false
            var movedPastSlop = false
            var swipeAccumulatorX = 0f

            var localScale = getScale()
            var localOffset = getOffset()

            while (true) {
                val event = awaitPointerEvent()
                val pressedPointers = event.changes.filter { it.pressed }
                if (pressedPointers.isEmpty()) {
                    break
                }

                if (pressedPointers.size >= 2) {
                    isMultiTouch = true
                    pendingTapJob?.cancel()

                    val zoomDelta = event.calculateZoom()
                    val panDelta = event.calculatePan()
                    val curCentroid = event.calculateCentroid(useCurrent = true)

                    if (zoomDelta != 1.0f || panDelta != Offset.Zero) {
                        val oldScale = localScale
                        val newScale = (oldScale * zoomDelta).coerceIn(1.0f, 5.0f)
                        val centroid = if (curCentroid.isSpecified) curCentroid else Offset(viewportW / 2f, viewportH / 2f)
                        val clamped = ImageViewerGeometry.calculateFocalZoomPan(
                            oldScale = oldScale,
                            newScale = newScale,
                            pan = panDelta,
                            centroid = centroid,
                            currentOffset = localOffset,
                            viewportW = viewportW,
                            viewportH = viewportH,
                            contentW = contentW,
                            contentH = contentH,
                            fitScale = fitScale,
                        )
                        localScale = newScale
                        localOffset = clamped
                        onZoomPan(localScale, localOffset)
                    }
                    event.changes.forEach { it.consume() }
                } else if (pressedPointers.size == 1) {
                    val p = pressedPointers[0]
                    val curPos = p.position
                    val delta = curPos - prevPos

                    if (isMultiTouch) {
                        prevPos = curPos
                        continue
                    }

                    val motion = hypot(curPos.x - startPos.x, curPos.y - startPos.y)
                    if (!movedPastSlop && motion > 18f) {
                        movedPastSlop = true
                        pendingTapJob?.cancel()
                    }

                    if (movedPastSlop) {
                        if (localScale > 1.05f) {
                            val clamped = ImageViewerGeometry.clampPan(
                                viewportW = viewportW,
                                viewportH = viewportH,
                                contentW = contentW,
                                contentH = contentH,
                                scale = fitScale * localScale,
                                rawOffsetX = localOffset.x + delta.x,
                                rawOffsetY = localOffset.y + delta.y,
                            )
                            localOffset = clamped
                            onZoomPan(localScale, localOffset)
                            p.consume()
                        } else {
                            swipeAccumulatorX += delta.x
                            p.consume()
                        }
                    }
                    prevPos = curPos
                }
            }

            if (!isMultiTouch && !movedPastSlop) {
                val now = System.currentTimeMillis()
                val isDoubleTap = (now - lastTapTime < 280L) &&
                    (hypot(startPos.x - lastTapOffset.x, startPos.y - lastTapOffset.y) < 60f)

                if (isDoubleTap) {
                    pendingTapJob?.cancel()
                    pendingTapJob = null
                    lastTapTime = 0L
                    onDoubleTap(startPos)
                } else {
                    lastTapTime = now
                    lastTapOffset = startPos
                    pendingTapJob?.cancel()
                    pendingTapJob = launch {
                        delay(200L)
                        onSingleTap(startPos)
                    }
                }
            } else if (!isMultiTouch && movedPastSlop && localScale <= 1.05f) {
                if (swipeAccumulatorX > 140f) {
                    onSwipePrev()
                } else if (swipeAccumulatorX < -140f) {
                    onSwipeNext()
                }
            }
        }
    }
}
