package org.leanbitlab.files2.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.ui.dialogs.DeleteConfirmDialog
import org.leanbitlab.files2.ui.dialogs.NewFolderDialog
import org.leanbitlab.files2.ui.dialogs.RenameDialog
import org.leanbitlab.files2.ui.icons.CheckIcon
import org.leanbitlab.files2.ui.icons.EyeIcon
import org.leanbitlab.files2.ui.icons.FileSheetIcon
import org.leanbitlab.files2.ui.icons.FolderIcon
import org.leanbitlab.files2.ui.icons.NewFolderIcon
import org.leanbitlab.files2.ui.icons.SearchIcon
import org.leanbitlab.files2.ui.icons.SortIcon
import org.leanbitlab.files2.ui.icons.UpIcon
import org.leanbitlab.files2.ui.icons.WarningIcon
import org.leanbitlab.files2.ui.state.ActiveDialog
import org.leanbitlab.files2.ui.state.DecodedRow
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.EntryFlag
import org.leanbitlab.files2.ui.state.PathCrumb
import org.leanbitlab.files2.ui.state.SortSpec
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun DirectoryScreen(model: DirScreenModel, onRequestStorageAccess: () -> Unit) {
    val state by model.state.collectAsState()
    val colors = LocalPaperInkColors.current
    val listState = rememberLazyListState()
    val isSelecting = state.selectedIds.isNotEmpty()

    BackHandler(enabled = isSelecting || state.isSearchActive || state.breadcrumbs.size > 1) {
        when {
            isSelecting -> model.clearSelection()
            state.isSearchActive -> model.closeSearch()
            else -> model.navigateUp()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .safeDrawingPadding(),
        ) {
            TopLocationHeader(state = state, onRequestStorageAccess = onRequestStorageAccess)

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val snap = state.snapshot
                when {
                    state.errorMessage != null -> ErrorPanel(message = state.errorMessage!!, onRetry = model::reload)
                    snap != null && snap.count > 0 -> {
                        val permRev = snap.permRev
                        LazyColumn(modifier = Modifier.fillMaxSize(), state = listState) {
                            items(
                                count = snap.count,
                                key = { row -> snap.id(row) },
                                contentType = { row -> if ((snap.entryFlags(row) and EntryFlag.IS_DIR) != 0) 0 else 1 },
                            ) { row ->
                                val item = model.rowFor(row, snap)
                                DirectoryRow(
                                    item = item,
                                    permRev = permRev,
                                    isSelected = state.selectedIds.contains(item.id),
                                    onClick = {
                                        if (isSelecting) model.toggleSelect(item.id) else if (item.isDir) model.openDirectory(row)
                                    },
                                    onLongClick = { model.toggleSelect(item.id) },
                                )
                            }
                        }
                    }
                    !state.isLoading -> EmptyPanel(showHidden = state.showHidden, onShowHidden = model::toggleHidden)
                    else -> Box(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                        BasicText("READING DIRECTORY", style = PaperInkType.label.copy(color = colors.inkMuted))
                    }
                }
            }

            when {
                isSelecting -> SelectionActionBar(
                    selectedCount = state.selectedIds.size,
                    onClearSelection = model::clearSelection,
                    onSelectAll = model::selectAll,
                    onRename = model::showRenameDialog,
                    onCopy = model::copySelected,
                    onMove = model::cutSelected,
                    onDelete = model::showDeleteDialog,
                )
                state.isSearchActive -> SearchActionBar(
                    query = state.searchQuery,
                    onQueryChange = model::updateSearchQuery,
                    onClose = model::closeSearch,
                )
                state.clipboard != null -> ClipboardActionBar(
                    itemCount = state.clipboard!!.items.size,
                    isCut = state.clipboard!!.isCut,
                    onPaste = model::pasteClipboard,
                    onCancel = model::cancelClipboard,
                )
                else -> BottomActionBar(
                    state = state,
                    onNavigateUp = { model.navigateUp() },
                    onSelectCrumb = model::navigateToCrumb,
                    onToggleHidden = model::toggleHidden,
                    onCycleSort = model::cycleSort,
                    onNewFolder = model::showNewFolderDialog,
                    onOpenSearch = model::openSearch,
                )
            }
        }

        when (val diag = state.activeDialog) {
            is ActiveDialog.NewFolder -> NewFolderDialog(onDismiss = model::dismissDialog, onConfirm = model::createDirectory)
            is ActiveDialog.Rename -> RenameDialog(initialName = diag.currentName, onDismiss = model::dismissDialog, onConfirm = model::renameEntry)
            is ActiveDialog.Delete -> DeleteConfirmDialog(count = diag.count, onDismiss = model::dismissDialog, onConfirm = model::deleteSelected)
            null -> {}
        }
    }
}

@Composable
private fun TopLocationHeader(state: DirUiState, onRequestStorageAccess: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val modeLabel = when (state.storageMode) {
        StorageMode.ALL_FILES -> "ALL FILES"
        StorageMode.SAF_TREE -> "SAF TREE"
        StorageMode.APP_SCOPED -> "APP SCOPED"
    }
    Column(modifier = Modifier.fillMaxWidth().background(colors.bg).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val titleText = if (state.isSearchActive) "SEARCH" else (state.breadcrumbs.lastOrNull()?.label ?: "LEANFILES2")
            BasicText(titleText, style = PaperInkType.title.copy(color = colors.ink), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(modifier = Modifier.width(12.dp))
            BasicText(modeLabel, style = PaperInkType.label.copy(color = colors.inkMuted), modifier = Modifier.border(1.dp, colors.hairline, PaperInkShapes.chip).padding(horizontal = 6.dp, vertical = 3.dp))
        }
        Spacer(modifier = Modifier.height(4.dp))
        BasicText("${state.snapshot?.count ?: 0} ITEMS · ${state.currentPathDisplay}", style = PaperInkType.meta.copy(color = colors.inkMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!state.hasAllFilesAccess) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth().background(colors.surface, PaperInkShapes.dialog).border(1.dp, colors.hairline, PaperInkShapes.dialog).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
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
private fun InkButton(label: String, filled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (filled) Modifier.background(colors.inverseBg, PaperInkShapes.button) else Modifier.border(1.dp, colors.hairline, PaperInkShapes.button)
    Box(modifier = Modifier.heightIn(min = 48.dp).then(mod).clickable(onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        BasicText(label, style = PaperInkType.label.copy(color = if (filled) colors.inverseInk else colors.ink))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DirectoryRow(item: DecodedRow, permRev: Long, isSelected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val rowBg = if (isSelected) colors.inverseBg else colors.bg
    val textTint = if (isSelected) colors.inverseInk else colors.ink
    val metaTint = if (isSelected) colors.inverseInk.copy(alpha = 0.7f) else colors.inkMuted
    Column(modifier = Modifier.fillMaxWidth().background(rowBg)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 16.dp, vertical = 8.dp).alpha(if (item.isHidden && !isSelected) 0.65f else 1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSelected) CheckIcon(tint = textTint, size = 22.dp)
            else if (item.isDir) FolderIcon(tint = textTint, size = 24.dp)
            else FileSheetIcon(tint = metaTint, extTag = item.extTag, size = 24.dp)
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                BasicText(item.name, style = (if (item.isDir) PaperInkType.bodyStrong else PaperInkType.body).copy(color = textTint), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(item.meta, style = PaperInkType.meta.copy(color = metaTint), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (item.isSymlink) {
                Spacer(modifier = Modifier.width(8.dp))
                BasicText("LINK", style = PaperInkType.label.copy(color = metaTint), modifier = Modifier.border(1.dp, if (isSelected) colors.inverseInk else colors.hairline, PaperInkShapes.chip).padding(horizontal = 5.dp, vertical = 2.dp))
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(if (isSelected) colors.hairline.copy(alpha = 0.2f) else colors.hairline))
    }
}

@Composable
private fun ErrorPanel(message: String, onRetry: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopStart) {
        Column(modifier = Modifier.fillMaxWidth().border(1.dp, colors.ink, PaperInkShapes.dialog).background(colors.surface, PaperInkShapes.dialog).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WarningIcon(tint = colors.ink, size = 20.dp)
                Spacer(modifier = Modifier.width(8.dp))
                BasicText("DIRECTORY READ FAILED", style = PaperInkType.label.copy(color = colors.ink))
            }
            Spacer(modifier = Modifier.height(6.dp))
            BasicText(message, style = PaperInkType.meta.copy(color = colors.inkMuted))
            Spacer(modifier = Modifier.height(10.dp))
            InkButton(label = "RETRY", filled = true, onClick = onRetry)
        }
    }
}

@Composable
private fun EmptyPanel(showHidden: Boolean, onShowHidden: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        BasicText("EMPTY DIRECTORY", style = PaperInkType.label.copy(color = colors.inkMuted))
        if (!showHidden) {
            Spacer(modifier = Modifier.height(10.dp))
            InkButton(label = "SHOW HIDDEN FILES", filled = false, onClick = onShowHidden)
        }
    }
}

@Composable
private fun BottomActionBar(state: DirUiState, onNavigateUp: () -> Unit, onSelectCrumb: (PathCrumb) -> Unit, onToggleHidden: () -> Unit, onCycleSort: () -> Unit, onNewFolder: () -> Unit, onOpenSearch: () -> Unit) {
    val colors = LocalPaperInkColors.current
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
    Row(modifier = Modifier.fillMaxWidth().background(colors.surface).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (state.breadcrumbs.size > 1) {
            Box(modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onNavigateUp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                UpIcon(tint = colors.ink, size = 20.dp)
            }
        }
        LazyRow(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(state.breadcrumbs) { idx, crumb ->
                if (idx > 0) BasicText("/", style = PaperInkType.meta.copy(color = colors.inkFaint), modifier = Modifier.padding(horizontal = 2.dp))
                val isLast = idx == state.breadcrumbs.lastIndex
                Box(modifier = Modifier.heightIn(min = 48.dp).clickable { onSelectCrumb(crumb) }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                    BasicText(crumb.label.uppercase(), style = PaperInkType.label.copy(color = if (isLast) colors.ink else colors.inkMuted))
                }
            }
        }
        Box(modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onOpenSearch).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            SearchIcon(tint = colors.ink, size = 18.dp)
        }
        Box(modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onNewFolder).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            NewFolderIcon(tint = colors.ink, size = 18.dp)
        }
        Row(modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onToggleHidden).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            EyeIcon(tint = if (state.showHidden) colors.ink else colors.inkMuted, visible = state.showHidden, size = 18.dp)
        }
        Row(modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onCycleSort).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SortIcon(tint = colors.ink, size = 18.dp)
            Spacer(modifier = Modifier.width(4.dp))
            BasicText(SortSpec.labelFor(state.sortField, state.sortDesc), style = PaperInkType.label.copy(color = colors.ink))
        }
    }
}
