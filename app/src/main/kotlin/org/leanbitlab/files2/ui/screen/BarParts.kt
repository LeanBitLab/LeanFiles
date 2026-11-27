package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import org.leanbitlab.files2.ui.icons.CheckIcon
import org.leanbitlab.files2.ui.icons.DownIcon
import org.leanbitlab.files2.ui.icons.EyeIcon
import org.leanbitlab.files2.ui.icons.FileSheetIcon
import org.leanbitlab.files2.ui.icons.SortIcon
import org.leanbitlab.files2.ui.icons.StorageIcon
import org.leanbitlab.files2.ui.icons.UpIcon
import org.leanbitlab.files2.ui.icons.ViewModeIcon
import org.leanbitlab.files2.ui.state.SortSpec
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

/** Tactile rounded icon button; [label] is the accessibility name. [icon] receives the tint to draw with. */
@Composable
fun IconAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = false,
    bordered: Boolean = true,
    icon: @Composable (Color) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val shape = RoundedCornerShape(12.dp)
    val containerMod = when {
        filled -> Modifier.background(colors.inverseBg, shape)
        bordered -> Modifier.background(colors.surface, shape)
        else -> Modifier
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
        icon(if (filled) colors.inverseInk else colors.ink)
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

private val VIEW_MODES = listOf(
    ViewMode.GRID to "GRID", ViewMode.LIST to "LIST",
    ViewMode.COMPACT to "COMPACT", ViewMode.DENSE to "DENSE",
)
private val MenuShape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 0.dp, bottomEnd = 0.dp)

/** View mode icon that opens a dropdown above it to pick layout mode and toggle hidden files. */
@Composable
fun ViewModeMenuButton(
    viewMode: ViewMode,
    showHidden: Boolean = false,
    onToggleHidden: () -> Unit = {},
    onSelect: (ViewMode) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(label = "View mode", onClick = { open = true }) {
            ViewModeIcon(tint = it, grid = true, lines = 3, size = 20.dp)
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

private fun Modifier.menuTopSideBorder(color: Color): Modifier = drawBehind {
    val stroke = 1.dp.toPx()
    val half = stroke / 2f
    val r = 12.dp.toPx()
    val w = size.width
    val h = size.height
    val path = Path().apply {
        moveTo(half, h)
        lineTo(half, r)
        arcTo(Rect(half, half, 2 * r - half, 2 * r - half), 180f, 90f, false)
        lineTo(w - r, half)
        arcTo(Rect(w - 2 * r + half, half, w - half, 2 * r - half), 270f, 90f, false)
        lineTo(w - half, h)
    }
    drawPath(path, color = color, style = Stroke(width = stroke))
}

@Composable
private fun ViewModeMenu(
    current: ViewMode,
    showHidden: Boolean,
    onToggleHidden: () -> Unit,
    onSelect: (ViewMode) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Column(
        modifier = Modifier
            .width(192.dp)
            .clip(MenuShape)
            .background(colors.surface)
            .menuTopSideBorder(colors.hairline)
            .padding(vertical = 4.dp),
    ) {
        BasicText(
            "VIEW AS",
            style = PaperInkType.label.copy(color = colors.inkMuted),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
        VIEW_MODES.forEach { (mode, name) ->
            val lines = when (mode) {
                ViewMode.GRID, ViewMode.LIST -> 3
                ViewMode.COMPACT -> 4
                else -> 5
            }
            MenuRow(
                label = name,
                checked = mode == current,
                leading = { tint -> ViewModeIcon(tint = tint, grid = mode == ViewMode.GRID, lines = lines, size = 18.dp) },
            ) { onSelect(mode) }
        }
        Spacer(modifier = Modifier.height(4.dp))
        MenuRow(
            label = "HIDDEN FILES",
            checked = showHidden,
            leading = { tint -> EyeIcon(tint = tint, visible = showHidden, size = 18.dp) },
            onClick = onToggleHidden,
        )
    }
}

private val SORT_FIELDS = listOf(
    SortSpec.FIELD_NAME to "NAME", SortSpec.FIELD_SIZE to "SIZE",
    SortSpec.FIELD_MTIME to "DATE", SortSpec.FIELD_EXT to "TYPE",
)

/** Sort icon that opens a dropdown above it: one field plus a direction. */
@Composable
fun SortMenuButton(field: Int, desc: Boolean, onSelect: (Int, Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(label = "Sort", onClick = { open = true }) { SortIcon(tint = it, size = 20.dp) }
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

@Composable
private fun SortMenu(field: Int, desc: Boolean, onSelect: (Int, Boolean) -> Unit) {
    val colors = LocalPaperInkColors.current
    Column(
        modifier = Modifier
            .width(192.dp)
            .clip(MenuShape)
            .background(colors.surface)
            .menuTopSideBorder(colors.hairline)
            .padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("SORT BY", style = PaperInkType.label.copy(color = colors.inkMuted))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(colors.surfaceRaised, PaperInkShapes.chip)
                    .clickable(role = Role.Button, onClick = { onSelect(field, !desc) })
                    .semantics { contentDescription = if (desc) "Sort descending" else "Sort ascending" },
                contentAlignment = Alignment.Center,
            ) {
                if (desc) DownIcon(tint = colors.ink, size = 16.dp) else UpIcon(tint = colors.ink, size = 16.dp)
            }
        }
        SORT_FIELDS.forEach { (f, name) ->
            MenuRow(
                label = name,
                checked = f == field,
                leading = { tint ->
                    when (f) {
                        SortSpec.FIELD_NAME -> SortIcon(tint = tint, size = 18.dp)
                        SortSpec.FIELD_SIZE -> StorageIcon(tint = tint, size = 18.dp)
                        SortSpec.FIELD_MTIME -> ViewModeIcon(tint = tint, grid = false, lines = 3, size = 18.dp)
                        else -> FileSheetIcon(tint = tint, extTag = "", size = 18.dp)
                    }
                },
            ) { onSelect(f, desc) }
        }
    }
}

@Composable
private fun MenuRow(
    label: String,
    checked: Boolean,
    leading: (@Composable (Color) -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val tint = if (checked) colors.ink else colors.inkMuted
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading(tint)
            Spacer(Modifier.width(8.dp))
        }
        BasicText(
            label,
            style = (if (checked) PaperInkType.bodyStrong else PaperInkType.body).copy(color = colors.ink),
            modifier = Modifier.weight(1f),
        )
        if (checked) CheckIcon(tint = colors.ink, size = 16.dp) else Spacer(Modifier.size(16.dp))
    }
}
