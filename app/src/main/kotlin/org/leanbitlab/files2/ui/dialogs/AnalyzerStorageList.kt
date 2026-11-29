package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.DirNode
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.ui.icons.ChevronLeftIcon
import org.leanbitlab.files2.ui.icons.FileSheetIcon
import org.leanbitlab.files2.ui.icons.FolderIcon
import org.leanbitlab.files2.ui.icons.RetryIcon
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

private val StorageRowShape = RoundedCornerShape(12.dp)

@Composable
fun AnalyzerStorageList(
    node: DirNode,
    onOpen: (DirNode) -> Unit,
    onUp: () -> Unit,
    onReveal: (String) -> Unit,
    onRescan: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val folderPal = FileCategoryColors.folderPalette(colors.isDark)
    val docPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val totalBytes = node.bytes.coerceAtLeast(1L)
    val rowCount = node.children.size + if (node.fileCount > 0) 1 else 0

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (node.parent != null) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(PaperInkShapes.chip)
                            .background(colors.surfaceRaised)
                            .clickable(role = Role.Button, onClick = onUp)
                            .semantics { contentDescription = "Up one folder" },
                        contentAlignment = Alignment.Center,
                    ) {
                        ChevronLeftIcon(tint = colors.ink, iconSize = 16.dp)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                BasicText(
                    text = node.path,
                    style = PaperInkType.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(PaperInkShapes.chip)
                        .background(colors.surfaceRaised)
                        .clickable(role = Role.Button, onClick = onRescan)
                        .semantics { contentDescription = "Rescan storage" },
                    contentAlignment = Alignment.Center,
                ) {
                    RetryIcon(tint = colors.ink, size = 16.dp)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText("$rowCount items", style = PaperInkType.meta.copy(color = colors.inkMuted))
                BasicText("${TransferFormatters.formatBytes(node.bytes)} used", style = PaperInkType.meta.copy(color = colors.inkMuted))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))

        if (rowCount == 0) {
            AnalyzerNote("EMPTY FOLDER")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(node.children, key = { it.path }) { child ->
                    val frac = (child.bytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    val itemsCount = child.children.size + child.fileCount
                    StorageBarRow(
                        title = child.name,
                        subtitle = "${TransferFormatters.formatBytes(child.bytes)} · ${(frac * 100).toInt()}%",
                        countLabel = "$itemsCount ${if (itemsCount == 1) "item" else "items"}",
                        fraction = frac,
                        barColor = folderPal.bg,
                        leading = { FolderIcon(tint = folderPal.border, fill = folderPal.bg, size = 24.dp) },
                        onClick = { onOpen(child) },
                    )
                }
                if (node.fileCount > 0) {
                    item(key = "loose_files") {
                        val frac = (node.fileBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        StorageBarRow(
                            title = "Loose files",
                            subtitle = "${TransferFormatters.formatBytes(node.fileBytes)} · ${(frac * 100).toInt()}%",
                            countLabel = "${node.fileCount} ${if (node.fileCount == 1) "file" else "files"}",
                            fraction = frac,
                            barColor = docPal.bg,
                            leading = {
                                FileSheetIcon(tint = docPal.border, extTag = "", size = 24.dp, fill = docPal.bg, extColor = docPal.text)
                            },
                            onClick = { onReveal(node.path) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageBarRow(
    title: String,
    subtitle: String,
    countLabel: String,
    fraction: Float,
    barColor: Color,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(StorageRowShape)
            .background(colors.surface, StorageRowShape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction.coerceAtLeast(0.02f))
                    .background(barColor),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading()
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = title,
                    style = PaperInkType.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = subtitle,
                    style = PaperInkType.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            BasicText(
                text = countLabel,
                style = PaperInkType.meta.copy(color = colors.inkMuted),
                maxLines = 1,
            )
        }
    }
}
