package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.ui.icons.ArchiveIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.DeleteIcon
import org.leanbitlab.files2.ui.icons.LeftIcon
import org.leanbitlab.files2.ui.icons.MenuIcon
import org.leanbitlab.files2.ui.icons.NewFolderIcon
import org.leanbitlab.files2.ui.icons.RightIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun BottomActionBar(
    state: DirUiState,
    onOpenDrawer: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateDown: () -> Unit,
    onToggleHidden: () -> Unit,
    onOpenSearch: () -> Unit,
    onSetSort: (Int, Boolean) -> Unit,
    onSetViewMode: (ViewMode) -> Unit,
    onNewFolder: () -> Unit,
    onExtractArchive: () -> Unit = {},
    onEmptyTrash: () -> Unit = {},
) {
    val canUp = state.breadcrumbs.size > 1
    val canDown = (state.snapshot?.count ?: 0) > 0
    FloatingBar {
        IconAction(label = "Menu", onClick = onOpenDrawer) {
            MenuIcon(tint = it, size = 20.dp)
        }
        Spacer(modifier = Modifier.width(4.dp))
        IconAction(label = "Back", enabled = canUp, onClick = onNavigateUp) {
            LeftIcon(tint = it, size = 20.dp)
        }
        Spacer(modifier = Modifier.width(4.dp))
        IconAction(label = "Forward", enabled = canDown, onClick = onNavigateDown) {
            RightIcon(tint = it, size = 20.dp)
        }
        Spacer(modifier = Modifier.weight(1f))
        when {
            state.isTrash -> {
                IconAction(label = "Empty trash", onClick = onEmptyTrash) {
                    DeleteIcon(tint = it, size = 20.dp)
                }
            }
            state.isArchive -> {
                IconAction(label = "Extract archive", onClick = onExtractArchive) {
                    ArchiveIcon(tint = it, size = 20.dp)
                }
            }
            else -> {
                IconAction(label = "New folder", onClick = onNewFolder) {
                    NewFolderIcon(tint = it, size = 20.dp)
                }
            }
        }
        Spacer(modifier = Modifier.width(4.dp))
        IconAction(label = "Search", onClick = onOpenSearch) {
            SearchIcon(tint = it, size = 20.dp)
        }
        Spacer(modifier = Modifier.width(4.dp))
        ViewModeMenuButton(
            viewMode = state.viewMode,
            showHidden = state.showHidden,
            onToggleHidden = onToggleHidden,
            onSelect = onSetViewMode,
        )
        Spacer(modifier = Modifier.width(4.dp))
        SortMenuButton(field = state.sortField, desc = state.sortDesc, onSelect = onSetSort)
    }
}

private val SearchStripShape = RoundedCornerShape(12.dp)

/** Staged search bar displayed directly above the bottom action bar. */
@Composable
fun SearchStrip(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .shadow(4.dp, SearchStripShape)
            .clip(SearchStripShape)
            .background(colors.surfaceRaised)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(label = "Close search", onClick = onClose) { CloseIcon(tint = it, size = 18.dp) }
        Spacer(modifier = Modifier.width(6.dp))
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f).focusRequester(focusRequester),
            textStyle = PaperInkType.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.ink),
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            decorationBox = { inner ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .background(colors.surface, PaperInkShapes.pill)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SearchIcon(tint = colors.inkMuted, size = 16.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            BasicText("Search this folder", style = PaperInkType.body.copy(color = colors.inkFaint))
                        }
                        inner()
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clickable { onQueryChange("") }
                                .semantics { contentDescription = "Clear query" },
                            contentAlignment = Alignment.Center,
                        ) {
                            CloseIcon(tint = colors.inkMuted, size = 14.dp)
                        }
                    }
                }
            },
        )
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}
