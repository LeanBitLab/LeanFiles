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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.CategoryTotal
import org.leanbitlab.files2.data.model.ScanResult
import org.leanbitlab.files2.data.model.SizedFile
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.state.AnalyzerController
import org.leanbitlab.files2.ui.state.AnalyzerState
import org.leanbitlab.files2.ui.state.AnalyzerTab
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val AnalyzerCardShape = RoundedCornerShape(14.dp)

/** Full-screen storage analyzer. [onReveal] opens the folder containing a file path. */
@Composable
fun AnalyzerDialog(
    state: AnalyzerState,
    controller: AnalyzerController,
    onReveal: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    BackHandler {
        if (state.tab != AnalyzerTab.MAP || !controller.up()) onDismiss()
    }
    Column(Modifier.fillMaxSize().background(colors.bg).safeDrawingPadding()) {
        AnalyzerTopBar(state, onDismiss)
        val result = state.result
        val error = state.error
        when {
            error != null -> AnalyzerNote(error)
            result == null -> AnalyzerNote("SCANNING")
            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AnalyzerTab.entries.forEach { tab ->
                        AnalyzerChip(tab.label, on = state.tab == tab) { controller.selectTab(tab) }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (state.tab) {
                        AnalyzerTab.MAP -> state.node?.let { AnalyzerTreemap(it, controller::open) { controller.up() } }
                        AnalyzerTab.LARGEST -> LargestList(result.largest, onReveal)
                        AnalyzerTab.TYPES -> TypesList(result)
                        AnalyzerTab.DUPES -> AnalyzerDupes(state, controller::findDuplicates, onReveal)
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyzerTopBar(state: AnalyzerState, onDismiss: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val result = state.result
    val meta = buildString {
        append("${state.filesSeen} FILES · ${TransferFormatters.formatBytes(state.bytesSeen)}")
        if (result != null && result.skipped > 0) append(" · SKIPPED ${result.skipped}")
        if (state.scanning) append(" · SCANNING")
    }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = "ANALYZE · ${state.rootPath.substringAfterLast('/').ifEmpty { state.rootPath }}",
                    style = PaperInkType.label.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                BasicText(meta, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(PaperInkShapes.pill)
                    .background(colors.surfaceRaised)
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                CloseIcon(tint = colors.ink, size = 18.dp)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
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
        contentPadding = PaddingValues(bottom = 16.dp),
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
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
internal fun AnalyzerChip(label: String, on: Boolean, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (on) Modifier.background(colors.inverseBg, PaperInkShapes.button)
    else Modifier.background(colors.surfaceRaised, PaperInkShapes.button)
    Box(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(PaperInkShapes.button)
            .then(mod)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = PaperInkType.label.copy(color = if (on) colors.inverseInk else colors.ink))
    }
}

@Composable
internal fun AnalyzerNote(text: String) {
    val colors = LocalPaperInkColors.current
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        BasicText(text, style = PaperInkType.label.copy(color = colors.inkMuted))
    }
}
