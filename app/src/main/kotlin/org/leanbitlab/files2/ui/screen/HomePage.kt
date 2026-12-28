package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.Bookmark
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.data.repo.HomeCategory
import org.leanbitlab.files2.data.repo.HomeCategorySummary
import org.leanbitlab.files2.data.repo.HomeOverview
import org.leanbitlab.files2.data.repo.HomeRepository
import org.leanbitlab.files2.ui.icons.ArchiveIcon
import org.leanbitlab.files2.ui.icons.BookmarkIcon
import org.leanbitlab.files2.ui.icons.ChevronRightIcon
import org.leanbitlab.files2.ui.icons.FileSheetIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.icons.StorageIcon
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType
import java.io.File

private val HomeCardShape = PaperInkShapes.bar
private val TileShape = PaperInkShapes.button

@Composable
fun HomePage(
    overview: HomeOverview,
    volumes: List<StorageVolume>,
    bookmarks: List<Bookmark>,
    rootPath: String,
    onOpenCategory: (HomeCategory) -> Unit,
    onOpenPath: (String) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val scroll = rememberScrollState()
    val visibleVolumes = remember(volumes, rootPath) {
        val mounted = volumes.filter { it.isAvailable && it.id != "app_private" }
        mounted.ifEmpty { listOf(StorageVolume("primary", "INTERNAL STORAGE", rootPath, true)) }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val cols = when {
            maxWidth < 240.dp -> 1
            maxWidth >= 720.dp -> 4
            maxWidth >= 480.dp -> 3
            else -> 2
        }
        val hPad = if (maxWidth < 320.dp) 10.dp else 16.dp
        Column(
            modifier = Modifier
                .widthIn(max = 900.dp)
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = hPad, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
        visibleVolumes.forEach { vol ->
            val cached = (overview.totalBytes to overview.freeBytes).takeIf { vol.path == rootPath && it.first > 0L }
            // A folder added through the picker has no file path to ask for its size.
            val isPicked = vol.path.startsWith("saf:")
            val sizes by produceState(cached ?: (0L to 0L), vol.path, cached) {
                if (!isPicked) value = cached ?: withContext(Dispatchers.IO) { HomeRepository.readStatFs(File(vol.path)) }
            }
            val (total, free) = sizes
            StorageSummaryCard(
                label = vol.name,
                totalBytes = total,
                freeBytes = free,
                showBar = !isPicked,
                onClick = { onOpenPath(vol.path) },
            )
        }

        BasicText("CATEGORIES", style = PaperInkType.label.copy(color = colors.inkMuted))

        val summaries = overview.categories.ifEmpty {
            HomeCategory.entries.map { HomeCategorySummary(it, 0, 0L) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            summaries.chunked(cols).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowItems.forEach { item ->
                        CategoryTile(
                            summary = item,
                            scanning = overview.scanning,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenCategory(item.category) },
                        )
                    }
                    repeat(cols - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        if (bookmarks.isNotEmpty()) {
            BasicText("PLACES", style = PaperInkType.label.copy(color = colors.inkMuted))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(HomeCardShape)
                    .background(colors.surface),
            ) {
                bookmarks.forEachIndexed { idx, bm ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(role = Role.Button) { onOpenPath(bm.path) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BookmarkIcon(tint = colors.inkMuted, size = 18.dp)
                        Spacer(Modifier.width(12.dp))
                        BasicText(
                            bm.name,
                            style = PaperInkType.bodyStrong.copy(color = colors.ink),
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (idx < bookmarks.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(1.dp)
                                .background(colors.hairline),
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StorageSummaryCard(
    label: String,
    totalBytes: Long,
    freeBytes: Long,
    showBar: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedFraction = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(HomeCardShape)
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StorageIcon(tint = colors.ink, size = 20.dp)
                Spacer(Modifier.width(10.dp))
                BasicText(label, style = PaperInkType.label.copy(color = colors.ink))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (totalBytes > 0L) {
                    BasicText(
                        "${TransferFormatters.formatBytes(usedBytes)} / ${TransferFormatters.formatBytes(totalBytes)}",
                        style = PaperInkType.meta.copy(color = colors.inkMuted),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                ChevronRightIcon(tint = colors.inkMuted, iconSize = 14.dp)
            }
        }
        if (showBar) Spacer(Modifier.height(10.dp))
        if (showBar) Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(PaperInkShapes.pill)
                .background(colors.surfaceRaised),
        ) {
            val barFill = FileCategoryColors.paletteFor(FileCategory.CODE, colors.isDark).border
            Box(
                modifier = Modifier
                    .fillMaxWidth(usedFraction)
                    .height(6.dp)
                    .clip(PaperInkShapes.pill)
                    .background(barFill),
            )
        }
    }
}

@Composable
private fun CategoryTile(
    summary: HomeCategorySummary,
    scanning: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val mappedCategory = when (summary.category) {
        HomeCategory.IMAGES -> FileCategory.IMAGES
        HomeCategory.VIDEO -> FileCategory.VIDEO
        HomeCategory.AUDIO -> FileCategory.AUDIO
        HomeCategory.DOCUMENTS -> FileCategory.DOCUMENTS
        HomeCategory.ARCHIVES -> FileCategory.ARCHIVES
        HomeCategory.APPS -> FileCategory.APPS
        HomeCategory.RECENT -> FileCategory.OTHER
    }
    val palette = FileCategoryColors.paletteFor(mappedCategory, colors.isDark)
    Column(
        modifier = modifier
            .clip(TileShape)
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(PaperInkShapes.chip)
                .background(palette.bg),
            contentAlignment = Alignment.Center,
        ) {
            when (summary.category) {
                HomeCategory.ARCHIVES -> ArchiveIcon(tint = palette.text, size = 18.dp)
                HomeCategory.RECENT -> SearchIcon(tint = palette.text, size = 18.dp)
                HomeCategory.APPS -> FileSheetIcon(
                    tint = palette.border,
                    extTag = "APK",
                    size = 18.dp,
                    fill = palette.bg,
                    extColor = palette.text,
                )
                else -> FileSheetIcon(
                    tint = palette.border,
                    extTag = summary.category.routeKey.take(3),
                    size = 18.dp,
                    fill = palette.bg,
                    extColor = palette.text,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        BasicText(summary.category.label, style = PaperInkType.bodyStrong.copy(color = colors.ink), maxLines = 1)
        Spacer(Modifier.height(2.dp))
        val meta = "${summary.count} · ${TransferFormatters.formatBytes(summary.bytes)}"
        BasicText(meta, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1)
    }
}
