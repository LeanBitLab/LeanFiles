package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.EyeIcon
import org.leanbitlab.files2.ui.icons.NewFolderIcon
import org.leanbitlab.files2.ui.icons.UpIcon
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
    onSetViewMode: (ViewMode) -> Unit,
    onNewFolder: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val chipShape = RoundedCornerShape(8.dp)
    FloatingBar {
        if (state.breadcrumbs.size > 1) {
            IconAction(label = "Up", onClick = onNavigateUp) { UpIcon(tint = it, size = 22.dp) }
            Spacer(modifier = Modifier.width(4.dp))
        }
        LazyRow(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(state.breadcrumbs) { idx, crumb ->
                if (idx > 0) {
                    BasicText(
                        "/",
                        style = PaperInkType.meta.copy(color = colors.inkFaint),
                        modifier = Modifier.padding(horizontal = 3.dp),
                    )
                }
                val isLast = idx == state.breadcrumbs.lastIndex
                Box(
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .background(if (isLast) colors.surface else Color.Transparent, chipShape)
                        .border(1.dp, if (isLast) colors.hairline else Color.Transparent, chipShape)
                        .clickable { onSelectCrumb(crumb) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        crumb.label.uppercase(),
                        style = PaperInkType.label.copy(color = if (isLast) colors.ink else colors.inkMuted),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(4.dp))
        IconAction(label = "New folder", onClick = onNewFolder) { NewFolderIcon(tint = it, size = 20.dp) }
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
