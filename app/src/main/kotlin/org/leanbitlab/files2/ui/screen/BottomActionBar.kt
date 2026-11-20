package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.EyeIcon
import org.leanbitlab.files2.ui.icons.NewFolderIcon
import org.leanbitlab.files2.ui.icons.UpIcon
import org.leanbitlab.files2.ui.icons.ViewModeIcon
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.PathCrumb
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun BottomActionBar(
    state: DirUiState,
    onNavigateUp: () -> Unit,
    onSelectCrumb: (PathCrumb) -> Unit,
    onToggleHidden: () -> Unit,
    onSetSort: (Int, Boolean) -> Unit,
    onCycleViewMode: () -> Unit,
    onNewFolder: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    FloatingBar {
        if (state.breadcrumbs.size > 1) {
            IconAction(label = "Up", onClick = onNavigateUp) { UpIcon(tint = it, size = 20.dp) }
        }
        LazyRow(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(state.breadcrumbs) { idx, crumb ->
                if (idx > 0) {
                    BasicText(
                        "/",
                        style = PaperInkType.meta.copy(color = colors.inkFaint),
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
                val isLast = idx == state.breadcrumbs.lastIndex
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clickable { onSelectCrumb(crumb) }
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        crumb.label.uppercase(),
                        style = PaperInkType.label.copy(color = if (isLast) colors.ink else colors.inkMuted),
                    )
                }
            }
        }
        IconAction(label = "New folder", onClick = onNewFolder) { NewFolderIcon(tint = it, size = 18.dp) }
        IconAction(label = if (state.showHidden) "Hide hidden files" else "Show hidden files", onClick = onToggleHidden) {
            EyeIcon(tint = if (state.showHidden) it else colors.inkMuted, visible = state.showHidden, size = 18.dp)
        }
        IconAction(label = "View mode", onClick = onCycleViewMode) {
            val lines = when (state.viewMode) {
                ViewMode.GRID, ViewMode.LIST -> 3
                ViewMode.COMPACT -> 4
                ViewMode.DENSE -> 5
            }
            ViewModeIcon(tint = it, grid = state.viewMode == ViewMode.GRID, lines = lines, size = 18.dp)
        }
        SortMenuButton(field = state.sortField, desc = state.sortDesc, onSelect = onSetSort)
    }
}
