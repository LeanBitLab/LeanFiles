package org.leanbitlab.files2.ui.screen

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.repo.ThumbnailCache
import org.leanbitlab.files2.ui.icons.FileSheetIcon
import org.leanbitlab.files2.ui.icons.FolderIcon
import org.leanbitlab.files2.ui.icons.PlayIcon
import org.leanbitlab.files2.ui.state.DecodedRow
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkMotion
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
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    val spec = when (mode) {
        ViewMode.GRID, ViewMode.LIST -> LIST_SPEC
        ViewMode.COMPACT -> COMPACT_SPEC
        ViewMode.DENSE -> DENSE_SPEC
    }
    val selPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val selBg = lerp(selPal.bg, selPal.border, if (colors.isDark) 0.45f else 0.24f)
    val textTint = if (isSelected) selPal.text else colors.ink
    val metaTint = if (isSelected) selPal.text.copy(alpha = 0.78f) else colors.inkMuted
    val nameStyle = (if (item.isDir) PaperInkType.bodyStrong else PaperInkType.body).copy(color = textTint)
    val rowMod = Modifier
        .fillMaxWidth()
        .background(colors.bg)
        .padding(horizontal = 8.dp, vertical = 1.dp)
        .clip(SelectedRowShape)
        .then(if (isSelected) Modifier.background(selBg, SelectedRowShape) else Modifier)
        .then(if (isSelected && colors.isDark) Modifier.border(1.dp, selPal.border.copy(alpha = 0.75f), SelectedRowShape) else Modifier)

    Column(modifier = modifier.then(rowMod)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = spec.minHeight - 2.dp)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 8.dp, vertical = spec.vPad)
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
                        .background(if (isSelected) selPal.border.copy(alpha = 0.25f) else colors.surfaceRaised, PaperInkShapes.chip)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DirectoryTile(
    item: DecodedRow,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    itemPath: String = "",
    modifier: Modifier = Modifier,
) {
    val colors = LocalPaperInkColors.current
    val selPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val textTint = if (isSelected) selPal.text else colors.ink
    val metaTint = if (isSelected) selPal.text.copy(alpha = 0.72f) else colors.inkMuted
    val isMedia = !item.isDir && (item.category == FileCategory.IMAGES || item.category == FileCategory.VIDEO) && itemPath.isNotEmpty()
    // Covers the widest usual tile side, so wide and tall images stay sharp after cropping.
    val thumbPx = with(LocalDensity.current) { 96.dp.roundToPx() }
    val thumbKey = ThumbnailCache.key(itemPath, item.stamp, thumbPx)
    val cachedThumb = remember(thumbKey) { if (isMedia) ThumbnailCache.get(thumbKey) else null }
    var thumbnail by remember(thumbKey) { mutableStateOf(cachedThumb) }
    val thumbAlpha by animateFloatAsState(
        targetValue = if (thumbnail != null) 1f else 0f,
        animationSpec = tween(durationMillis = if (cachedThumb != null) 0 else PaperInkMotion.EnterMs),
        label = "thumbFade",
    )
    val context = LocalContext.current

    if (isMedia && thumbnail == null) {
        LaunchedEffect(thumbKey) {
            thumbnail = ThumbnailCache.loadThumbnail(
                context = context,
                path = itemPath,
                isVideo = item.category == FileCategory.VIDEO,
                targetPx = thumbPx,
                stamp = item.stamp,
            )
        }
    }

    val tileMod = if (isSelected) {
        val selBg = lerp(selPal.bg, selPal.border, if (colors.isDark) 0.45f else 0.24f)
        Modifier
            .background(selBg, PaperInkShapes.button)
            .then(if (colors.isDark) Modifier.border(1.dp, selPal.border.copy(alpha = 0.8f), PaperInkShapes.button) else Modifier)
    } else {
        Modifier.background(colors.surfaceRaised, PaperInkShapes.button)
    }
    val thumb = thumbnail
    val nameStyle = (if (item.isDir) PaperInkType.bodyStrong else PaperInkType.body)
        .copy(color = textTint, textAlign = TextAlign.Center)
    Box(
        modifier = modifier
            .padding(4.dp)
            .then(tileMod)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .alpha(if (item.isHidden && !isSelected) 0.65f else 1f),
    ) {
        // The icon layout always sets the tile height, so both tile kinds match at any font size.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp)
                .graphicsLayer { alpha = 1f - thumbAlpha },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EntryIcon(item, isSelected, textTint, metaTint, TileIconSize)
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(
                item.name,
                modifier = Modifier.fillMaxWidth(),
                style = nameStyle,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (thumb != null) {
            Column(
                modifier = Modifier
                    .matchParentSize()
                    .padding(4.dp)
                    .graphicsLayer { alpha = thumbAlpha },
            ) {
                TileThumbnail(thumb, item, isSelected, Modifier.fillMaxWidth().weight(1f))
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(
                    item.name,
                    modifier = Modifier.fillMaxWidth(),
                    style = nameStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TileThumbnail(thumb: Bitmap, item: DecodedRow, isSelected: Boolean, modifier: Modifier) {
    val isDark = LocalPaperInkColors.current.isDark
    val selPal = FileCategoryColors.uiAccentPalette(isDark)
    Box(
        modifier = modifier.clip(PaperInkShapes.chip),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = thumb.asImageBitmap(),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (item.category == FileCategory.VIDEO) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(2.dp)
                    .size(16.dp)
                    .background(Color.Black.copy(alpha = 0.65f), PaperInkShapes.pill),
                contentAlignment = Alignment.Center,
            ) {
                PlayIcon(tint = Color.White, size = 10.dp)
            }
        }
        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (isDark) selPal.text.copy(alpha = 0.22f) else selPal.bg.copy(alpha = 0.36f)),
            )
        }
    }
}

private val TileIconSize = 36.dp

private val SelectedRowShape = RoundedCornerShape(10.dp)

@Composable
private fun EntryIcon(item: DecodedRow, isSelected: Boolean, textTint: Color, metaTint: Color, size: Dp) {
    val isDark = LocalPaperInkColors.current.isDark
    val palette = if (item.isDir) {
        FileCategoryColors.folderPalette(isDark)
    } else {
        FileCategoryColors.paletteFor(item.category, isDark)
    }
    if (item.isDir) {
        FolderIcon(tint = if (isSelected) textTint else palette.text, fill = palette.bg, size = size)
    } else {
        // The 6.5sp extension tag does not fit the sheet below 20dp.
        FileSheetIcon(
            tint = palette.border,
            extTag = if (size >= 20.dp) item.extTag else "",
            size = size,
            fill = palette.bg,
            extColor = palette.text,
        )
    }
}
