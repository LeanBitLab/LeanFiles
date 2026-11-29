package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.DownIcon
import org.leanbitlab.files2.ui.icons.EyeIcon
import org.leanbitlab.files2.ui.icons.FileSheetIcon
import org.leanbitlab.files2.ui.icons.SortIcon
import org.leanbitlab.files2.ui.icons.StorageIcon
import org.leanbitlab.files2.ui.icons.UpIcon
import org.leanbitlab.files2.ui.icons.ViewModeIcon
import org.leanbitlab.files2.ui.state.SortSpec
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val VIEW_MODES = listOf(
    ViewMode.GRID to "GRID", ViewMode.LIST to "LIST",
    ViewMode.COMPACT to "COMPACT", ViewMode.DENSE to "DENSE",
)
private val SORT_FIELDS = listOf(
    SortSpec.FIELD_NAME to "NAME", SortSpec.FIELD_SIZE to "SIZE",
    SortSpec.FIELD_MTIME to "DATE", SortSpec.FIELD_EXT to "TYPE",
)
private val MenuShape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 0.dp, bottomEnd = 0.dp)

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
internal fun ViewModeMenu(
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

@Composable
internal fun SortMenu(field: Int, desc: Boolean, onSelect: (Int, Boolean) -> Unit) {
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
    val selPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val selBg = lerp(selPal.bg, selPal.border, if (colors.isDark) 0.28f else 0.22f)
    val tint = if (checked) selPal.text else colors.inkMuted
    val textTint = if (checked) selPal.text else colors.ink
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(PaperInkShapes.chip)
            .then(if (checked) Modifier.background(selBg) else Modifier)
            .heightIn(min = 36.dp)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading(tint)
            Spacer(Modifier.width(8.dp))
        }
        BasicText(
            label,
            style = (if (checked) PaperInkType.bodyStrong else PaperInkType.body).copy(color = textTint),
            modifier = Modifier.weight(1f),
        )
    }
}
