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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.data.repo.HomeCategory
import org.leanbitlab.files2.ui.icons.CheckIcon
import org.leanbitlab.files2.ui.icons.PlusIcon
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.theme.barDp
import org.leanbitlab.files2.ui.theme.CategoryPalette
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TopLocationHeader(
    state: DirUiState,
    onRequestStorageAccess: () -> Unit,
    tabs: List<TabItem> = emptyList(),
    activeTabIndex: Int = 0,
    onSelectTab: (Int) -> Unit = {},
    onNewTab: () -> Unit = {},
) {
    val colors = LocalPaperInkColors.current
    Column(modifier = Modifier.fillMaxWidth().background(colors.surface)) {
        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(top = 6.dp, bottom = 6.dp)) {
            TabStrip(tabs, activeTabIndex, onSelectTab, onNewTab)
            if (!state.hasAllFilesAccess) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .background(colors.bg, PaperInkShapes.dialog)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        BasicText("LIMITED STORAGE SCOPE", style = PaperInkType.label.copy(color = colors.ink))
                        Spacer(modifier = Modifier.height(2.dp))
                        BasicText("Grant All-Files access to browse /storage/emulated/0.", style = PaperInkType.meta.copy(color = colors.inkMuted))
                    }
                    InkButton(label = "GRANT", filled = true, icon = { CheckIcon(tint = it) }, onClick = onRequestStorageAccess)
                }
            }
        }
    }
}

@Composable
private fun TabStrip(
    tabs: List<TabItem>,
    activeTabIndex: Int,
    onSelectTab: (Int) -> Unit,
    onNewTab: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val listState = rememberLazyListState()
    LaunchedEffect(activeTabIndex, tabs.size) {
        if (activeTabIndex in tabs.indices) {
            listState.animateScrollToItem(activeTabIndex)
        }
    }
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(tabs.size) { idx ->
            val isActive = idx == activeTabIndex
            val tabPal = tabPalette(tabs[idx].path, colors.isDark)
            val ink = if (isActive) tabPal.text else colors.ink
            val activeBg = lerp(tabPal.bg, tabPal.border, if (colors.isDark) 0.28f else 0.24f)
            Box(
                modifier = Modifier
                    .clip(PaperInkShapes.chip)
                    .background(if (isActive) activeBg else colors.surfaceRaised, PaperInkShapes.chip)
                    .clickable { onSelectTab(idx) }
                    .padding(horizontal = 12.dp, vertical = barDp(6.dp, 3.dp)),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    tabs[idx].displayName,
                    style = PaperInkType.label.copy(color = ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item {
            Box(
                modifier = Modifier
                    .clip(PaperInkShapes.chip)
                    .background(colors.surfaceRaised)
                    .clickable(role = Role.Button, onClick = onNewTab)
                    .padding(horizontal = 10.dp, vertical = barDp(6.dp, 3.dp))
                    .semantics { contentDescription = "New tab" },
                contentAlignment = Alignment.Center,
            ) {
                PlusIcon(tint = colors.ink, size = 14.dp)
            }
        }
    }
}

private fun tabPalette(path: String, isDark: Boolean): CategoryPalette = when {
    path == "home:" -> FileCategoryColors.paletteFor(FileCategory.CODE, isDark)
    path == "trash:" || path.startsWith("trash:/") -> FileCategoryColors.paletteFor(FileCategory.VIDEO, isDark)
    path.startsWith("zip:") || path.startsWith("archive:") -> FileCategoryColors.paletteFor(FileCategory.ARCHIVES, isDark)
    path.startsWith("home:cat/") -> {
        val cat = when (HomeCategory.fromRoute(path)) {
            HomeCategory.IMAGES -> FileCategory.IMAGES
            HomeCategory.VIDEO -> FileCategory.VIDEO
            HomeCategory.AUDIO -> FileCategory.AUDIO
            HomeCategory.DOCUMENTS -> FileCategory.DOCUMENTS
            HomeCategory.ARCHIVES -> FileCategory.ARCHIVES
            HomeCategory.APPS -> FileCategory.APPS
            HomeCategory.RECENT, null -> FileCategory.OTHER
        }
        FileCategoryColors.paletteFor(cat, isDark)
    }
    else -> FileCategoryColors.folderPalette(isDark)
}

@Composable
fun InkButton(
    label: String,
    filled: Boolean = true,
    icon: (@Composable (Color) -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val pal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val mod = if (filled) {
        Modifier
            .background(pal.bg, PaperInkShapes.button)
    } else {
        Modifier.background(colors.surfaceRaised, PaperInkShapes.button)
    }
    Box(
        modifier = Modifier
            .heightIn(min = barDp(48.dp, 36.dp))
            .clip(PaperInkShapes.button)
            .then(mod)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val fg = if (filled) pal.text else colors.ink
        if (icon != null) icon(fg) else BasicText(label, style = PaperInkType.label.copy(color = fg))
    }
}
