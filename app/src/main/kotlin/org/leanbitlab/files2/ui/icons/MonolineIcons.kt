package org.leanbitlab.files2.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun DrawScope.strokeWidthPx(): Float = (size.minDimension / 24f) * 1.5f

private fun DrawScope.sx(x: Float): Float = (x / 24f) * size.width
private fun DrawScope.sy(y: Float): Float = (y / 24f) * size.height

@Composable
fun FolderIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp, fill: Color = Color.Transparent) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        val p = Path().apply {
            moveTo(sx(3f), sy(6f)); lineTo(sx(9.5f), sy(6f)); lineTo(sx(11.5f), sy(8.5f))
            lineTo(sx(21f), sy(8.5f)); lineTo(sx(21f), sy(19f)); lineTo(sx(3f), sy(19f)); close()
        }
        if (fill != Color.Transparent) drawPath(p, color = fill)
        drawPath(p, color = tint, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
    }
}

@Composable
fun FileSheetIcon(
    tint: Color, extTag: String, modifier: Modifier = Modifier, size: Dp = 24.dp,
    fill: Color = Color.Transparent, extColor: Color = tint,
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val sw = strokeWidthPx()
            val sheet = Path().apply {
                moveTo(sx(5f), sy(3f)); lineTo(sx(15f), sy(3f)); lineTo(sx(19f), sy(7f))
                lineTo(sx(19f), sy(21f)); lineTo(sx(5f), sy(21f)); close()
            }
            val fold = Path().apply {
                moveTo(sx(15f), sy(3f)); lineTo(sx(15f), sy(7f)); lineTo(sx(19f), sy(7f))
            }
            val st = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter)
            if (fill != Color.Transparent) drawPath(sheet, color = fill)
            drawPath(sheet, color = tint, style = st)
            drawPath(fold, color = tint, style = st)
        }
        if (extTag.isNotEmpty()) {
            BasicText(
                text = extTag,
                style = TextStyle(color = extColor, fontSize = 6.5.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.04.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
fun UpIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        drawLine(tint, Offset(sx(12f), sy(19f)), Offset(sx(12f), sy(5f)), strokeWidth = sw)
        drawLine(tint, Offset(sx(6f), sy(11f)), Offset(sx(12f), sy(5f)), strokeWidth = sw)
        drawLine(tint, Offset(sx(18f), sy(11f)), Offset(sx(12f), sy(5f)), strokeWidth = sw)
    }
}

@Composable
fun SortIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        drawLine(tint, Offset(sx(6.5f), sy(5f)), Offset(sx(6.5f), sy(19f)), strokeWidth = sw, cap = StrokeCap.Square)
        drawLine(tint, Offset(sx(3.5f), sy(16f)), Offset(sx(6.5f), sy(19f)), strokeWidth = sw, cap = StrokeCap.Square)
        drawLine(tint, Offset(sx(9.5f), sy(16f)), Offset(sx(6.5f), sy(19f)), strokeWidth = sw, cap = StrokeCap.Square)
        drawLine(tint, Offset(sx(12f), sy(7f)), Offset(sx(20.5f), sy(7f)), strokeWidth = sw, cap = StrokeCap.Square)
        drawLine(tint, Offset(sx(12f), sy(12f)), Offset(sx(18f), sy(12f)), strokeWidth = sw, cap = StrokeCap.Square)
        drawLine(tint, Offset(sx(12f), sy(17f)), Offset(sx(15.5f), sy(17f)), strokeWidth = sw, cap = StrokeCap.Square)
    }
}

/** View mode glyph: a 2x2 grid, or [lines] bulleted rows (3 list, 4 compact, 5 dense). */
@Composable
fun ViewModeIcon(tint: Color, grid: Boolean, lines: Int, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        if (grid) {
            for (x in floatArrayOf(4f, 13f)) for (y in floatArrayOf(4f, 13f)) {
                drawRect(tint, Offset(sx(x), sy(y)), Size(sx(7f), sy(7f)), style = Stroke(width = sw))
            }
        } else {
            val step = 14f / (lines - 1).coerceAtLeast(1)
            for (i in 0 until lines) {
                val y = sy(5f + i * step)
                drawLine(tint, Offset(sx(4f), y), Offset(sx(6f), y), strokeWidth = sw, cap = StrokeCap.Square)
                drawLine(tint, Offset(sx(9.5f), y), Offset(sx(20f), y), strokeWidth = sw, cap = StrokeCap.Square)
            }
        }
    }
}

@Composable
fun EyeIcon(tint: Color, visible: Boolean, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        val p = Path().apply {
            moveTo(sx(2f), sy(12f))
            cubicTo(sx(5.5f), sy(4.5f), sx(18.5f), sy(4.5f), sx(22f), sy(12f))
            cubicTo(sx(18.5f), sy(19.5f), sx(5.5f), sy(19.5f), sx(2f), sy(12f))
            close()
        }
        drawPath(p, color = tint, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
        drawCircle(color = tint, radius = sx(2.8f), center = Offset(sx(12f), sy(12f)), style = Stroke(width = sw))
        if (!visible) {
            drawLine(tint, Offset(sx(3.5f), sy(3.5f)), Offset(sx(20.5f), sy(20.5f)), strokeWidth = sw, cap = StrokeCap.Square)
        }
    }
}

@Composable
fun SearchIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        drawCircle(color = tint, radius = sx(6f), center = Offset(sx(10f), sy(10f)), style = Stroke(width = sw))
        drawLine(tint, Offset(sx(14.5f), sy(14.5f)), Offset(sx(20f), sy(20f)), strokeWidth = sw, cap = StrokeCap.Square)
    }
}

@Composable
fun WarningIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        drawRect(color = tint, style = Stroke(width = sw))
        drawLine(tint, Offset(sx(12f), sy(6.5f)), Offset(sx(12f), sy(13.5f)), strokeWidth = sw)
        drawLine(tint, Offset(sx(12f), sy(16.5f)), Offset(sx(12f), sy(17.8f)), strokeWidth = sw)
    }
}

@Composable
fun CloseIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        drawLine(tint, Offset(sx(5f), sy(5f)), Offset(sx(19f), sy(19f)), strokeWidth = sw)
        drawLine(tint, Offset(sx(19f), sy(5f)), Offset(sx(5f), sy(19f)), strokeWidth = sw)
    }
}

@Composable
fun CheckIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        val p = Path().apply {
            moveTo(sx(4f), sy(12f))
            lineTo(sx(9.5f), sy(17.5f))
            lineTo(sx(20f), sy(6.5f))
        }
        drawPath(p, color = tint, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
    }
}

@Composable
fun NewFolderIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        val p = Path().apply {
            moveTo(sx(3f), sy(6f))
            lineTo(sx(9f), sy(6f))
            lineTo(sx(11f), sy(8.5f))
            lineTo(sx(21f), sy(8.5f))
            lineTo(sx(21f), sy(19f))
            lineTo(sx(3f), sy(19f))
            close()
        }
        drawPath(p, color = tint, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
        drawLine(tint, Offset(sx(12f), sy(11f)), Offset(sx(12f), sy(16f)), strokeWidth = sw)
        drawLine(tint, Offset(sx(9.5f), sy(13.5f)), Offset(sx(14.5f), sy(13.5f)), strokeWidth = sw)
    }
}

@Composable
fun DeleteIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        drawLine(tint, Offset(sx(4f), sy(6f)), Offset(sx(20f), sy(6f)), strokeWidth = sw)
        drawLine(tint, Offset(sx(9f), sy(3.5f)), Offset(sx(15f), sy(3.5f)), strokeWidth = sw)
        val bin = Path().apply {
            moveTo(sx(6f), sy(6f))
            lineTo(sx(7f), sy(20f))
            lineTo(sx(17f), sy(20f))
            lineTo(sx(18f), sy(6f))
        }
        drawPath(bin, color = tint, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
    }
}

@Composable
fun MenuIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        drawLine(tint, Offset(sx(4f), sy(6.5f)), Offset(sx(20f), sy(6.5f)), strokeWidth = sw, cap = StrokeCap.Square)
        drawLine(tint, Offset(sx(4f), sy(12f)), Offset(sx(20f), sy(12f)), strokeWidth = sw, cap = StrokeCap.Square)
        drawLine(tint, Offset(sx(4f), sy(17.5f)), Offset(sx(20f), sy(17.5f)), strokeWidth = sw, cap = StrokeCap.Square)
    }
}

@Composable
fun StorageIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        val rect = Path().apply {
            moveTo(sx(3f), sy(6f))
            lineTo(sx(21f), sy(6f))
            lineTo(sx(21f), sy(18f))
            lineTo(sx(3f), sy(18f))
            close()
        }
        drawPath(rect, color = tint, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
        drawLine(tint, Offset(sx(6f), sy(14f)), Offset(sx(12f), sy(14f)), strokeWidth = sw, cap = StrokeCap.Square)
        drawCircle(tint, radius = sw * 0.8f, center = Offset(sx(18f), sy(12f)))
    }
}

@Composable
fun BookmarkIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        val ribbon = Path().apply {
            moveTo(sx(6f), sy(4f))
            lineTo(sx(18f), sy(4f))
            lineTo(sx(18f), sy(20f))
            lineTo(sx(12f), sy(16f))
            lineTo(sx(6f), sy(20f))
            close()
        }
        drawPath(ribbon, color = tint, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
    }
}

@Composable
fun PauseIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        drawLine(tint, Offset(sx(8f), sy(5f)), Offset(sx(8f), sy(19f)), strokeWidth = sw, cap = StrokeCap.Square)
        drawLine(tint, Offset(sx(16f), sy(5f)), Offset(sx(16f), sy(19f)), strokeWidth = sw, cap = StrokeCap.Square)
    }
}

@Composable
fun PlayIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        val tri = Path().apply {
            moveTo(sx(7f), sy(5f))
            lineTo(sx(19f), sy(12f))
            lineTo(sx(7f), sy(19f))
            close()
        }
        drawPath(tri, color = tint, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
    }
}

@Composable
fun RetryIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        // A clockwise arc with a 60 degree gap; the arrowhead sits on the arc end and follows its tangent.
        val arc = Path().apply {
            arcTo(
                androidx.compose.ui.geometry.Rect(sx(4f), sy(4f), sx(20f), sy(20f)),
                startAngleDegrees = 20f,
                sweepAngleDegrees = 300f,
                forceMoveTo = false,
            )
        }
        drawPath(arc, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round))
        val end = Math.toRadians(320.0)
        val ex = 12f + 8f * kotlin.math.cos(end).toFloat()
        val ey = 12f + 8f * kotlin.math.sin(end).toFloat()
        val back = end + Math.PI / 2 + Math.PI // direction from the tip back along the arc
        for (turn in listOf(-0.7, 0.7)) {
            val a = back + turn
            drawLine(
                tint,
                Offset(sx(ex), sy(ey)),
                Offset(sx(ex + 4.5f * kotlin.math.cos(a).toFloat()), sy(ey + 4.5f * kotlin.math.sin(a).toFloat())),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
        }
    }
}
