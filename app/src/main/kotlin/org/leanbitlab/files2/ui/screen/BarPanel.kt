package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkElevation

internal val BarCurve = 16.dp

/** The top edge of the bar around a button, in window pixels: a menu stands on it. */
internal val LocalBarTop = compositionLocalOf<() -> Int> { { 0 } }

/** Round at the top; at the foot curved outwards into the bar it stands on. */
private object GrownShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val side = with(density) { BarCurve.toPx() }
        val (w, h) = size
        // Lower than two curves while it slides in: smaller curves, or the outline crosses itself.
        val r = minOf(side, h / 2)
        return Outline.Generic(Path().apply {
            moveTo(side - r, h)
            arcTo(Rect(side - 2 * r, h - 2 * r, side, h), 90f, -90f, false)
            arcTo(Rect(side, 0f, side + 2 * r, 2 * r), 180f, 90f, false)
            arcTo(Rect(w - side - 2 * r, 0f, w - side, 2 * r), 270f, 90f, false)
            arcTo(Rect(w - side, h - 2 * r, w - side + 2 * r, h), 180f, -90f, false)
            close()
        })
    }
}

/** For what opens out of the bottom bar: it looks like a part of the bar. */
@Composable
internal fun Modifier.grown(): Modifier = this
    .padding(horizontal = BarCurve)
    // No shadow on the bar itself, or the two would look apart.
    .drawWithContent { clipRect(-size.width, -size.height, 2 * size.width, size.height) { this@drawWithContent.drawContent() } }
    .shadow(PaperInkElevation.bar, GrownShape, clip = true)
    .background(LocalPaperInkColors.current.surface)
    .padding(horizontal = BarCurve)

/** A menu that grows out of the bar above the button it is placed in. */
@Composable
internal fun BarMenuPopup(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val barTop = LocalBarTop.current
    val position = object : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset(
            (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            barTop() - popupContentSize.height,
        )
    }
    Popup(position, onDismiss, PopupProperties(focusable = true)) {
        val room = with(LocalDensity.current) { barTop().toDp() }
        // The space at the top is for the shadow, which ends with the popup.
        Box(Modifier.heightIn(max = room).padding(top = PaperInkElevation.bar)) { content() }
    }
}
