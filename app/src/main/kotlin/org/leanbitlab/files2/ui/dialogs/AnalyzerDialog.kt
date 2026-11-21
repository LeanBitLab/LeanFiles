package org.leanbitlab.files2.ui.dialogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .border(1.dp, colors.hairline)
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
            BasicText(meta, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1)
        }
        Box(
            modifier = Modifier.size(36.dp).clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            CloseIcon(tint = colors.ink, size = 20.dp)
        }
    }
}

@Composable
private fun LargestList(files: List<SizedFile>, onReveal: (String) -> Unit) {
    if (files.isEmpty()) {
        AnalyzerNote("NO FILES")
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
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
    LazyColumn(Modifier.fillMaxSize()) {
        items(result.categories, key = { it.category.name }) { c: CategoryTotal ->
            val palette = FileCategoryColors.paletteFor(c.category, colors.isDark)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(palette.border, PaperInkShapes.pill))
                    Spacer(Modifier.width(8.dp))
                    BasicText(c.category.label, Modifier.weight(1f), style = PaperInkType.bodyStrong.copy(color = colors.ink))
                    BasicText(
                        "${c.count} · ${TransferFormatters.formatBytes(c.bytes)}",
                        style = PaperInkType.meta.copy(color = colors.inkMuted),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).background(colors.hairline)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(c.bytes.toFloat() / total).background(palette.border))
                }
            }
        }
    }
}

@Composable
internal fun AnalyzerRow(title: String, subtitle: String, trailing: String, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(title, style = PaperInkType.body.copy(color = colors.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(subtitle, style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        BasicText(trailing, style = PaperInkType.meta.copy(color = colors.ink))
    }
}

@Composable
internal fun AnalyzerChip(label: String, on: Boolean, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (on) Modifier.background(colors.inverseBg, PaperInkShapes.button)
    else Modifier.border(1.dp, colors.hairline, PaperInkShapes.button)
    Box(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .then(mod)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp),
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
