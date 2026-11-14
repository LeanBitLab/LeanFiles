package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.EyeIcon
import org.leanbitlab.files2.ui.icons.NewFolderIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.icons.SortIcon
import org.leanbitlab.files2.ui.icons.UpIcon
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.PathCrumb
import org.leanbitlab.files2.ui.state.SortSpec
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun BottomActionBar(
    state: DirUiState,
    onNavigateUp: () -> Unit,
    onSelectCrumb: (PathCrumb) -> Unit,
    onToggleHidden: () -> Unit,
    onCycleSort: () -> Unit,
    onNewFolder: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (state.breadcrumbs.size > 1) {
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onNavigateUp)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                UpIcon(tint = colors.ink, size = 20.dp)
            }
        }
        LazyRow(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(state.breadcrumbs) { idx, crumb ->
                if (idx > 0) {
                    BasicText(
                        "/",
                        style = PaperInkType.meta.copy(color = colors.inkFaint),
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }
                val isLast = idx == state.breadcrumbs.lastIndex
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable { onSelectCrumb(crumb) }
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        crumb.label.uppercase(),
                        style = PaperInkType.label.copy(color = if (isLast) colors.ink else colors.inkMuted)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(onClick = onOpenSearch)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            SearchIcon(tint = colors.ink, size = 18.dp)
        }
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(onClick = onNewFolder)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            NewFolderIcon(tint = colors.ink, size = 18.dp)
        }
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(onClick = onToggleHidden)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EyeIcon(
                tint = if (state.showHidden) colors.ink else colors.inkMuted,
                visible = state.showHidden,
                size = 18.dp
            )
        }
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(onClick = onCycleSort)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SortIcon(tint = colors.ink, size = 18.dp)
            Spacer(modifier = Modifier.width(4.dp))
            BasicText(
                SortSpec.labelFor(state.sortField, state.sortDesc),
                style = PaperInkType.label.copy(color = colors.ink)
            )
        }
    }
}
