package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.CheckIcon
import org.leanbitlab.files2.ui.icons.FileSheetIcon
import org.leanbitlab.files2.ui.icons.FolderIcon
import org.leanbitlab.files2.ui.state.DecodedRow
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

/** Row metrics per list density; GRID uses [DirectoryTile] instead. */
private class RowSpec(val minHeight: Dp, val vPad: Dp, val icon: Dp, val gap: Dp, val twoLine: Boolean, val inlineMeta: Boolean)

private val LIST_SPEC = RowSpec(56.dp, 8.dp, 24.dp, 14.dp, twoLine = true, inlineMeta = false)
private val COMPACT_SPEC = RowSpec(44.dp, 4.dp, 20.dp, 12.dp, twoLine = false, inlineMeta = true)
private val DENSE_SPEC = RowSpec(36.dp, 2.dp, 16.dp, 10.dp, twoLine = false, inlineMeta = false)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DirectoryRow(
    item: DecodedRow,
    permRev: Long,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    mode: ViewMode = ViewMode.LIST,
) {
    val colors = LocalPaperInkColors.current
    val spec = when (mode) {
        ViewMode.GRID, ViewMode.LIST -> LIST_SPEC
        ViewMode.COMPACT -> COMPACT_SPEC
        ViewMode.DENSE -> DENSE_SPEC
    }
    val rowBg = if (isSelected) colors.inverseBg else colors.bg
    val textTint = if (isSelected) colors.inverseInk else colors.ink
    val metaTint = if (isSelected) colors.inverseInk.copy(alpha = 0.7f) else colors.inkMuted
    val nameStyle = (if (item.isDir) PaperInkType.bodyStrong else PaperInkType.body).copy(color = textTint)

    Column(modifier = Modifier.fillMaxWidth().background(rowBg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = spec.minHeight)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 16.dp, vertical = spec.vPad)
                .alpha(if (item.isHidden && !isSelected) 0.65f else 1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EntryIcon(item, isSelected, textTint, metaTint, spec.icon)
            Spacer(modifier = Modifier.width(spec.gap))
            if (spec.twoLine) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(item.name, style = nameStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(item.meta, style = PaperInkType.meta.copy(color = metaTint), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                BasicText(item.name, modifier = Modifier.weight(1f), style = nameStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (spec.inlineMeta) {
                    Spacer(modifier = Modifier.width(8.dp))
                    BasicText(item.meta, style = PaperInkType.meta.copy(color = metaTint), maxLines = 1)
                }
            }
            if (item.isSymlink) {
                Spacer(modifier = Modifier.width(8.dp))
                BasicText(
                    "LINK",
                    style = PaperInkType.label.copy(color = metaTint),
                    modifier = Modifier
                        .border(1.dp, if (isSelected) colors.inverseInk else colors.hairline, PaperInkShapes.chip)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(if (isSelected) colors.hairline.copy(alpha = 0.2f) else colors.hairline)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DirectoryTile(
    item: DecodedRow,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val textTint = if (isSelected) colors.inverseInk else colors.ink
    val metaTint = if (isSelected) colors.inverseInk.copy(alpha = 0.7f) else colors.inkMuted
    Column(
        modifier = Modifier
            .padding(4.dp)
            .border(1.dp, if (isSelected) colors.inverseBg else colors.hairline, PaperInkShapes.button)
            .background(if (isSelected) colors.inverseBg else colors.bg, PaperInkShapes.button)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 6.dp, vertical = 12.dp)
            .alpha(if (item.isHidden && !isSelected) 0.65f else 1f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EntryIcon(item, isSelected, textTint, metaTint, 36.dp)
        Spacer(modifier = Modifier.height(8.dp))
        BasicText(
            item.name,
            modifier = Modifier.fillMaxWidth(),
            style = (if (item.isDir) PaperInkType.bodyStrong else PaperInkType.body).copy(color = textTint, textAlign = TextAlign.Center),
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EntryIcon(item: DecodedRow, isSelected: Boolean, textTint: Color, metaTint: Color, size: Dp) {
    val isDark = LocalPaperInkColors.current.isDark
    val palette = if (item.isDir) {
        FileCategoryColors.folderPalette(isDark)
    } else {
        FileCategoryColors.paletteFor(item.category, isDark)
    }
    when {
        isSelected -> CheckIcon(tint = textTint, size = size - 2.dp)
        item.isDir -> FolderIcon(tint = textTint, fill = palette.bg, size = size)
        // The 6.5sp extension tag does not fit the sheet below 20dp.
        else -> FileSheetIcon(
            tint = palette.border,
            extTag = if (size >= 20.dp) item.extTag else "",
            size = size,
            fill = palette.bg,
            extColor = palette.text,
        )
    }
}
