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

// Monoline action icons on the same 24-unit grid and stroke as MonolineIcons.kt.

private fun DrawScope.sx(x: Float): Float = (x / 24f) * size.width
private fun DrawScope.sy(y: Float): Float = (y / 24f) * size.height

/** Strokes a polyline given as x,y pairs on the 24-unit grid. */
private fun DrawScope.poly(tint: Color, closed: Boolean, vararg pts: Float) {
    val path = Path()
    path.moveTo(sx(pts[0]), sy(pts[1]))
    var i = 2
    while (i + 1 < pts.size) {
        path.lineTo(sx(pts[i]), sy(pts[i + 1]))
        i += 2
    }
    if (closed) path.close()
    val sw = (this.size.minDimension / 24f) * 1.5f
    drawPath(path, tint, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
}

private fun DrawScope.line(tint: Color, x1: Float, y1: Float, x2: Float, y2: Float) {
    val sw = (this.size.minDimension / 24f) * 1.5f
    drawLine(tint, Offset(sx(x1), sy(y1)), Offset(sx(x2), sy(y2)), strokeWidth = sw, cap = StrokeCap.Square)
}

@Composable
fun PlusIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        line(tint, 12f, 5f, 12f, 19f)
        line(tint, 5f, 12f, 19f, 12f)
    }
}

@Composable
fun HomeIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        poly(tint, false, 3f, 11f, 12f, 4f, 21f, 11f)
        poly(tint, false, 5f, 10f, 5f, 20f, 19f, 20f, 19f, 10f)
        poly(tint, false, 10f, 20f, 10f, 14f, 14f, 14f, 14f, 20f)
    }
}

@Composable
fun CopyIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        poly(tint, true, 4f, 8f, 16f, 8f, 16f, 20f, 4f, 20f)
        poly(tint, false, 8f, 8f, 8f, 4f, 20f, 4f, 20f, 16f, 16f, 16f)
    }
}

@Composable
fun MoveIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        line(tint, 4f, 12f, 16f, 12f)
        poly(tint, false, 12f, 8f, 16f, 12f, 12f, 16f)
        line(tint, 20f, 5f, 20f, 19f)
    }
}

@Composable
fun RenameIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        poly(tint, true, 5f, 19f, 5f, 15f, 15f, 5f, 19f, 9f, 9f, 19f)
        line(tint, 12.5f, 7.5f, 16.5f, 11.5f)
    }
}

@Composable
fun ArchiveIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        poly(tint, true, 3f, 4f, 21f, 4f, 21f, 9f, 3f, 9f)
        poly(tint, false, 5f, 9f, 5f, 20f, 19f, 20f, 19f, 9f)
        line(tint, 10f, 13f, 14f, 13f)
    }
}

@Composable
fun SelectAllIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        poly(tint, true, 4f, 4f, 20f, 4f, 20f, 20f, 4f, 20f)
        poly(tint, false, 8f, 12f, 11f, 15f, 16f, 9f)
    }
}

@Composable
fun DownIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        line(tint, 12f, 5f, 12f, 19f)
        line(tint, 6f, 13f, 12f, 19f)
        line(tint, 18f, 13f, 12f, 19f)
    }
}

@Composable
fun SettingsIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = sx(1.5f)
        val cx = sx(12f)
        val cy = sy(12f)
        drawCircle(color = tint, radius = sx(3.0f), center = Offset(cx, cy), style = Stroke(width = sw))
        val rValley = sx(6.7f)
        val rTip = sx(9.2f)
        val baseHalf = Math.toRadians(13.0)
        val tipHalf = Math.toRadians(8.5)
        val gear = Path()
        for (i in 0 until 8) {
            val mid = i * (Math.PI / 4.0)
            val pts = arrayOf(
                mid - baseHalf to rValley,
                mid - tipHalf to rTip,
                mid + tipHalf to rTip,
                mid + baseHalf to rValley,
            )
            pts.forEachIndexed { idx, (a, r) ->
                val px = cx + r * Math.cos(a).toFloat()
                val py = cy + r * Math.sin(a).toFloat()
                if (i == 0 && idx == 0) gear.moveTo(px, py) else gear.lineTo(px, py)
            }
        }
        gear.close()
        drawPath(gear, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun ShareIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = sx(1.5f)
        val r = sx(2.5f)
        drawCircle(tint, radius = r, center = Offset(sx(18f), sy(5f)), style = Stroke(width = sw))
        drawCircle(tint, radius = r, center = Offset(sx(6f), sy(12f)), style = Stroke(width = sw))
        drawCircle(tint, radius = r, center = Offset(sx(18f), sy(19f)), style = Stroke(width = sw))
        line(tint, 8.2f, 10.7f, 15.8f, 6.3f)
        line(tint, 8.2f, 13.3f, 15.8f, 17.7f)
    }
}

@Composable
fun TreemapIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        poly(tint, true, 4f, 4f, 20f, 4f, 20f, 20f, 4f, 20f)
        line(tint, 12f, 4f, 12f, 20f)
        line(tint, 12f, 12f, 20f, 12f)
    }
}

@Composable
fun BarChartIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        poly(tint, true, 4f, 13f, 8f, 13f, 8f, 20f, 4f, 20f)
        poly(tint, true, 10f, 5f, 14f, 5f, 14f, 20f, 10f, 20f)
        poly(tint, true, 16f, 9f, 20f, 9f, 20f, 20f, 16f, 20f)
    }
}

@Composable
fun CategoryGridIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        poly(tint, true, 4f, 4f, 10f, 4f, 10f, 10f, 4f, 10f)
        poly(tint, true, 14f, 4f, 20f, 4f, 20f, 10f, 14f, 10f)
        poly(tint, true, 4f, 14f, 10f, 14f, 10f, 20f, 4f, 20f)
        poly(tint, true, 14f, 14f, 20f, 14f, 20f, 20f, 14f, 20f)
    }
}

@Composable
fun DupesIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        poly(tint, true, 4f, 8f, 15f, 8f, 15f, 20f, 4f, 20f)
        poly(tint, false, 9f, 8f, 9f, 4f, 20f, 4f, 20f, 16f, 15f, 16f)
        line(tint, 7.5f, 12.5f, 11.5f, 12.5f)
        line(tint, 7.5f, 15.5f, 11.5f, 15.5f)
    }
}

/** Monoline pie/sector chart glyph representing storage analysis. */
@Composable
fun AnalyzeIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = sx(1.5f)
        val st = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val mainPie = Path().apply {
            moveTo(sx(10.8f), sy(13.2f))
            lineTo(sx(18.0f), sy(13.2f))
            arcTo(
                rect = Rect(sx(3.6f), sy(6.0f), sx(18.0f), sy(20.4f)),
                startAngleDegrees = 0f,
                sweepAngleDegrees = 270f,
                forceMoveTo = false,
            )
            close()
        }
        val slice = Path().apply {
            moveTo(sx(13.0f), sy(11.0f))
            lineTo(sx(13.0f), sy(3.8f))
            arcTo(
                rect = Rect(sx(5.8f), sy(3.8f), sx(20.2f), sy(18.2f)),
                startAngleDegrees = 270f,
                sweepAngleDegrees = 90f,
                forceMoveTo = false,
            )
            close()
        }
        drawPath(mainPie, color = tint, style = st)
        drawPath(slice, color = tint, style = st)
    }
}

/** Outlined pastel sage folder glyph matching ic_launcher_foreground inside its 72dp safe zone. */
@Composable
fun LauncherFolderGlyph(modifier: Modifier = Modifier, size: Dp = 36.dp) {
    Canvas(modifier = modifier.size(size)) {
        fun fx(v: Float): Float = ((v - 18f) / 72f) * this.size.width
        fun fy(v: Float): Float = ((v - 18f) / 72f) * this.size.height
        val sw = (2.2f / 72f) * this.size.minDimension
        val outline = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val outlineColor = Color(0xFF2F4836)
        val backPath = Path().apply {
            moveTo(fx(34f), fy(42.2f))
            quadraticTo(fx(34f), fy(39f), fx(37.2f), fy(39f))
            lineTo(fx(46.5f), fy(39f))
            cubicTo(fx(48.3f), fy(39f), fx(49.4f), fy(39.8f), fx(50.4f), fy(41f))
            lineTo(fx(51.4f), fy(42.2f))
            cubicTo(fx(52f), fy(42.8f), fx(52.8f), fy(43f), fx(53.8f), fy(43f))
            lineTo(fx(70.8f), fy(43f))
            quadraticTo(fx(74f), fy(43f), fx(74f), fy(46.2f))
            lineTo(fx(74f), fy(65.8f))
            quadraticTo(fx(74f), fy(69f), fx(70.8f), fy(69f))
            lineTo(fx(37.2f), fy(69f))
            quadraticTo(fx(34f), fy(69f), fx(34f), fy(65.8f))
            close()
        }
        val frontPath = Path().apply {
            moveTo(fx(34f), fy(48.7f))
            quadraticTo(fx(34f), fy(45.5f), fx(37.2f), fy(45.5f))
            lineTo(fx(70.8f), fy(45.5f))
            quadraticTo(fx(74f), fy(45.5f), fx(74f), fy(48.7f))
            lineTo(fx(74f), fy(65.8f))
            quadraticTo(fx(74f), fy(69f), fx(70.8f), fy(69f))
            lineTo(fx(37.2f), fy(69f))
            quadraticTo(fx(34f), fy(69f), fx(34f), fy(65.8f))
            close()
        }
        drawPath(backPath, color = Color(0xFF5E8368))
        drawPath(backPath, color = outlineColor, style = outline)
        drawPath(frontPath, color = Color(0xFF7CA185))
        drawPath(frontPath, color = outlineColor, style = outline)
    }
}

@Composable
fun RetryIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = (this.size.minDimension / 24f) * 1.5f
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
