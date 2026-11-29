package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.DirNode
import org.leanbitlab.files2.data.repo.Squarify
import org.leanbitlab.files2.data.repo.Tile
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType

private const val MAX_TILES = 24

/** One treemap cell: a child directory (tappable) or an aggregate of loose files / small dirs. */
private class MapItem(val label: String, val bytes: Long, val dir: DirNode?)

private fun itemsOf(node: DirNode): List<MapItem> {
    val dirs = node.children.filter { it.bytes > 0 }
    val shown = dirs.take(MAX_TILES - 2)
    val out = shown.mapTo(ArrayList()) { MapItem(it.name, it.bytes, it) }
    val rest = dirs.drop(shown.size)
    if (rest.isNotEmpty()) out.add(MapItem("${rest.size} MORE", rest.sumOf { it.bytes }, null))
    if (node.fileBytes > 0) out.add(MapItem("${node.fileCount} FILES", node.fileBytes, null))
    return out.sortedByDescending { it.bytes }
}

@Composable
fun AnalyzerTreemap(node: DirNode, onOpen: (DirNode) -> Unit, onUp: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val items = remember(node) { itemsOf(node) }
    val measurer = rememberTextMeasurer()
    // Written by the draw pass, read by the tap handler; both share the same item list.
    val tiles = remember(items) { ArrayList<Tile>() }
    Column(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .statusBarsPadding()
                .heightIn(min = 44.dp)
                .clickable(enabled = node.parent != null, role = Role.Button, onClick = onUp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val prefix = if (node.parent != null) "← " else ""
            BasicText(
                text = "$prefix${node.name} · ${TransferFormatters.formatBytes(node.bytes)}",
                style = PaperInkType.label.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
        if (items.isEmpty()) AnalyzerNote("EMPTY") else Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
                .semantics { contentDescription = items.take(5).joinToString { "${it.label} ${TransferFormatters.formatBytes(it.bytes)}" } }
                .pointerInput(items) {
                    detectTapGestures { p ->
                        val i = tiles.indexOfFirst { it.contains(p.x, p.y) }
                        items.getOrNull(i)?.dir?.let(onOpen)
                    }
                },
        ) {
            tiles.clear()
            tiles.addAll(Squarify.layout(items.map { it.bytes.toDouble() }, 0f, 0f, size.width, size.height))
            val max = items.first().bytes.toFloat()
            val labelStyle = PaperInkType.meta.copy(color = colors.ink)
            val gap = 2.dp.toPx()
            val folderPal = FileCategoryColors.folderPalette(colors.isDark)
            tiles.forEachIndexed { i, t ->
                val item = items[i]
                val ratio = (item.bytes / max).coerceIn(0f, 1f)
                val topLeft = Offset(t.x + gap / 2, t.y + gap / 2)
                val sz = Size((t.w - gap).coerceAtLeast(0f), (t.h - gap).coerceAtLeast(0f))
                val tileBg = if (item.dir != null) {
                    folderPal.bg.copy(alpha = 0.35f + 0.45f * ratio)
                } else {
                    colors.surfaceRaised
                }
                val tileBorder = if (item.dir != null) folderPal.border.copy(alpha = 0.6f) else colors.hairline
                drawRect(tileBg, topLeft, sz)
                drawRect(tileBorder, topLeft, sz, style = Stroke(1f))
                val pad = 6.dp.toPx()
                if (sz.width > 48.dp.toPx() && sz.height > 28.dp.toPx()) {
                    val text = "${item.label}\n${TransferFormatters.formatBytes(item.bytes)}"
                    val layout = measurer.measure(
                        text, labelStyle, overflow = TextOverflow.Ellipsis, maxLines = 2,
                        constraints = Constraints(maxWidth = (sz.width - 2 * pad).toInt().coerceAtLeast(1)),
                    )
                    drawText(layout, topLeft = Offset(topLeft.x + pad, topLeft.y + pad))
                }
            }
        }
    }
}
