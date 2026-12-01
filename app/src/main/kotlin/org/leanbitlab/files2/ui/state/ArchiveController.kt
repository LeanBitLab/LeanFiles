package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.leanbitlab.files2.host.OperationProgress
import org.leanbitlab.files2.data.model.ArchiveCompressionLevel
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.data.model.ArchiveListResult
import org.leanbitlab.files2.data.model.ArchiveProgress
import org.leanbitlab.files2.data.repo.ArchiveRepository
import java.io.File

enum class ArchiveDialogType {
    NONE,
    CREATE,
    EXTRACT,
    VIEWER,
}

data class ArchiveUiState(
    val dialogType: ArchiveDialogType = ArchiveDialogType.NONE,
    val createName: String = "",
    val createFormat: ArchiveFormat = ArchiveFormat.ZIP,
    val createLevel: ArchiveCompressionLevel = ArchiveCompressionLevel.DEFAULT,
    val createItems: List<String> = emptyList(),
    val createDestDir: String = "",
    val extractArchivePath: String = "",
    val extractDestDir: String = "",
    val viewerArchivePath: String = "",
    val viewerResult: ArchiveListResult? = null,
    val isViewerLoading: Boolean = false,
    val isOperating: Boolean = false,
    val operationTitle: String = "",
    val progress: ArchiveProgress = ArchiveProgress(0L, 0L, 0L, 0L, 0, 0, ""),
    val errorMessage: String? = null,
)

class ArchiveController(
    private val repository: ArchiveRepository,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _uiState = MutableStateFlow(ArchiveUiState())
    val uiState: StateFlow<ArchiveUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    fun openCreate(items: List<String>, currentDir: String) {
        if (items.isEmpty()) return
        cancelActiveJob()
        val defaultBase = if (items.size == 1) {
            File(items[0]).nameWithoutExtension.ifEmpty { "archive" }
        } else {
            "archive"
        }
        val initialName = "$defaultBase.zip"

        _uiState.value = ArchiveUiState(
            dialogType = ArchiveDialogType.CREATE,
            createName = initialName,
            createFormat = ArchiveFormat.ZIP,
            createLevel = ArchiveCompressionLevel.DEFAULT,
            createItems = items,
            createDestDir = currentDir,
        )
    }

    fun updateCreateName(name: String) {
        _uiState.update { it.copy(createName = name, errorMessage = null) }
    }

    fun selectCreateFormat(format: ArchiveFormat) {
        _uiState.update { current ->
            val baseName = current.createName.substringBeforeLast('.')
            val newExt = format.primaryExtension
            val newName = if (baseName.isNotEmpty()) "$baseName$newExt" else "archive$newExt"
            current.copy(
                createFormat = format,
                createName = newName,
                errorMessage = null,
            )
        }
    }

    fun selectCreateLevel(level: ArchiveCompressionLevel) {
        _uiState.update { it.copy(createLevel = level) }
    }

    fun confirmCreate(onSuccess: () -> Unit = {}) {
        val state = _uiState.value
        if (state.createItems.isEmpty()) return
        val rawName = state.createName.trim()
        if (rawName.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Archive name cannot be empty") }
            return
        }

        val ext = state.createFormat.primaryExtension
        val finalName = if (rawName.lowercase().endsWith(ext)) rawName else "$rawName$ext"
        val destPath = if (state.createDestDir.endsWith('/')) {
            "${state.createDestDir}$finalName"
        } else {
            "${state.createDestDir}/$finalName"
        }

        cancelActiveJob()
        _uiState.update {
            it.copy(
                isOperating = true,
                operationTitle = "CREATING ARCHIVE",
                errorMessage = null,
                progress = ArchiveProgress(0L, 0L, 0L, -1L, 2, 0, ""),
            )
        }

        activeJob = scope.launch(ioDispatcher) {
            val result = repository.createArchive(
                format = state.createFormat,
                level = state.createLevel,
                destPath = destPath,
                itemPaths = state.createItems,
                onProgress = { cur, total, rate, eta, proc ->
                    _uiState.update { s ->
                        s.copy(
                            progress = ArchiveProgress(
                                transferredBytes = cur,
                                totalBytes = total,
                                holtRate = rate,
                                holtEta = eta,
                                status = 2,
                                processedEntries = proc,
                                currentEntry = "",
                            ),
                        )
                    }
                },
            )

            if (!isActive) return@launch

            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(dialogType = ArchiveDialogType.NONE, isOperating = false) }
                    onSuccess()
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isOperating = false, errorMessage = err.message ?: "Creation failed") }
                },
            )
        }
    }

    fun openExtract(
        archivePath: String,
        parentDir: String,
        isTaken: (String) -> Boolean = { TrashFileOps.present(File(it)) },
    ) {
        cancelActiveJob()
        val finalDest = ExtractTarget.folderFor(archivePath, parentDir, isTaken)

        val currentViewer = _uiState.value.viewerResult
        val preservedViewer = if (_uiState.value.viewerArchivePath == archivePath) currentViewer else null

        _uiState.update { current ->
            current.copy(
                dialogType = ArchiveDialogType.EXTRACT,
                extractArchivePath = archivePath,
                extractDestDir = finalDest,
                errorMessage = null,
                viewerResult = preservedViewer,
            )
        }

        if (preservedViewer == null) {
            activeJob = scope.launch(ioDispatcher) {
                val result = repository.listArchive(archivePath)
                result.onSuccess { listResult ->
                    _uiState.update { s ->
                        if (s.extractArchivePath == archivePath) {
                            s.copy(viewerResult = listResult)
                        } else s
                    }
                }
            }
        }
    }

    fun updateExtractDest(destDir: String) {
        _uiState.update { it.copy(extractDestDir = destDir, errorMessage = null) }
    }

    fun confirmExtract(onCancelled: () -> Unit = {}, onSuccess: () -> Unit = {}) {
        val state = _uiState.value
        val archivePath = state.extractArchivePath
        val destDir = state.extractDestDir.trim()
        if (destDir.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Destination directory cannot be empty") }
            return
        }

        val knownTotal = state.viewerResult?.totalUncompressedBytes

        cancelActiveJob()
        _uiState.update {
            it.copy(
                isOperating = true,
                operationTitle = "EXTRACTING ARCHIVE",
                errorMessage = null,
                progress = ArchiveProgress(0L, knownTotal ?: 0L, 0L, -1L, 2, 0, ""),
            )
        }

        activeJob = scope.launch(ioDispatcher) {
            val totalExpected = knownTotal
                ?: repository.listArchive(archivePath).getOrNull()?.totalUncompressedBytes ?: 0L
            val result = repository.extractArchive(
                archivePath = archivePath,
                destDirPath = destDir,
                onProgress = { cur, total, rate, eta, proc ->
                    val effectiveTotal = OperationProgress.total(total, totalExpected, cur)
                    _uiState.update { s ->
                        s.copy(
                            progress = ArchiveProgress(
                                transferredBytes = cur,
                                totalBytes = effectiveTotal,
                                holtRate = rate,
                                holtEta = eta,
                                status = 2,
                                processedEntries = proc,
                                currentEntry = "",
                            ),
                        )
                    }
                },
            )

            if (!isActive) {
                // Cancelled: the dialog state is already reset. Native has returned, so the listing can reload.
                onCancelled()
                return@launch
            }

            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(dialogType = ArchiveDialogType.NONE, isOperating = false) }
                    onSuccess()
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isOperating = false, errorMessage = err.message ?: "Extraction failed") }
                },
            )
        }
    }

    fun openViewer(archivePath: String) {
        cancelActiveJob()
        _uiState.value = ArchiveUiState(
            dialogType = ArchiveDialogType.VIEWER,
            viewerArchivePath = archivePath,
            isViewerLoading = true,
        )

        activeJob = scope.launch(ioDispatcher) {
            val result = repository.listArchive(archivePath)
            result.fold(
                onSuccess = { listResult ->
                    _uiState.update { it.copy(isViewerLoading = false, viewerResult = listResult) }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isViewerLoading = false, errorMessage = err.message ?: "Failed to list archive") }
                },
            )
        }
    }

    fun dismiss() {
        cancelActiveJob()
        _uiState.value = ArchiveUiState(dialogType = ArchiveDialogType.NONE)
    }

    fun cancelOperation() {
        cancelActiveJob()
        _uiState.update { it.copy(isOperating = false, dialogType = ArchiveDialogType.NONE) }
    }

    private fun cancelActiveJob() {
        activeJob?.cancel()
        activeJob = null
    }
}
