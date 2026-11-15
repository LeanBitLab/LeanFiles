package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TopLocationHeader(
    state: DirUiState,
    onRequestStorageAccess: () -> Unit,
    onOpenTrash: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    tabs: List<org.leanbitlab.files2.data.model.TabItem> = emptyList(),
    activeTabIndex: Int = 0,
    onSelectTab: (Int) -> Unit = {},
    onCloseTab: (Int) -> Unit = {},
    onCycleSort: () -> Unit = {},
) {
    val colors = LocalPaperInkColors.current
    val modeLabel = when (state.storageMode) {
        StorageMode.ALL_FILES -> "ALL FILES"
        StorageMode.SAF_TREE -> "SAF TREE"
        StorageMode.APP_SCOPED -> "APP SCOPED"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.bg)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val titleText = if (state.isSearchActive) "SEARCH" else (state.breadcrumbs.lastOrNull()?.label ?: "LEANFILES2")
            BasicText(
                titleText,
                style = PaperInkType.title.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenDrawer)
            )
            Spacer(modifier = Modifier.width(12.dp))
            BasicText(
                modeLabel,
                style = PaperInkType.label.copy(color = colors.inkMuted),
                modifier = Modifier
                    .border(1.dp, colors.hairline, PaperInkShapes.chip)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        BasicText(
            "${state.snapshot?.count ?: 0} ITEMS · ${state.currentPathDisplay}",
            style = PaperInkType.meta.copy(color = colors.inkMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (tabs.size > 1) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.foundation.lazy.LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(tabs.size) { idx ->
                        val tab = tabs[idx]
                        val isActive = idx == activeTabIndex
                        val bg = if (isActive) colors.inverseBg else colors.surface
                        val ink = if (isActive) colors.inverseInk else colors.ink
                        Row(
                            modifier = Modifier
                                .border(1.dp, colors.hairline, PaperInkShapes.chip)
                                .background(bg, PaperInkShapes.chip)
                                .clickable { onSelectTab(idx) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicText(tab.displayName, style = PaperInkType.label.copy(color = ink))
                            Spacer(modifier = Modifier.width(4.dp))
                            BasicText(
                                "x",
                                style = PaperInkType.meta.copy(color = ink),
                                modifier = Modifier.clickable { onCloseTab(idx) }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                BasicText(
                    org.leanbitlab.files2.ui.state.SortSpec.labelFor(state.sortField, state.sortDesc),
                    style = PaperInkType.label.copy(color = colors.ink),
                    modifier = Modifier
                        .border(1.dp, colors.hairline, PaperInkShapes.chip)
                        .clickable(onClick = onCycleSort)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        if (!state.hasAllFilesAccess) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface, PaperInkShapes.dialog)
                    .border(1.dp, colors.hairline, PaperInkShapes.dialog)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    BasicText("LIMITED STORAGE SCOPE", style = PaperInkType.label.copy(color = colors.ink))
                    Spacer(modifier = Modifier.height(2.dp))
                    BasicText("Grant All-Files access to browse /storage/emulated/0.", style = PaperInkType.meta.copy(color = colors.inkMuted))
                }
                InkButton(label = "GRANT", filled = true, onClick = onRequestStorageAccess)
            }
        }
    }
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
}

@Composable
fun InkButton(label: String, filled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (filled) Modifier.background(colors.inverseBg, PaperInkShapes.button) else Modifier.border(1.dp, colors.hairline, PaperInkShapes.button)
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .then(mod)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(label, style = PaperInkType.label.copy(color = if (filled) colors.inverseInk else colors.ink))
    }
}
