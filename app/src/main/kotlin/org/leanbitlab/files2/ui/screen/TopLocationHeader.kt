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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.MenuIcon
import org.leanbitlab.files2.ui.icons.PlusIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TopLocationHeader(
    state: DirUiState,
    onRequestStorageAccess: () -> Unit,
    onOpenDrawer: () -> Unit = {},
    tabs: List<TabItem> = emptyList(),
    activeTabIndex: Int = 0,
    onSelectTab: (Int) -> Unit = {},
    onCloseTab: (Int) -> Unit = {},
    onNewTab: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onCloseSearch: () -> Unit = {},
) {
    val colors = LocalPaperInkColors.current
    val modeLabel = when (state.storageMode) {
        StorageMode.ALL_FILES -> "ALL FILES"
        StorageMode.SAF_TREE -> "SAF TREE"
        StorageMode.APP_SCOPED -> "APP SCOPED"
    }
    Column(modifier = Modifier.fillMaxWidth().background(colors.bg).padding(horizontal = 4.dp, vertical = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.isSearchActive) {
                IconAction(label = "Close search", bordered = false, onClick = onCloseSearch) { CloseIcon(tint = it, size = 18.dp) }
                HeaderSearchField(state.searchQuery, onSearchQueryChange, Modifier.weight(1f))
                Spacer(modifier = Modifier.width(8.dp))
            } else {
                IconAction(label = "Menu", bordered = false, onClick = onOpenDrawer) { MenuIcon(tint = it) }
                BasicText(
                    state.breadcrumbs.lastOrNull()?.label ?: "LEANFILES2",
                    style = PaperInkType.title.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )
                IconAction(label = "Search", bordered = false, onClick = onOpenSearch) { SearchIcon(tint = it, size = 20.dp) }
                IconAction(label = "New tab", bordered = false, onClick = onNewTab) { PlusIcon(tint = it) }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                "${state.snapshot?.count ?: 0} ITEMS · ${state.currentPathDisplay}",
                style = PaperInkType.meta.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (state.storageMode != StorageMode.ALL_FILES) {
                Spacer(modifier = Modifier.width(8.dp))
                BasicText(
                    modeLabel,
                    style = PaperInkType.label.copy(color = colors.inkMuted),
                    modifier = Modifier
                        .border(1.dp, colors.hairline, PaperInkShapes.pill)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        if (tabs.size > 1) {
            Spacer(modifier = Modifier.height(8.dp))
            TabStrip(tabs, activeTabIndex, onSelectTab, onCloseTab)
        }
        if (!state.hasAllFilesAccess) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .fillMaxWidth()
                    .background(colors.surface, PaperInkShapes.dialog)
                    .border(1.dp, colors.hairline, PaperInkShapes.dialog)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    BasicText("LIMITED STORAGE SCOPE", style = PaperInkType.label.copy(color = colors.ink))
                    Spacer(modifier = Modifier.height(2.dp))
                    BasicText("Grant All-Files access to browse /storage/emulated/0.", style = PaperInkType.meta.copy(color = colors.inkMuted))
                }
                InkButton(label = "GRANT", filled = true, onClick = onRequestStorageAccess)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
}

@Composable
private fun TabStrip(tabs: List<TabItem>, activeTabIndex: Int, onSelectTab: (Int) -> Unit, onCloseTab: (Int) -> Unit) {
    val colors = LocalPaperInkColors.current
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(tabs.size) { idx ->
            val isActive = idx == activeTabIndex
            val ink = if (isActive) colors.inverseInk else colors.ink
            Row(
                modifier = Modifier
                    .clip(PaperInkShapes.pill)
                    .background(if (isActive) colors.inverseBg else colors.surface)
                    .border(1.dp, colors.hairline, PaperInkShapes.pill),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clickable { onSelectTab(idx) }
                        .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(tabs[idx].displayName, style = PaperInkType.label.copy(color = ink))
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(14.dp)
                        .background(if (isActive) ink.copy(alpha = 0.35f) else colors.hairline)
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(PaperInkShapes.pill)
                        .clickable { onCloseTab(idx) }
                        .semantics { contentDescription = "Close tab" },
                    contentAlignment = Alignment.Center,
                ) {
                    CloseIcon(tint = ink, size = 12.dp)
                }
            }
        }
    }
}

@Composable
private fun HeaderSearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier) {
    val colors = LocalPaperInkColors.current
    val focusRequester = remember { FocusRequester() }
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.focusRequester(focusRequester),
        textStyle = PaperInkType.body.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.ink),
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .background(colors.surface, PaperInkShapes.pill)
                    .border(1.dp, colors.hairline, PaperInkShapes.pill)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SearchIcon(tint = colors.inkMuted, size = 16.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) BasicText("Search this folder", style = PaperInkType.body.copy(color = colors.inkFaint))
                    inner()
                }
            }
        },
    )
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}

@Composable
fun InkButton(label: String, filled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (filled) Modifier.background(colors.inverseBg, PaperInkShapes.button) else Modifier.border(1.dp, colors.hairline, PaperInkShapes.button)
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(PaperInkShapes.button)
            .then(mod)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = PaperInkType.label.copy(color = if (filled) colors.inverseInk else colors.ink))
    }
}
