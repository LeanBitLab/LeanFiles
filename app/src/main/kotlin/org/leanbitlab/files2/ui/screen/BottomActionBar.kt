package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.ui.icons.AnalyzeIcon
import org.leanbitlab.files2.ui.icons.ArchiveIcon
import org.leanbitlab.files2.ui.icons.CloseIcon
import org.leanbitlab.files2.ui.icons.DeleteIcon
import org.leanbitlab.files2.ui.icons.HomeIcon
import org.leanbitlab.files2.ui.icons.MenuIcon
import org.leanbitlab.files2.ui.icons.NewFolderIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.icons.SettingsIcon
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.theme.barDp
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun BottomActionBar(
    state: DirUiState,
    onOpenDrawer: () -> Unit,
    canCloseTab: Boolean = false,
    onCloseTab: () -> Unit = {},
    onGoHome: () -> Unit = {},
    onToggleHidden: () -> Unit,
    onOpenSearch: () -> Unit,
    onSetSort: (Int, Boolean) -> Unit,
    onSetViewMode: (ViewMode) -> Unit,
    onNewFolder: () -> Unit,
    onExtractArchive: () -> Unit = {},
    onEmptyTrash: () -> Unit = {},
    onAnalyzeHome: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    path: (@Composable () -> Unit)? = null,
) {
    val isDark = LocalPaperInkColors.current.isDark
    val menuTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.APPS, isDark), isDark)
    val searchTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.CODE, isDark), isDark)
    val folderTint = FileCategoryColors.iconStroke(FileCategoryColors.folderPalette(isDark), isDark)
    val analyzeTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.IMAGES, isDark), isDark)
    val archiveTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.ARCHIVES, isDark), isDark)
    val trashTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.VIDEO, isDark), isDark)
    val viewTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.AUDIO, isDark), isDark)
    val sortTint = FileCategoryColors.iconStroke(FileCategoryColors.paletteFor(FileCategory.DOCUMENTS, isDark), isDark)
    val closeTint = FileCategoryColors.closeStroke(isDark)

    FloatingBar(horizontalArrangement = Arrangement.SpaceBetween, path = path) {
        IconAction(label = "Menu", contentColor = menuTint, onClick = onOpenDrawer) {
            MenuIcon(tint = it, size = 20.dp)
        }
        IconAction(
            label = "Search",
            contentColor = searchTint,
            onClick = onOpenSearch,
        ) {
            SearchIcon(tint = it, size = 20.dp)
        }
        if (state.isHome) {
            IconAction(label = "Analyze", contentColor = analyzeTint, onClick = onAnalyzeHome) {
                AnalyzeIcon(tint = it, size = 20.dp)
            }
            ViewModeMenuButton(
                viewMode = state.viewMode,
                showHidden = state.showHidden,
                onToggleHidden = onToggleHidden,
                contentColor = viewTint,
                onSelect = onSetViewMode,
            )
            IconAction(label = "Settings", contentColor = sortTint, onClick = onOpenSettings) {
                SettingsIcon(tint = it, size = 20.dp)
            }
        } else {
            SortMenuButton(
                field = state.sortField,
                desc = state.sortDesc,
                contentColor = sortTint,
                onSelect = onSetSort,
            )
            ViewModeMenuButton(
                viewMode = state.viewMode,
                showHidden = state.showHidden,
                onToggleHidden = onToggleHidden,
                contentColor = viewTint,
                onSelect = onSetViewMode,
            )
            when {
                state.isTrash -> {
                    IconAction(
                        label = "Empty trash",
                        contentColor = trashTint,
                        onClick = onEmptyTrash,
                    ) {
                        DeleteIcon(tint = it, size = 20.dp)
                    }
                }
                state.isArchive -> {
                    IconAction(
                        label = "Extract archive",
                        contentColor = archiveTint,
                        onClick = onExtractArchive,
                    ) {
                        ArchiveIcon(tint = it, size = 20.dp)
                    }
                }
                state.isHomeCategory -> Unit
                else -> {
                    IconAction(
                        label = "New folder",
                        contentColor = folderTint,
                        onClick = onNewFolder,
                    ) {
                        NewFolderIcon(tint = it, size = 20.dp)
                    }
                }
            }
        }
        if (canCloseTab) {
            IconAction(label = "Close tab", contentColor = closeTint, onClick = onCloseTab) {
                CloseIcon(tint = it, size = 18.dp)
            }
        } else if (!state.isHome) {
            val homeTint = FileCategoryColors.iconStroke(FileCategoryColors.uiAccentPalette(isDark), isDark)
            IconAction(label = "Home", contentColor = homeTint, onClick = onGoHome) {
                HomeIcon(tint = it, size = 20.dp)
            }
        }
    }
}

/** Grounded search bar displayed in place of the bottom action bar when search is active. */
@Composable
fun SearchStrip(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    path: (@Composable () -> Unit)? = null,
) {
    val colors = LocalPaperInkColors.current
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    FloatingBar(horizontalArrangement = Arrangement.Start, path = path) {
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
                        .heightIn(min = barDp(40.dp, 32.dp))
                        .clip(PaperInkShapes.pill)
                        .background(colors.surfaceRaised)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SearchIcon(tint = colors.inkMuted, size = 16.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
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
        Spacer(modifier = Modifier.width(8.dp))
        IconAction(label = "Close search", contentColor = FileCategoryColors.closeStroke(colors.isDark), onClick = onClose) {
            CloseIcon(tint = it, size = 18.dp)
        }
    }
}
