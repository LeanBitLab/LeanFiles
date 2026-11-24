package org.leanbitlab.files2.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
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
        // Outer display frame
        val frame = Path().apply {
            addRoundRect(
                RoundRect(
                    left = sx(2.5f),
                    top = sy(4.5f),
                    right = sx(21.5f),
                    bottom = sy(19.5f),
                    cornerRadius = CornerRadius(sx(2.5f), sy(2.5f))
                )
            )
        }
        drawPath(frame, color = tint, style = Stroke(width = sw))

        if (isFit) {
            // Nested fitted 16:9 video rectangle
            val inner = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = sx(5.5f),
                        top = sy(8f),
                        right = sx(18.5f),
                        bottom = sy(16f),
                        cornerRadius = CornerRadius(sx(1.5f), sy(1.5f))
                    )
                )
            }
            drawPath(inner, color = tint, style = Stroke(width = sw))
        } else {
            // 4 outward expansion corner arrows
            // Top-left
            drawLine(tint, Offset(sx(6f), sy(8f)), Offset(sx(9f), sy(8f)), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(sx(6f), sy(8f)), Offset(sx(6f), sy(11f)), strokeWidth = sw, cap = StrokeCap.Round)
            // Top-right
            drawLine(tint, Offset(sx(18f), sy(8f)), Offset(sx(15f), sy(8f)), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(sx(18f), sy(8f)), Offset(sx(18f), sy(11f)), strokeWidth = sw, cap = StrokeCap.Round)
            // Bottom-left
            drawLine(tint, Offset(sx(6f), sy(16f)), Offset(sx(9f), sy(16f)), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(sx(6f), sy(16f)), Offset(sx(6f), sy(13f)), strokeWidth = sw, cap = StrokeCap.Round)
            // Bottom-right
            drawLine(tint, Offset(sx(18f), sy(16f)), Offset(sx(15f), sy(16f)), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(sx(18f), sy(16f)), Offset(sx(18f), sy(13f)), strokeWidth = sw, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun OrientationLockIcon(tint: Color, isLocked: Boolean, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val sw = strokeWidthPx()
        if (isLocked) {
            // Locked phone outline
            val phone = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = sx(6f),
                        top = sy(3f),
                        right = sx(18f),
                        bottom = sy(21f),
                        cornerRadius = CornerRadius(sx(2.5f), sy(2.5f))
                    )
                )
            }
            drawPath(phone, color = tint, style = Stroke(width = sw))

            // Miniature lock body
            val lockBody = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = sx(9.5f),
                        top = sy(11.5f),
                        right = sx(14.5f),
                        bottom = sy(16f),
                        cornerRadius = CornerRadius(sx(1f), sy(1f))
                    )
                )
            }
            drawPath(lockBody, color = tint, style = Stroke(width = sw))

            // Padlock shackle
            val shackle = Path().apply {
                moveTo(sx(10.5f), sy(11.5f))
                lineTo(sx(10.5f), sy(9.5f))
                arcTo(Rect(sx(10.5f), sy(8f), sx(13.5f), sy(11f)), 180f, 180f, false)
                lineTo(sx(13.5f), sy(11.5f))
            }
            drawPath(shackle, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round))
        } else {
            // Auto-rotate phone outline
            val phone = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = sx(7.5f),
                        top = sy(6f),
                        right = sx(16.5f),
                        bottom = sy(18f),
                        cornerRadius = CornerRadius(sx(2f), sy(2f))
                    )
                )
            }
            drawPath(phone, color = tint, style = Stroke(width = sw))

            // Top-right curved rotation arrow
            val topArc = Path().apply {
                arcTo(Rect(sx(2.5f), sy(2.5f), sx(21.5f), sy(21.5f)), -110f, 65f, false)
            }
            drawPath(topArc, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round))
            val arrow1 = Path().apply {
                moveTo(sx(17f), sy(2.5f))
                lineTo(sx(20f), sy(4.5f))
                lineTo(sx(17f), sy(7.5f))
            }
            drawPath(arrow1, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Bottom-left curved rotation arrow
            val bottomArc = Path().apply {
                arcTo(Rect(sx(2.5f), sy(2.5f), sx(21.5f), sy(21.5f)), 70f, 65f, false)
            }
            drawPath(bottomArc, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round))
            val arrow2 = Path().apply {
                moveTo(sx(7f), sy(21.5f))
                lineTo(sx(4f), sy(19.5f))
                lineTo(sx(7f), sy(16.5f))
            }
            drawPath(arrow2, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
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
