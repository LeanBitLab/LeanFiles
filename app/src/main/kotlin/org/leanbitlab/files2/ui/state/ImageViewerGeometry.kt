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
