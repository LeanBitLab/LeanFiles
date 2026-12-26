package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.flow.MutableStateFlow
import org.leanbitlab.files2.data.repo.RenamePlan
import org.leanbitlab.files2.data.model.ImageFileItem
import org.leanbitlab.files2.data.model.ImageFormats
import org.leanbitlab.files2.data.model.VideoFormats
import org.leanbitlab.files2.data.model.VideoPlaylistItem
import java.io.File

class DialogCoordinator(
    private val stateFlow: MutableStateFlow<DirUiState>,
    val fileMutationsController: FileMutationsController,
    val trashController: TrashController,
    val propertiesController: PropertiesController?,
    val archiveController: ArchiveController?,
    val imageViewerController: ImageViewerController?,
    val videoPlayerController: VideoPlayerController? = null,
    val audioPlayerController: AudioPlayerController? = null,
    val pdfViewerController: PdfViewerController? = null,
    val textViewerController: TextViewerController,
    val htmlViewerController: HtmlViewerController? = null,
    val analyzerController: AnalyzerController,
    val grepController: GrepController,
    private val reloadCallback: () -> Unit,
    private val childPathBytes: (ByteArray) -> ByteArray,
    private val onNotice: (String) -> Unit = {},
    private val onShowFolder: (String) -> Unit = {},
    private val resolveVirtualPath: (Long) -> String? = { null },
) {
    private var previewTempFile: File? = null

    /** Registers a temporary extracted archive entry so dismissing the active viewer deletes it. */
    fun trackPreviewFile(file: File) {
        if (previewTempFile != file) previewTempFile?.parentFile?.deleteRecursively()
        previewTempFile = file
    }

    private fun clearPreviewTempFile() {
        previewTempFile?.parentFile?.deleteRecursively()
        previewTempFile = null
    }

    fun showNewFolderDialog() = fileMutationsController.showNewFolderDialog()
    fun showRenameDialog() = fileMutationsController.showRenameDialog()
    fun showDeleteDialog() = fileMutationsController.showDeleteDialog()

    fun dismissDialog() {
        propertiesController?.dismiss()
        archiveController?.dismiss()
        imageViewerController?.close()
        videoPlayerController?.release()
        audioPlayerController?.release()
        pdfViewerController?.close()
        textViewerController.close()
        htmlViewerController?.close()
        analyzerController.close()
        grepController.close()
        fileMutationsController.dismissDialog()
        clearPreviewTempFile()
    }

    fun showVideoViewerDialog(path: String, displayName: String? = null) {
        val playlist = collectSiblingMedia(path, displayName?.ifBlank { null }, VideoFormats::isVideoFilename, filterSnapRows = true)
            .map { VideoPlaylistItem(it.path, it.name) }
        videoPlayerController?.open(path, displayName, playlist)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.VideoViewer(path))
    }

    fun showAudioPlayerDialog(path: String, displayName: String? = null) {
        audioPlayerController?.open(path, displayName)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.AudioPlayer(path))
    }

    fun showPdfViewerDialog(path: String, displayName: String? = null) {
        pdfViewerController?.open(path, displayName)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.PdfViewer(path))
    }

    /** Closing a viewer opened from a grep hit returns to the grep results. */
    fun dismissTextViewer() {
        if (grepController.state.value.hits.isEmpty()) return dismissDialog()
        textViewerController.close()
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.Grep)
    }

    fun showPropertiesDialog() {
        val selectedId = stateFlow.value.selectedIds.firstOrNull() ?: return
        val snap = stateFlow.value.snapshot ?: return
        val row = (0 until snap.count).firstOrNull { snap.id(it) == selectedId } ?: return
        propertiesController?.load(stateFlow.value.rowPath(snap, row, resolveVirtualPath) ?: return)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.Properties)
    }

    fun showArchiveCreateDialog() {
        val snap = stateFlow.value.snapshot ?: return
        val cur = stateFlow.value.currentPathDisplay
        val paths = (0 until snap.count).filter { stateFlow.value.selectedIds.contains(snap.id(it)) }
            .mapNotNull { stateFlow.value.rowPath(snap, it, resolveVirtualPath) }
        if (paths.isEmpty()) return
        // A category is not a folder: the archive goes next to the first file.
        archiveController?.openCreate(paths, if (stateFlow.value.isHomeCategory) paths.first().substringBeforeLast('/') else cur)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.ArchiveCreate)
    }

    /** Stages [archivePath] and shows its folder; the user then browses to a destination. */
    fun stageExtract(archivePath: String) {
        dismissDialog()
        onShowFolder(archivePath)
        stateFlow.value = stateFlow.value.copy(pendingExtract = archivePath, clipboard = null, selectedIds = emptySet())
    }

    fun cancelExtract() {
        stateFlow.value = stateFlow.value.copy(pendingExtract = null)
    }

    fun extractHere() {
        val state = stateFlow.value
        val archive = state.pendingExtract ?: return
        val controller = archiveController ?: return
        if (!state.canExtractHere) return
        // Listed names cover SAF folders, where the disk check cannot see anything.
        val listed = state.snapshot?.let { snap -> (0 until snap.count).map(snap::displayName).toSet() }.orEmpty()
        controller.openExtract(archive, state.currentPathDisplay) {
            it.substringAfterLast('/') in listed || TrashFileOps.present(File(it))
        }
        val folderName = File(controller.uiState.value.extractDestDir).name
        stateFlow.value = state.copy(pendingExtract = null, activeDialog = ActiveDialog.ArchiveExtract)
        controller.confirmExtract(onCancelled = reloadCallback, onSuccess = {
            onNotice("Extracted archive to $folderName")
            dismissDialog()
            reloadCallback()
        })
    }

    fun showArchiveViewerDialog(archivePath: String) {
        archiveController?.openViewer(archivePath)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.ArchiveViewer)
    }

    fun showImageViewerDialog(path: String, displayName: String? = null) {
        val items = collectSiblingMedia(path, displayName, ImageFormats::isImageFilename, filterSnapRows = false)
        android.util.Log.i("LFViewer", "showImageViewerDialog path=$path itemsCount=${items.size}")
        imageViewerController?.open(path, items)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.ImageViewer(path))
    }

    /** The media to page through from [path]. Always holds [path] itself, or the viewer would show another file. */
    private fun collectSiblingMedia(
        path: String,
        displayName: String?,
        acceptName: (String) -> Boolean,
        filterSnapRows: Boolean,
    ): List<ImageFileItem> {
        val state = stateFlow.value
        val cur = state.currentPathDisplay
        val isSaf = cur.startsWith("saf:")
        val snap = state.snapshot
        val parentDir = if (path.startsWith("content://")) null else File(path).parentFile
        val single = listOf(ImageFileItem(1L, displayName ?: path.substringAfterLast('/'), path, path.startsWith("saf:")))
        fun mapSnap(resolve: (Long, String) -> Pair<String, Boolean>?): List<ImageFileItem> {
            val s = snap ?: return emptyList()
            return (0 until s.count).mapNotNull { row ->
                val name = s.displayName(row)
                if (filterSnapRows && !acceptName(name)) return@mapNotNull null
                val (fullPath, rowSaf) = resolve(s.id(row), name) ?: return@mapNotNull null
                ImageFileItem(s.id(row), name, fullPath, rowSaf)
            }
        }
        val category = if (state.isHomeCategory) mapSnap { id, _ -> resolveVirtualPath(id)?.to(false) } else emptyList()
        val siblings = when {
            category.any { it.path == path } -> category
            snap != null && !isSaf && parentDir != null && parentDir.absolutePath == File(cur).absolutePath ->
                mapSnap { _, name -> (if (cur == "/") "/$name" else "$cur/$name") to false }
            parentDir != null && parentDir.exists() && parentDir.isDirectory ->
                parentDir.listFiles()
                    ?.filter { !it.isDirectory && acceptName(it.name) }
                    ?.sortedBy { it.name.lowercase() }
                    ?.mapIndexed { idx, f -> ImageFileItem(idx.toLong() + 1, f.name, f.absolutePath, false) }
                    ?: emptyList()
            snap != null -> mapSnap { _, name ->
                (if (isSaf) "$cur/$name" else if (cur == "/") "/$name" else "$cur/$name") to isSaf
            }
            else -> single
        }
        return if (siblings.any { it.path == path }) siblings else single
    }

    fun showTextViewerDialog(path: String, displayName: String? = null) {
        textViewerController.open(path, displayName = displayName)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.TextViewer(path))
    }

    fun showHtmlViewerDialog(path: String, displayName: String? = null) {
        htmlViewerController?.open(path, displayName)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.HtmlViewer(path))
    }

    fun showAnalyzer(path: String) {
        analyzerController.start(path)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.Analyzer)
    }

    fun showGrep(path: String) {
        grepController.start(path)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.Grep)
    }

    fun openGrepHit(path: String, offset: Long, line: Int) {
        textViewerController.open(path, offset, line)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.TextViewer(path))
    }

    fun createDirectory(name: String) = fileMutationsController.createDirectory(childPathBytes, name)
    fun renameEntry(newName: String) = fileMutationsController.renameEntry(childPathBytes, newName)
    fun batchRename(plan: RenamePlan) = fileMutationsController.batchRename(childPathBytes, plan)
    fun deleteSelected() = fileMutationsController.deleteSelected(childPathBytes)

    fun confirmCrossVolumeDelete() = fileMutationsController.confirmCrossVolumeDelete()
    fun cancelCrossVolumeDelete() = fileMutationsController.cancelCrossVolumeDelete()

    init {
        trashController.onRestoreFailed = {
            onNotice("RESTORE FAILED")
            reloadCallback()
        }
    }

    fun resolveCurrentTrashDir(): File? = fileMutationsController.resolveCurrentTrashDir(stateFlow.value.currentPathDisplay)

    fun openTrashInspector() {
        trashController.allTrashDirs.forEach(trashController::reconcileWithDisk)
        trashController.loadTrashProjection()
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.TrashInspector)
    }

    fun showConflictDialog(conflictPath: String, resolver: (ConflictResolution) -> Unit) {
        stateFlow.value = stateFlow.value.copy(
            activeDialog = ActiveDialog.Conflict(
                conflictPath,
                { dismissDialog(); resolver(ConflictResolution.REPLACE) },
                { dismissDialog(); resolver(ConflictResolution.KEEP_BOTH) },
                { dismissDialog(); resolver(ConflictResolution.CANCEL) },
            )
        )
    }

    fun openTransferQueue() {
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.TransferQueue)
    }

    fun showSettingsDialog() {
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.Settings)
    }

    fun restoreTrashItem(id: Long) = resolveCurrentTrashDir()?.let {
        trashController.restoreItem(id = id, trashDir = it, onConflict = ::showConflictDialog, onRestored = reloadCallback)
    }

    fun undoLastTrash() = resolveCurrentTrashDir()?.let {
        trashController.undoLastTrash(trashDir = it, onConflict = ::showConflictDialog, onRestored = reloadCallback)
    }

    fun purgeTrashItem(id: Long) = resolveCurrentTrashDir()?.let { trashController.purgeItem(id, it, onPurged = reloadCallback) }
    fun emptyTrash() = resolveCurrentTrashDir()?.let { trashController.emptyTrash(it, onEmptied = reloadCallback) }

    fun restoreSelectedTrash() {
        val ids = stateFlow.value.selectedIds.toList()
        stateFlow.value = stateFlow.value.copy(selectedIds = emptySet())
        resolveCurrentTrashDir()?.let { trashController.restoreItems(ids, it, ::showConflictDialog, reloadCallback) }
    }

    fun purgeSelectedTrash() {
        val ids = stateFlow.value.selectedIds.toList()
        confirmDelete(ids.size) {
            stateFlow.value = stateFlow.value.copy(selectedIds = emptySet())
            ids.forEach { purgeTrashItem(it) }
        }
    }

    fun confirmPurgeTrashItem(id: Long) = confirmDelete(1) { purgeTrashItem(id) }

    fun confirmEmptyTrash() =
        confirmDelete(maxOf(trashController.trashItems.value.size, stateFlow.value.snapshot?.count ?: 0)) { emptyTrash() }

    /** Purging cannot be undone, so it goes through the same prompt as a permanent delete. */
    private fun confirmDelete(count: Int, action: () -> Unit) {
        if (count <= 0) return
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.Delete(count) { dismissDialog(); action() })
    }

    fun extractArchive(displayPath: String) {
        val prefix = if (displayPath.startsWith("zip:")) "zip:" else "archive:"
        val archiveFilePath = displayPath.removePrefix(prefix).substringBefore('!')
        stageExtract(archiveFilePath)
    }

    fun close() = dismissDialog()
}
