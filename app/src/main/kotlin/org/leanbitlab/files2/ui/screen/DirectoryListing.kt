package org.leanbitlab.files2.ui.screen

import android.content.Context
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.data.model.AudioFormats
import org.leanbitlab.files2.data.model.HtmlFormats
import org.leanbitlab.files2.data.model.ImageFormats
import org.leanbitlab.files2.data.model.PdfFormats
import org.leanbitlab.files2.data.model.TextFormats
import org.leanbitlab.files2.data.model.VideoFormats
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.host.ExternalOpener
import org.leanbitlab.files2.ui.state.DecodedRow
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.EntryFlag
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.state.joinPath

/** Pinch scale past which one gesture steps the view mode once. */
private const val PINCH_OUT = 1.25f
private const val PINCH_IN = 0.8f

@Composable
fun DirectoryListing(
    model: DirScreenModel,
    state: DirUiState,
    snap: DirSnapshot,
    listState: LazyListState,
    gridState: LazyGridState,
) {
    val context = LocalContext.current
    val isGrid = state.viewMode == ViewMode.GRID
    // Carry the scroll anchor across the list/grid switch; list densities share listState already.
    var lastGrid by remember { mutableStateOf(isGrid) }
    LaunchedEffect(isGrid) {
        if (isGrid == lastGrid) return@LaunchedEffect
        lastGrid = isGrid
        if (isGrid) gridState.scrollToItem(listState.firstVisibleItemIndex)
        else listState.scrollToItem(gridState.firstVisibleItemIndex)
    }
    val onClick: (Int, DecodedRow) -> Unit = { row, item -> openRow(model, state, context, row, item) }
    val onLongClick: (DecodedRow) -> Unit = { item -> model.toggleSelect(item.id) }
    val dragState = LocalDualPaneDrag.current
    val activeDragState = if (!state.isVirtual && !state.rowsStale) dragState else null
    val curBytes = remember(state.currentPathDisplay) { state.currentPathDisplay.encodeToByteArray() }

    val gridMin = if (LocalConfiguration.current.screenWidthDp >= 840) 116.dp else 96.dp
    Box(modifier = Modifier.fillMaxSize().pinchToStep(model::stepViewMode)) {
        if (isGrid) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(gridMin),
                modifier = Modifier.fillMaxSize(),
                state = gridState,
                contentPadding = PaddingValues(4.dp),
            ) {
                items(count = snap.count, key = { row -> snap.id(row) }, contentType = { row -> kindOf(snap, row) }) { row ->
                    val item = model.rowFor(row, snap)
                    val itemPath = when {
                        state.isHomeCategory -> model.homeRepository.resolvePath(item.id).orEmpty()
                        state.currentPathDisplay.endsWith('/') -> "${state.currentPathDisplay}${item.name}"
                        else -> "${state.currentPathDisplay}/${item.name}"
                    }
                    val dragMod = Modifier.dualPaneDraggable(activeDragState, fromActivePane = true, key = item.id) {
                        resolveDragPayload(snap, curBytes, state.selectedIds, row, item)
                    }
                    DirectoryTile(
                        item = item,
                        isSelected = state.selectedIds.contains(item.id),
                        onClick = { onClick(row, item) },
                        onLongClick = { onLongClick(item) },
                        itemPath = itemPath,
                        modifier = dragMod,
                    )
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), state = listState) {
                items(count = snap.count, key = { row -> snap.id(row) }, contentType = { row -> kindOf(snap, row) }) { row ->
                    val item = model.rowFor(row, snap)
                    val dragMod = Modifier.dualPaneDraggable(activeDragState, fromActivePane = true, key = item.id) {
                        resolveDragPayload(snap, curBytes, state.selectedIds, row, item)
                    }
                    DirectoryRow(
                        item = item,
                        permRev = snap.permRev,
                        isSelected = state.selectedIds.contains(item.id),
                        onClick = { onClick(row, item) },
                        onLongClick = { onLongClick(item) },
                        mode = state.viewMode,
                        modifier = dragMod,
                    )
                }
            }
        }
    }
}

private fun resolveDragPayload(
    snap: DirSnapshot,
    curBytes: ByteArray,
    selectedIds: Set<Long>,
    row: Int,
    item: DecodedRow,
): Pair<List<Pair<String, ByteArray>>, List<Long>> {
    val rows = if (selectedIds.contains(item.id)) {
        (0 until snap.count).filter { selectedIds.contains(snap.id(it)) }
    } else {
        listOf(row)
    }
    val items = rows.map { r -> snap.displayName(r) to joinPath(curBytes, snap.rawNameBytes(r)) }
    val sizes = rows.map { snap.size(it) }
    return items to sizes
}

private fun kindOf(snap: DirSnapshot, row: Int): Int = if ((snap.entryFlags(row) and EntryFlag.IS_DIR) != 0) 0 else 1

private fun openRow(model: DirScreenModel, state: DirUiState, context: Context, row: Int, item: DecodedRow) {
    when {
        state.rowsStale -> Unit
        state.selectedIds.isNotEmpty() -> model.toggleSelect(item.id)
        item.isDir -> model.openDirectory(row)
        state.isArchive -> model.openArchiveEntry(item.name) { tempFile ->
            openResolvedFile(model, context, tempFile.absolutePath, tempFile.name, previewFile = tempFile)
        }
        state.isTrash -> model.toggleSelect(item.id)
        else -> {
            val cur = state.currentPathDisplay
            val path = if (state.isHomeCategory) {
                model.homeRepository.resolvePath(item.id) ?: return
            } else if (cur == "/") {
                "/${item.name}"
            } else {
                "$cur/${item.name}"
            }
            openResolvedFile(model, context, path, item.name)
        }
    }
}

private fun openResolvedFile(
    model: DirScreenModel,
    context: Context,
    path: String,
    fileName: String,
    previewFile: java.io.File? = null,
) {
    when {
        ArchiveFormat.fromPath(fileName) != null -> model.openArchiveTab(path)
        ImageFormats.isImageFilename(fileName) -> {
            previewFile?.let(model.dialogCoordinator::trackPreviewFile)
            model.dialogCoordinator.showImageViewerDialog(path)
        }
        VideoFormats.isVideoFilename(fileName) -> {
            previewFile?.let(model.dialogCoordinator::trackPreviewFile)
            model.dialogCoordinator.showVideoViewerDialog(path)
        }
        AudioFormats.isAudioFilename(fileName) -> {
            previewFile?.let(model.dialogCoordinator::trackPreviewFile)
            model.dialogCoordinator.showAudioPlayerDialog(path)
        }
        PdfFormats.isPdfFilename(fileName) -> {
            previewFile?.let(model.dialogCoordinator::trackPreviewFile)
            model.dialogCoordinator.showPdfViewerDialog(path)
        }
        HtmlFormats.isDocumentFilename(fileName) -> {
            previewFile?.let(model.dialogCoordinator::trackPreviewFile)
            model.dialogCoordinator.showHtmlViewerDialog(path)
        }
        TextFormats.isTextFilename(fileName) -> {
            previewFile?.let(model.dialogCoordinator::trackPreviewFile)
            model.dialogCoordinator.showTextViewerDialog(path)
        }
        else -> {
            if (!ExternalOpener.open(context, path)) {
                previewFile?.parentFile?.deleteRecursively()
                model.showTransientNotice("No app can open this file")
            }
        }
    }
}

/**
 * Two-finger pinch steps the view mode once per gesture: spreading moves toward GRID, pinching
 * toward DENSE. Multi-touch changes are consumed in the Initial pass so the list does not scroll
 * or click mid-pinch; single-finger input passes through untouched.
 */
private fun Modifier.pinchToStep(onStep: (denser: Boolean) -> Unit): Modifier = pointerInput(onStep) {
    awaitEachGesture {
        var zoom = 1f
        var fired = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                zoom *= event.calculateZoom()
                event.changes.forEach { it.consume() }
                if (!fired && (zoom > PINCH_OUT || zoom < PINCH_IN)) {
                    fired = true
                    onStep(zoom < 1f)
                }
            }
        } while (event.changes.any { it.pressed })
    }
}
