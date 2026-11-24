package org.leanbitlab.files2.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private fun DrawScope.strokeWidthPx(): Float = (size.minDimension / 24f) * 1.5f
private fun DrawScope.sx(x: Float): Float = (x / 24f) * size.width
private fun DrawScope.sy(y: Float): Float = (y / 24f) * size.height

@Composable
fun BrightnessIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        drawCircle(
            color = tint,
            radius = sx(4f),
            center = Offset(sx(12f), sy(12f)),
            style = Stroke(width = sw)
        )
        // 8 radiating rays
        drawLine(tint, Offset(sx(12f), sy(2f)), Offset(sx(12f), sy(5f)), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(sx(12f), sy(19f)), Offset(sx(12f), sy(22f)), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(sx(2f), sy(12f)), Offset(sx(5f), sy(12f)), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(sx(19f), sy(12f)), Offset(sx(22f), sy(12f)), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(sx(5f), sy(5f)), Offset(sx(7f), sy(7f)), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(sx(17f), sy(17f)), Offset(sx(19f), sy(19f)), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(sx(5f), sy(19f)), Offset(sx(7f), sy(17f)), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(sx(17f), sy(7f)), Offset(sx(19f), sy(5f)), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun VolumeIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        val speaker = Path().apply {
            moveTo(sx(4f), sy(9f))
            lineTo(sx(8f), sy(9f))
            lineTo(sx(13f), sy(5f))
            lineTo(sx(13f), sy(19f))
            lineTo(sx(8f), sy(15f))
            lineTo(sx(4f), sy(15f))
            close()
        }
        drawPath(speaker, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Sound waves
        val arc1 = Path().apply {
            arcTo(Rect(sx(13f), sy(8f), sx(19f), sy(16f)), -45f, 90f, false)
        }
        drawPath(arc1, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round))

        val arc2 = Path().apply {
            arcTo(Rect(sx(15f), sy(5f), sx(23f), sy(19f)), -45f, 90f, false)
        }
        drawPath(arc2, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round))
    }
}

@Composable
fun VolumeMuteIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        val speaker = Path().apply {
            moveTo(sx(4f), sy(9f))
            lineTo(sx(8f), sy(9f))
            lineTo(sx(13f), sy(5f))
            lineTo(sx(13f), sy(19f))
            lineTo(sx(8f), sy(15f))
            lineTo(sx(4f), sy(15f))
            close()
        }
        drawPath(speaker, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Mute X
        drawLine(tint, Offset(sx(16f), sy(9f)), Offset(sx(22f), sy(15f)), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(sx(22f), sy(9f)), Offset(sx(16f), sy(15f)), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun AspectRatioIcon(tint: Color, isFit: Boolean, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        // Screen frame
        val frame = Path().apply {
            moveTo(sx(3f), sy(6f))
            lineTo(sx(21f), sy(6f))
            lineTo(sx(21f), sy(18f))
            lineTo(sx(3f), sy(18f))
            close()
        }
        drawPath(frame, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))

        if (isFit) {
            // Horizontal bars to indicate letterboxing/fit
            drawLine(tint, Offset(sx(6f), sy(8f)), Offset(sx(18f), sy(8f)), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(sx(6f), sy(16f)), Offset(sx(18f), sy(16f)), strokeWidth = sw, cap = StrokeCap.Round)
        } else {
            // Expand arrows pointing outward to corners
            drawLine(tint, Offset(sx(6f), sy(9f)), Offset(sx(9f), sy(9f)), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(sx(6f), sy(9f)), Offset(sx(6f), sy(12f)), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(sx(18f), sy(15f)), Offset(sx(15f), sy(15f)), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(sx(18f), sy(15f)), Offset(sx(18f), sy(12f)), strokeWidth = sw, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun Forward10Icon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        // Clockwise arc
        val arc = Path().apply {
            arcTo(Rect(sx(4f), sy(4f), sx(20f), sy(20f)), -200f, 250f, false)
        }
        drawPath(arc, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round))
        // Arrow head pointing right
        val arrow = Path().apply {
            moveTo(sx(12f), sy(1f))
            lineTo(sx(15f), sy(4f))
            lineTo(sx(12f), sy(7f))
        }
        drawPath(arrow, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun Replay10Icon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        // Counter-clockwise arc
        val arc = Path().apply {
            arcTo(Rect(sx(4f), sy(4f), sx(20f), sy(20f)), 20f, -250f, false)
        }
        drawPath(arc, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round))
        // Arrow head pointing left
        val arrow = Path().apply {
            moveTo(sx(12f), sy(1f))
            lineTo(sx(9f), sy(4f))
            lineTo(sx(12f), sy(7f))
        }
        drawPath(arrow, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
