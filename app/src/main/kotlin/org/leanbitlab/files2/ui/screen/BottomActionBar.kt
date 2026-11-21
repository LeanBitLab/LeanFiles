package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.DownIcon
import org.leanbitlab.files2.ui.icons.EyeIcon
import org.leanbitlab.files2.ui.icons.MenuIcon
import org.leanbitlab.files2.ui.icons.NewFolderIcon
import org.leanbitlab.files2.ui.icons.UpIcon
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors

@Composable
fun BottomActionBar(
    state: DirUiState,
    onOpenDrawer: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: () -> Unit,
    onToggleHidden: () -> Unit,
    onSetSort: (Int, Boolean) -> Unit,
    onSetViewMode: (ViewMode) -> Unit,
    onNewFolder: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val canUp = state.breadcrumbs.size > 1
    val canDown = (state.snapshot?.count ?: 0) > 0
    FloatingBar {
        IconAction(label = "Menu", onClick = onOpenDrawer) {
            MenuIcon(tint = it, size = 20.dp)
        }
        Spacer(modifier = Modifier.width(4.dp))
        IconAction(label = "Up", enabled = canUp, onClick = onNavigateUp) {
            UpIcon(tint = it, size = 20.dp)
        }
        Spacer(modifier = Modifier.width(4.dp))
        IconAction(label = "Down", enabled = canDown, onClick = onNavigateDown) {
            DownIcon(tint = it, size = 20.dp)
        }
        Spacer(modifier = Modifier.weight(1f))
        IconAction(label = "New folder", onClick = onNewFolder) {
            NewFolderIcon(tint = it, size = 20.dp)
        }
        Spacer(modifier = Modifier.width(4.dp))
        IconAction(label = if (state.showHidden) "Hide hidden files" else "Show hidden files", onClick = onToggleHidden) {
            EyeIcon(tint = if (state.showHidden) it else colors.inkMuted, visible = state.showHidden, size = 22.dp)
        }
        Spacer(modifier = Modifier.width(4.dp))
        ViewModeMenuButton(viewMode = state.viewMode, onSelect = onSetViewMode)
        Spacer(modifier = Modifier.width(4.dp))
        SortMenuButton(field = state.sortField, desc = state.sortDesc, onSelect = onSetSort)
    }
}
