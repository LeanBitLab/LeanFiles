package org.leanbitlab.files2.ui.state

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.min

object ImageViewerGeometry {

    fun calculateFitScale(
        viewportW: Float,
        viewportH: Float,
        contentW: Float,
        contentH: Float,
    ): Float {
        if (viewportW <= 0f || viewportH <= 0f || contentW <= 0f || contentH <= 0f) return 1.0f
        return min(viewportW / contentW, viewportH / contentH)
    }

    fun clampPan(
        viewportW: Float,
        viewportH: Float,
        contentW: Float,
        contentH: Float,
        scale: Float,
        rawOffsetX: Float,
        rawOffsetY: Float,
    ): Offset {
        if (viewportW <= 0f || viewportH <= 0f || contentW <= 0f || contentH <= 0f || scale <= 0f) {
            return Offset.Zero
        }

        val scaledW = contentW * scale
        val scaledH = contentH * scale

        val clampedX = if (scaledW <= viewportW) {
            0.0f
        } else {
            val maxOffset = (scaledW - viewportW) / 2.0f
            rawOffsetX.coerceIn(-maxOffset, maxOffset)
        }

        val clampedY = if (scaledH <= viewportH) {
            0.0f
        } else {
            val maxOffset = (scaledH - viewportH) / 2.0f
            rawOffsetY.coerceIn(-maxOffset, maxOffset)
        }

        return Offset(clampedX, clampedY)
    }

    fun calculateFocalZoomPan(
        oldScale: Float,
        newScale: Float,
        pan: Offset,
        centroid: Offset,
        currentOffset: Offset,
        viewportW: Float,
        viewportH: Float,
        contentW: Float,
        contentH: Float,
        fitScale: Float,
    ): Offset {
        val scaleFactor = if (oldScale > 0.0001f) newScale / oldScale else 1.0f
        val focusX = centroid.x - viewportW / 2.0f
        val focusY = centroid.y - viewportH / 2.0f

        val rawX = focusX - (focusX - currentOffset.x) * scaleFactor + pan.x
        val rawY = focusY - (focusY - currentOffset.y) * scaleFactor + pan.y

        return clampPan(
            viewportW = viewportW,
            viewportH = viewportH,
            contentW = contentW,
            contentH = contentH,
            scale = fitScale * newScale,
            rawOffsetX = rawX,
            rawOffsetY = rawY,
        )
    }

    fun calculateDoubleTapOffset(
        targetScale: Float,
        tapOffset: Offset,
        viewportW: Float,
        viewportH: Float,
        contentW: Float,
        contentH: Float,
        fitScale: Float,
    ): Offset {
        val focusX = tapOffset.x - viewportW / 2.0f
        val focusY = tapOffset.y - viewportH / 2.0f
        val rawX = -focusX * (targetScale - 1.0f)
        val rawY = -focusY * (targetScale - 1.0f)

        return clampPan(
            viewportW = viewportW,
            viewportH = viewportH,
            contentW = contentW,
            contentH = contentH,
            scale = fitScale * targetScale,
            rawOffsetX = rawX,
            rawOffsetY = rawY,
        )
    }

    fun calculateContentBounds(
        viewportW: Float,
        viewportH: Float,
        contentW: Float,
        contentH: Float,
        scale: Float,
        offset: Offset,
    ): Rect {
        val scaledW = contentW * scale
        val scaledH = contentH * scale
        val centerX = viewportW / 2.0f + offset.x
        val centerY = viewportH / 2.0f + offset.y
        val left = centerX - scaledW / 2.0f
        val top = centerY - scaledH / 2.0f
        return Rect(left, top, left + scaledW, top + scaledH)
    }
}
