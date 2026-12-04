package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.flow.MutableStateFlow
import org.leanbitlab.files2.data.repo.RenamePlan
import org.leanbitlab.files2.data.model.ImageFileItem
import org.leanbitlab.files2.data.model.ImageFormats
import org.leanbitlab.files2.host.DirSnapshot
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
        videoPlayerController?.open(path, displayName)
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
        val name = snap.displayName(row)
        val cur = stateFlow.value.currentPathDisplay
        val path = if (cur == "/") "/$name" else "$cur/$name"
        propertiesController?.load(path)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.Properties)
    }

    fun showArchiveCreateDialog() {
        val snap = stateFlow.value.snapshot ?: return
        val cur = stateFlow.value.currentPathDisplay
        val paths = (0 until snap.count).filter { stateFlow.value.selectedIds.contains(snap.id(it)) }
            .map { if (cur == "/") "/${snap.displayName(it)}" else "$cur/${snap.displayName(it)}" }
        archiveController?.openCreate(paths, cur)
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
        val isContent = path.startsWith("content://")
        val state = stateFlow.value
        val cur = state.currentPathDisplay
        val isSaf = cur.startsWith("saf:")
        val snap = state.snapshot
        val parentDir = if (isContent) null else File(path).parentFile
        val items = if (isContent) {
            listOf(ImageFileItem(1L, displayName ?: path.substringAfterLast('/'), path, false))
        } else if (state.isHomeCategory && snap != null) {
            (0 until snap.count).mapNotNull { row ->
                val id = snap.id(row)
                val resolved = resolveVirtualPath(id) ?: return@mapNotNull null
                ImageFileItem(id, snap.displayName(row), resolved, false)
            }.ifEmpty {
                listOf(ImageFileItem(1L, displayName ?: File(path).name, path, false))
            }
        } else if (snap != null && !isSaf && parentDir != null && parentDir.absolutePath == File(cur).absolutePath) {
            (0 until snap.count).map { row ->
                val name = snap.displayName(row)
                val fullPath = if (cur == "/") "/$name" else "$cur/$name"
                ImageFileItem(snap.id(row), name, fullPath, false)
            }
        } else if (parentDir != null && parentDir.exists() && parentDir.isDirectory) {
            val files = parentDir.listFiles()?.filter { ImageFormats.isImageFilename(it.name) }?.sortedBy { it.name } ?: emptyList()
            files.mapIndexed { idx, f ->
                ImageFileItem(idx.toLong() + 1, f.name, f.absolutePath, false)
            }
        } else if (snap != null) {
            (0 until snap.count).map { row ->
                val name = snap.displayName(row)
                val fullPath = if (isSaf) "$cur/$name" else if (cur == "/") "/$name" else "$cur/$name"
                ImageFileItem(snap.id(row), name, fullPath, isSaf)
            }
        } else {
            listOf(ImageFileItem(1L, displayName ?: File(path).name, path, false))
        }

        android.util.Log.i("LFViewer", "showImageViewerDialog path=$path itemsCount=${items.size}")
        imageViewerController?.open(path, items)
        stateFlow.value = stateFlow.value.copy(activeDialog = ActiveDialog.ImageViewer(path))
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
        trashController.knownTrashDirs.forEach(trashController::reconcileWithDisk)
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
        ids.forEach { restoreTrashItem(it) }
    }

    fun purgeSelectedTrash() {
        val ids = stateFlow.value.selectedIds.toList()
        stateFlow.value = stateFlow.value.copy(selectedIds = emptySet())
        ids.forEach { purgeTrashItem(it) }
    }

    fun extractArchive(displayPath: String) {
        val prefix = if (displayPath.startsWith("zip:")) "zip:" else "archive:"
        val archiveFilePath = displayPath.removePrefix(prefix).substringBefore('!')
        stageExtract(archiveFilePath)
    }

    fun close() {
        propertiesController?.dismiss()
        archiveController?.dismiss()
        imageViewerController?.close()
        textViewerController.close()
        analyzerController.close()
        grepController.close()
        clearPreviewTempFile()
    }
}
