package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

suspend fun PointerInputScope.detectVideoPlayerGestures(
    onToggleControls: () -> Unit,
    onDoubleTapLeft: () -> Unit,
    onDoubleTapRight: () -> Unit,
    onDoubleTapCenter: () -> Unit,
    onVerticalDragLeft: (deltaFraction: Float) -> Unit,
    onVerticalDragRight: (deltaFraction: Float) -> Unit,
    onHorizontalDrag: (deltaFraction: Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    coroutineScope {
        var pendingTapJob: Job? = null
        var lastTapTime = 0L
        var lastTapPos = Offset.Zero

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val startPos = down.position
            var prevPos = startPos
            var isDrag = false
            var isHorizontal = false
            var isVertical = false
            val touchSlop = 16f

            while (true) {
                val event = awaitPointerEvent()
                // Follow the finger that started the gesture, or a second finger makes the value jump.
                val pressed = event.changes.filter { it.pressed && it.id == down.id }
                if (pressed.isEmpty()) break

                val currPos = pressed.first().position
                val totalDx = currPos.x - startPos.x
                val totalDy = currPos.y - startPos.y

                if (!isDrag) {
                    if (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop) {
                        isDrag = true
                        // Count the distance already covered by the touch slop, so a short swipe still moves.
                        prevPos = startPos
                        pendingTapJob?.cancel()
                        if (abs(totalDx) > abs(totalDy)) {
                            isHorizontal = true
                        } else {
                            isVertical = true
                        }
                    }
                }

                if (isDrag) {
                    val stepDx = currPos.x - prevPos.x
                    val stepDy = currPos.y - prevPos.y

                    if (isHorizontal) {
                        val deltaFraction = stepDx / size.width.coerceAtLeast(1)
                        onHorizontalDrag(deltaFraction)
                    } else if (isVertical) {
                        val deltaFraction = -stepDy / size.height.coerceAtLeast(1)
                        if (startPos.x < size.width * 0.5f) {
                            onVerticalDragLeft(deltaFraction)
                        } else {
                            onVerticalDragRight(deltaFraction)
                        }
                    }
                    pressed.forEach { it.consume() }
                }
                prevPos = currPos
            }

            if (isDrag) {
                onDragEnd()
            } else {
                val now = System.currentTimeMillis()
                val upPos = prevPos
                val isQuickDoubleTap = (now - lastTapTime < 320L) && ((upPos - lastTapPos).getDistance() < 100f)

                if (isQuickDoubleTap) {
                    pendingTapJob?.cancel()
                    lastTapTime = 0L
                    val x = upPos.x
                    val w = size.width
                    when {
                        x < w * 0.35f -> onDoubleTapLeft()
                        x > w * 0.65f -> onDoubleTapRight()
                        else -> onDoubleTapCenter()
                    }
                } else {
                    lastTapTime = now
                    lastTapPos = upPos
                    pendingTapJob?.cancel()
                    pendingTapJob = launch {
                        delay(320L) // not shorter than the double-tap window
                        onToggleControls()
                    }
                }
            }
        }
    }
}
