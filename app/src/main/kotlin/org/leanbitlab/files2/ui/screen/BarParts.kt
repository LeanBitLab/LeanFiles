package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.SortIcon
import org.leanbitlab.files2.ui.icons.ViewModeIcon
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.barDp
import org.leanbitlab.files2.ui.theme.LocalCompactHeight
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkDisabledAlpha
import kotlin.math.roundToInt


/** Tactile rounded icon button; [label] is the accessibility name. [icon] receives the tint to draw with. A box in that tint shows while it is pressed or [active]. */
@Composable
fun IconAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = false,
    bordered: Boolean = false,
    active: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
    buttonSize: Dp = barDp(40.dp, 36.dp),
    icon: @Composable (Color) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val accent = FileCategoryColors.uiAccentPalette(colors.isDark)
    val shape = RoundedCornerShape(12.dp)
    val containerMod = when {
        filled -> Modifier.background(accent.bg, shape)
        containerColor != null -> Modifier.background(containerColor, shape)
        bordered -> Modifier.background(colors.surfaceRaised, shape)
        else -> Modifier
    }
    val iconTint = when {
        filled -> accent.text
        contentColor != null -> contentColor
        else -> colors.ink
    }
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    Box(
        modifier = modifier
            .size(buttonSize)
            .clip(shape)
            .alpha(if (enabled) 1f else PaperInkDisabledAlpha)
            .then(containerMod)
            .then(if (pressed || active) Modifier.background(iconTint.copy(alpha = 0.16f)) else Modifier)
            .clickable(touch, null, enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        icon(iconTint)
    }
}

private val BottomBarShape = RoundedCornerShape(topStart = BarCurve, topEnd = BarCurve)

/**
 * Grounded bottom bar with curved top corners; shared by browse, selection, and clipboard bars.
 * [path] is a row of the same bar above the icons, or beside them where there is little height and enough width.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FloatingBar(
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    minFullWidth: Dp = 280.dp,
    path: (@Composable () -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val isImeVisible = WindowInsets.isImeVisible
    val vPad = barDp(6.dp, 2.dp)
    var top by remember { mutableIntStateOf(0) }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { top = it.positionInWindow().y.roundToInt() }
            .background(colors.surface, BottomBarShape)
            .then(if (!isImeVisible) Modifier.navigationBarsPadding() else Modifier),
    ) {
        val beside = path != null && LocalCompactHeight.current && maxWidth >= BESIDE_MIN_WIDTH
        val narrow = (if (beside) maxWidth / 2 else maxWidth) < minFullWidth
        val rowMod = if (narrow) {
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = vPad)
        } else {
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = vPad)
        }
        // One layout for both forms: turning the phone must not rebuild the search field and lose the keyboard.
        Layout(
            content = {
                path?.invoke()
                CompositionLocalProvider(LocalBarTop provides { top }) {
                    Row(
                        modifier = rowMod,
                        horizontalArrangement = if (narrow) Arrangement.spacedBy(4.dp) else horizontalArrangement,
                        verticalAlignment = Alignment.CenterVertically,
                        content = content,
                    )
                }
            },
        ) { rows, constraints ->
            val width = if (beside) constraints.maxWidth / 2 else constraints.maxWidth
            val placed = rows.map { it.measure(Constraints.fixedWidth(width)) }
            val height = if (beside) placed.maxOf { it.height } else placed.sumOf { it.height }
            layout(constraints.maxWidth, height) {
                var y = 0
                placed.forEachIndexed { i, row ->
                    if (beside) row.placeRelative(i * width, (height - row.height) / 2) else row.placeRelative(0, y)
                    y += row.height
                }
            }
        }
    }
}

/** Half of it is enough for the path and for every button of the selection bar. */
private val BESIDE_MIN_WIDTH = 640.dp

/** View mode icon that opens a dropdown above it to pick layout mode and toggle hidden files. */
@Composable
fun ViewModeMenuButton(
    viewMode: ViewMode,
    showHidden: Boolean = false,
    onToggleHidden: () -> Unit = {},
    containerColor: Color? = null,
    contentColor: Color? = null,
    onSelect: (ViewMode) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(
            label = "View mode",
            active = open,
            containerColor = containerColor,
            contentColor = contentColor,
            onClick = { open = true },
        ) {
            ViewModeIcon(tint = it, grid = viewMode == ViewMode.GRID, lines = 3, size = 20.dp)
        }
        if (open) {
            BarMenuPopup(onDismiss = { open = false }) {
                ViewModeMenu(viewMode, showHidden, { open = false; onToggleHidden() }, { open = false; onSelect(it) })
            }
        }
    }
}

/** Sort icon that opens a dropdown above it: one field plus a direction. */
@Composable
fun SortMenuButton(
    field: Int,
    desc: Boolean,
    containerColor: Color? = null,
    contentColor: Color? = null,
    onSelect: (Int, Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(
            label = "Sort",
            active = open,
            containerColor = containerColor,
            contentColor = contentColor,
            onClick = { open = true },
        ) { SortIcon(tint = it, size = 20.dp) }
        if (open) {
            BarMenuPopup(onDismiss = { open = false }) {
                SortMenu(field, desc) { f, d -> open = false; onSelect(f, d) }
            }
        }
    }
}
