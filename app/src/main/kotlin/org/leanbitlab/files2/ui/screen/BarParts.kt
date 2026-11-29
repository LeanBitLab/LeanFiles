package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import org.leanbitlab.files2.ui.icons.SortIcon
import org.leanbitlab.files2.ui.icons.ViewModeIcon
import org.leanbitlab.files2.ui.state.SortSpec
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes

/** Tactile rounded icon button; [label] is the accessibility name. [icon] receives the tint to draw with. */
@Composable
fun IconAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = false,
    bordered: Boolean = false,
    badge: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
    icon: @Composable (Color) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val shape = RoundedCornerShape(12.dp)
    val containerMod = when {
        filled -> Modifier.background(colors.inverseBg, shape)
        containerColor != null -> Modifier.background(containerColor, shape)
        bordered -> Modifier.background(colors.surfaceRaised, shape)
        else -> Modifier
    }
    val iconTint = when {
        filled -> colors.inverseInk
        contentColor != null -> contentColor
        else -> colors.ink
    }
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(shape)
            .alpha(if (enabled) 1f else 0.35f)
            .then(containerMod)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        icon(iconTint)
        if (badge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(5.dp)
                    .background(iconTint, PaperInkShapes.pill),
            )
        }
    }
}

private val BottomBarShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)

/** Grounded bottom bar with curved top corners; shared by browse, selection, and clipboard bars. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FloatingBar(
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val isImeVisible = WindowInsets.isImeVisible
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(8.dp, BottomBarShape)
            .clip(BottomBarShape)
            .background(colors.surface)
            .then(if (!isImeVisible) Modifier.navigationBarsPadding() else Modifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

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
    val hasActiveOption = showHidden || viewMode != ViewMode.LIST
    Box {
        IconAction(
            label = "View mode",
            badge = hasActiveOption,
            containerColor = containerColor,
            contentColor = contentColor,
            onClick = { open = true },
        ) {
            ViewModeIcon(tint = it, grid = viewMode == ViewMode.GRID, lines = 3, size = 20.dp)
        }
        if (open) {
            val lift = with(LocalDensity.current) { 46.dp.roundToPx() }
            Popup(
                alignment = Alignment.BottomEnd,
                offset = IntOffset(0, -lift),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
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
    val hasCustomSort = field != SortSpec.FIELD_NAME || desc
    Box {
        IconAction(
            label = "Sort",
            badge = hasCustomSort,
            containerColor = containerColor,
            contentColor = contentColor,
            onClick = { open = true },
        ) { SortIcon(tint = it, size = 20.dp) }
        if (open) {
            val lift = with(LocalDensity.current) { 46.dp.roundToPx() }
            Popup(
                alignment = Alignment.BottomEnd,
                offset = IntOffset(0, -lift),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                SortMenu(field, desc) { f, d -> open = false; onSelect(f, d) }
            }
        }
    }
}
