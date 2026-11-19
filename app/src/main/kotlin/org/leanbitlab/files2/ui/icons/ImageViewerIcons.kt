package org.leanbitlab.files2.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
fun ChevronLeftIcon(tint: Color, modifier: Modifier = Modifier, iconSize: Dp = 20.dp) {
    Canvas(modifier = modifier.size(iconSize)) {
        val sw = strokeWidthPx()
        val p = Path().apply {
            moveTo(sx(15f), sy(5f))
            lineTo(sx(8f), sy(12f))
            lineTo(sx(15f), sy(19f))
        }
        drawPath(p, color = tint, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
    }
}

@Composable
fun ChevronRightIcon(tint: Color, modifier: Modifier = Modifier, iconSize: Dp = 20.dp) {
    Canvas(modifier = modifier.size(iconSize)) {
        val sw = strokeWidthPx()
        val p = Path().apply {
            moveTo(sx(9f), sy(5f))
            lineTo(sx(16f), sy(12f))
            lineTo(sx(9f), sy(19f))
        }
        drawPath(p, color = tint, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
    }
}

@Composable
fun InfoIcon(tint: Color, modifier: Modifier = Modifier, iconSize: Dp = 20.dp) {
    Canvas(modifier = modifier.size(iconSize)) {
        val sw = strokeWidthPx()
        drawCircle(color = tint, radius = this.size.minDimension / 2.2f, style = Stroke(width = sw))
        val p = Path().apply {
            moveTo(sx(12f), sy(11f))
            lineTo(sx(12f), sy(17f))
        }
        drawPath(p, color = tint, style = Stroke(width = sw, cap = StrokeCap.Square))
        drawCircle(color = tint, radius = sw * 0.8f, center = androidx.compose.ui.geometry.Offset(sx(12f), sy(7.5f)))
    }
}
