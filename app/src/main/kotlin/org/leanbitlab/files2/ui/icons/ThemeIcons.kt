package org.leanbitlab.files2.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import kotlin.math.cos
import kotlin.math.sin

/** Half-filled circle: follow the system theme. */
@Composable
fun SystemThemeIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val u = this.size.width / 24f
        drawCircle(tint, radius = 8f * u, center = Offset(12f * u, 12f * u), style = Stroke(width = 1.5f * u))
        drawArc(tint, startAngle = 90f, sweepAngle = 180f, useCenter = true, topLeft = Offset(4f * u, 4f * u), size = androidx.compose.ui.geometry.Size(16f * u, 16f * u))
    }
}

/** Crescent: dark theme. */
@Composable
fun MoonIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val u = this.size.width / 24f
        val outer = Path().apply { addOval(Rect(Offset(12f * u, 12f * u), 8.5f * u)) }
        val bite = Path().apply { addOval(Rect(Offset(17f * u, 8f * u), 7f * u)) }
        drawPath(Path.combine(PathOperation.Difference, outer, bite), tint, style = Stroke(width = 1.5f * u))
    }
}

/** Disc with eight rays: light theme. */
@Composable
fun SunIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val u = this.size.width / 24f
        val c = Offset(12f * u, 12f * u)
        drawCircle(tint, radius = 4f * u, center = c, style = Stroke(width = 1.5f * u))
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val dx = cos(a).toFloat()
            val dy = sin(a).toFloat()
            drawLine(tint, c + Offset(dx * 7f * u, dy * 7f * u), c + Offset(dx * 9.5f * u, dy * 9.5f * u), strokeWidth = 1.5f * u, cap = StrokeCap.Square)
        }
    }
}
