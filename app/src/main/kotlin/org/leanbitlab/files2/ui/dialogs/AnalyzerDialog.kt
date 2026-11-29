package org.leanbitlab.files2.ui.dialogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.CategoryTotal
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.ScanResult
import org.leanbitlab.files2.data.model.SizedFile
import org.leanbitlab.files2.ui.icons.BarChartIcon
import org.leanbitlab.files2.ui.icons.CategoryGridIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.DupesIcon
import org.leanbitlab.files2.ui.icons.InfoIcon
import org.leanbitlab.files2.ui.icons.StorageIcon
import org.leanbitlab.files2.ui.icons.TreemapIcon
import org.leanbitlab.files2.ui.screen.FloatingBar
import org.leanbitlab.files2.ui.screen.IconAction
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.state.AnalyzerController
import org.leanbitlab.files2.ui.state.AnalyzerState
import org.leanbitlab.files2.ui.state.AnalyzerTab
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val AnalyzerCardShape = RoundedCornerShape(14.dp)

/** Full-screen storage analyzer with bottom-docked console. [onReveal] opens the folder containing a file path. */
@Composable
fun AnalyzerDialog(
    state: AnalyzerState,
    controller: AnalyzerController,
    onReveal: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    BackHandler {
        val browsesTree = state.tab == AnalyzerTab.MAP || state.tab == AnalyzerTab.STORAGE
        if (!browsesTree || !controller.up()) onDismiss()
    }
    val hasSurfaceHeader = state.error == null && state.result != null &&
        (state.tab == AnalyzerTab.STORAGE || state.tab == AnalyzerTab.MAP)
    Column(Modifier.fillMaxSize().background(colors.bg)) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (hasSurfaceHeader) Modifier else Modifier.statusBarsPadding()),
        ) {
            val result = state.result
            val error = state.error
            when {
                error != null -> AnalyzerNote(error)
                result == null -> AnalyzerNote("SCANNING STORAGE")
                else -> when (state.tab) {
                    AnalyzerTab.STORAGE -> state.node?.let {
                        AnalyzerStorageList(
                            node = it,
                            onOpen = controller::open,
                            onUp = { controller.up() },
                            onReveal = onReveal,
                            onRescan = controller::rescan,
                        )
                    }
                    AnalyzerTab.MAP -> state.node?.let { AnalyzerTreemap(it, controller::open) { controller.up() } }
                    AnalyzerTab.LARGEST -> LargestList(result.largest, onReveal)
                    AnalyzerTab.TYPES -> TypesList(result)
                    AnalyzerTab.DUPES -> AnalyzerDupes(state, controller::findDuplicates, onReveal)
                }
            }
        }
        AnalyzerBottomDock(
            state = state,
            onSelectTab = controller::selectTab,
            onRevealFolder = { state.node?.path?.let(onReveal) },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun AnalyzerBottomDock(
    state: AnalyzerState,
    onSelectTab: (AnalyzerTab) -> Unit,
    onRevealFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val result = state.result
    val meta = buildString {
        append("${state.filesSeen} FILES · ${TransferFormatters.formatBytes(state.bytesSeen)}")
        if (result != null && result.skipped > 0) append(" · SKIPPED ${result.skipped}")
        if (state.scanning) append(" · SCANNING")
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = "ANALYZE · ${state.rootPath.substringAfterLast('/').ifEmpty { state.rootPath }}",
                style = PaperInkType.label.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            BasicText(meta, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1)
        }
        FloatingBar(horizontalArrangement = Arrangement.SpaceBetween) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnalyzerTab.entries.forEach { tab ->
                    AnalyzerTabIcon(tab = tab, on = state.tab == tab) { onSelectTab(tab) }
                }
            }
            Spacer(Modifier.width(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (state.node != null) {
                    val infoPal = FileCategoryColors.paletteFor(FileCategory.DOCUMENTS, colors.isDark)
                    val infoTint = FileCategoryColors.iconStroke(infoPal, colors.isDark)
                    IconAction(label = "Open folder in manager", contentColor = infoTint, onClick = onRevealFolder) {
                        InfoIcon(tint = it, iconSize = 18.dp)
                    }
                }
                IconAction(label = "Close analyzer", onClick = onDismiss) { CloseIcon(tint = it, size = 18.dp) }
            }
        }
    }
}

@Composable
private fun LargestList(files: List<SizedFile>, onReveal: (String) -> Unit) {
    if (files.isEmpty()) {
        AnalyzerNote("NO FILES")
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
    ) {
        items(files, key = { it.path }) { f ->
            AnalyzerRow(
                title = f.name,
                subtitle = f.path.substringBeforeLast('/'),
                trailing = TransferFormatters.formatBytes(f.bytes),
                onClick = { onReveal(f.path) },
            )
        }
    }
}

@Composable
private fun TypesList(result: ScanResult) {
    val colors = LocalPaperInkColors.current
    val total = result.totalBytes.coerceAtLeast(1L)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(result.categories, key = { it.category.name }) { c: CategoryTotal ->
            val palette = FileCategoryColors.paletteFor(c.category, colors.isDark)
            val pct = (c.bytes * 100f / total).coerceIn(0f, 100f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AnalyzerCardShape)
                    .background(colors.surface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(palette.border, PaperInkShapes.pill))
                    Spacer(Modifier.width(8.dp))
                    BasicText(c.category.label, Modifier.weight(1f), style = PaperInkType.bodyStrong.copy(color = colors.ink))
                    BasicText(
                        "${c.count} · ${TransferFormatters.formatBytes(c.bytes)} (${pct.toInt()}%)",
                        style = PaperInkType.meta.copy(color = colors.inkMuted),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(PaperInkShapes.pill)
                        .background(colors.surfaceRaised),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((c.bytes.toFloat() / total).coerceIn(0f, 1f))
                            .clip(PaperInkShapes.pill)
                            .background(palette.border),
                    )
                }
            }
        }
    }
}

@Composable
internal fun AnalyzerRow(title: String, subtitle: String, trailing: String, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(title, style = PaperInkType.bodyStrong.copy(color = colors.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                BasicText(subtitle, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (trailing.isNotEmpty()) {
                Spacer(Modifier.width(12.dp))
                BasicText(trailing, style = PaperInkType.meta.copy(color = colors.ink))
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(colors.hairline))
    }
}

@Composable
private fun AnalyzerTabIcon(tab: AnalyzerTab, on: Boolean, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val pal = when (tab) {
        AnalyzerTab.STORAGE -> FileCategoryColors.folderPalette(colors.isDark)
        AnalyzerTab.MAP -> FileCategoryColors.paletteFor(FileCategory.IMAGES, colors.isDark)
        AnalyzerTab.LARGEST -> FileCategoryColors.paletteFor(FileCategory.APPS, colors.isDark)
        AnalyzerTab.TYPES -> FileCategoryColors.paletteFor(FileCategory.AUDIO, colors.isDark)
        AnalyzerTab.DUPES -> FileCategoryColors.paletteFor(FileCategory.ARCHIVES, colors.isDark)
    }
    val tint = FileCategoryColors.iconStroke(pal, colors.isDark)
    val activeBg = lerp(pal.bg, pal.border, if (colors.isDark) 0.28f else 0.20f)
    IconAction(
        label = tab.label,
        contentColor = tint,
        containerColor = if (on) activeBg else null,
        onClick = onClick,
    ) { c ->
        when (tab) {
            AnalyzerTab.STORAGE -> StorageIcon(tint = c, size = 19.dp)
            AnalyzerTab.MAP -> TreemapIcon(tint = c, size = 19.dp)
            AnalyzerTab.LARGEST -> BarChartIcon(tint = c, size = 19.dp)
            AnalyzerTab.TYPES -> CategoryGridIcon(tint = c, size = 19.dp)
            AnalyzerTab.DUPES -> DupesIcon(tint = c, size = 19.dp)
        }
    }
}

@Composable
internal fun AnalyzerNote(text: String) {
    val colors = LocalPaperInkColors.current
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        BasicText(text, style = PaperInkType.label.copy(color = colors.inkMuted))
    }
}
