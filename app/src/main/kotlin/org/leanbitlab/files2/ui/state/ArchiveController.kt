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
import org.leanbitlab.files2.data.model.ArchiveCompressionLevel
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.data.model.ArchiveListResult
import org.leanbitlab.files2.data.model.ArchiveProgress
import org.leanbitlab.files2.data.repo.ArchiveOperationException
import org.leanbitlab.files2.data.repo.ArchiveRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.OperationProgress
import java.io.File

enum class ArchiveDialogType { NONE, CREATE, EXTRACT, VIEWER }

data class ArchiveUiState(
    val dialogType: ArchiveDialogType = ArchiveDialogType.NONE,
    val createName: String = "",
    val createFormat: ArchiveFormat = ArchiveFormat.ZIP,
    val createLevel: ArchiveCompressionLevel = ArchiveCompressionLevel.DEFAULT,
    val createItems: List<String> = emptyList(),
    val createDestDir: String = "",
    val createPassword: String = "",
    val extractArchivePath: String = "",
    val extractDestDir: String = "",
    val extractPassword: String = "",
    val needsExtractPassword: Boolean = false,
    val extractPasswordError: String? = null,
    val viewerArchivePath: String = "",
    val viewerResult: ArchiveListResult? = null,
    val isViewerLoading: Boolean = false,
    val isOperating: Boolean = false,
    val operationTitle: String = "",
    val progress: ArchiveProgress = ArchiveProgress(0L, 0L, 0L, 0L, 0, 0, ""),
    val errorMessage: String? = null,
    /** Set while the user is asked what to do about an archive that already has the chosen name. */
    val existingDest: String? = null,
)

class ArchiveController(
    private val repository: ArchiveRepository,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _uiState = MutableStateFlow(ArchiveUiState())
    val uiState: StateFlow<ArchiveUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private var lastExtractOnCancelled: () -> Unit = {}
    private var lastExtractOnSuccess: () -> Unit = {}

    fun openCreate(items: List<String>, currentDir: String) {
        if (items.isEmpty()) return
        cancelActiveJob()
        val defaultBase = if (items.size == 1) File(items[0]).nameWithoutExtension.ifEmpty { "archive" } else "archive"
        _uiState.value = ArchiveUiState(
            dialogType = ArchiveDialogType.CREATE,
            createName = "$defaultBase.zip",
            createFormat = ArchiveFormat.ZIP,
            createLevel = ArchiveCompressionLevel.DEFAULT,
            createItems = items,
            createDestDir = currentDir,
        )
    }

    fun updateCreateName(name: String) { _uiState.update { it.copy(createName = name, errorMessage = null) } }
    fun updateCreatePassword(password: String) { _uiState.update { it.copy(createPassword = password, errorMessage = null) } }
    fun updateExtractPassword(password: String) { _uiState.update { it.copy(extractPassword = password, extractPasswordError = null) } }

    fun selectCreateFormat(format: ArchiveFormat) {
        _uiState.update { current ->
            // Only a known extension is cut, longest first: ".tar.gz" is one, the ".2" of "v1.2" is not.
            val oldExt = ArchiveFormat.entries.map { it.primaryExtension }.sortedByDescending { it.length }
                .firstOrNull { current.createName.endsWith(it, ignoreCase = true) }.orEmpty()
            val baseName = current.createName.dropLast(oldExt.length)
            val newExt = format.primaryExtension
            current.copy(
                createFormat = format,
                createName = if (baseName.isNotEmpty()) "$baseName$newExt" else "archive$newExt",
                createPassword = if (format == ArchiveFormat.ZIP) current.createPassword else "",
                errorMessage = null,
            )
        }
    }

    fun selectCreateLevel(level: ArchiveCompressionLevel) { _uiState.update { it.copy(createLevel = level) } }

    fun cancelReplace() { _uiState.update { it.copy(existingDest = null) } }

    /** Creates under the first free "name (n)" instead; the extension may be two parts, as in ".tar.gz". */
    fun createKeepingBoth(onSuccess: () -> Unit = {}) {
        val existing = _uiState.value.existingDest ?: return
        val ext = _uiState.value.createFormat.primaryExtension
        val base = existing.substringAfterLast('/').dropLast(ext.length)
        val dir = existing.substringBeforeLast('/')
        val name = generateSequence(1) { it + 1 }.map { "$base ($it)$ext" }.first { !TrashFileOps.present(File(dir, it)) }
        _uiState.update { it.copy(createName = name) }
        confirmCreate(onSuccess)
    }

    fun confirmCreate(onSuccess: () -> Unit = {}, replace: Boolean = false) {
        val state = _uiState.value
        if (state.createItems.isEmpty()) return
        val rawName = state.createName.trim()
        if (rawName.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Archive name cannot be empty") }
            return
        }
        val ext = state.createFormat.primaryExtension
        val finalName = if (rawName.lowercase().endsWith(ext)) rawName else "$rawName$ext"
        val destPath = if (state.createDestDir.endsWith('/')) "${state.createDestDir}$finalName" else "${state.createDestDir}/$finalName"
        if (!replace && TrashFileOps.present(File(destPath))) {
            _uiState.update { it.copy(existingDest = destPath, errorMessage = null) }
            return
        }

        cancelActiveJob()
        _uiState.update {
            it.copy(
                existingDest = null,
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
                    _uiState.update { s -> s.copy(progress = ArchiveProgress(cur, total, rate, eta, 2, proc, "")) }
                },
                password = state.createPassword.takeIf { it.isNotEmpty() },
            )
            if (!isActive) return@launch
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(dialogType = ArchiveDialogType.NONE, isOperating = false, createPassword = "") }
                    scope.launch { onSuccess() }
                },
                onFailure = { err -> _uiState.update { it.copy(isOperating = false, errorMessage = err.message ?: "Creation failed") } },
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
        val preservedViewer = if (_uiState.value.viewerArchivePath == archivePath) _uiState.value.viewerResult else null
        _uiState.update { current ->
            current.copy(
                dialogType = ArchiveDialogType.EXTRACT,
                extractArchivePath = archivePath,
                extractDestDir = finalDest,
                extractPassword = "",
                needsExtractPassword = false,
                extractPasswordError = null,
                errorMessage = null,
                viewerResult = preservedViewer,
            )
        }
        if (preservedViewer == null) {
            activeJob = scope.launch(ioDispatcher) {
                repository.listArchive(archivePath).onSuccess { listResult ->
                    _uiState.update { s -> if (s.extractArchivePath == archivePath) s.copy(viewerResult = listResult) else s }
                }
            }
        }
    }

    fun updateExtractDest(destDir: String) { _uiState.update { it.copy(extractDestDir = destDir, errorMessage = null) } }

    fun retryExtractWithPassword() = confirmExtract(lastExtractOnCancelled, lastExtractOnSuccess)

    fun confirmExtract(onCancelled: () -> Unit = {}, onSuccess: () -> Unit = {}) {
        lastExtractOnCancelled = onCancelled
        lastExtractOnSuccess = onSuccess
        val state = _uiState.value
        val archivePath = state.extractArchivePath
        val destDir = state.extractDestDir.trim()
        if (destDir.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Destination directory cannot be empty") }
            return
        }
        val knownTotal = state.viewerResult?.totalUncompressedBytes
        val pw = state.extractPassword.takeIf { it.isNotEmpty() }

        cancelActiveJob()
        _uiState.update {
            it.copy(
                isOperating = true,
                operationTitle = "EXTRACTING ARCHIVE",
                needsExtractPassword = false,
                extractPasswordError = null,
                errorMessage = null,
                progress = ArchiveProgress(0L, knownTotal ?: 0L, 0L, -1L, 2, 0, ""),
            )
        }
        activeJob = scope.launch(ioDispatcher) {
            val totalExpected = knownTotal ?: repository.listArchive(archivePath).getOrNull()?.totalUncompressedBytes ?: 0L
            val result = repository.extractArchive(
                archivePath = archivePath,
                destDirPath = destDir,
                onProgress = { cur, total, rate, eta, proc ->
                    val effectiveTotal = OperationProgress.total(total, totalExpected, cur)
                    _uiState.update { s -> s.copy(progress = ArchiveProgress(cur, effectiveTotal, rate, eta, 2, proc, "")) }
                },
                password = pw,
            )
            if (!isActive) {
                // Cancelled: the dialog state is already reset. Native has returned, so the listing can reload.
                scope.launch { onCancelled() }
                return@launch
            }
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(dialogType = ArchiveDialogType.NONE, isOperating = false, extractPassword = "") }
                    scope.launch { onSuccess() }
                },
                onFailure = { err ->
                    val needsPw = (err as? ArchiveOperationException)?.code == Errors.ERR_ACCES
                    _uiState.update {
                        if (needsPw) {
                            it.copy(
                                isOperating = false,
                                needsExtractPassword = true,
                                extractPasswordError = if (pw != null) "Incorrect password" else null,
                            )
                        } else {
                            it.copy(isOperating = false, errorMessage = err.message ?: "Extraction failed")
                        }
                    }
                },
            )
        }
    }

    fun openViewer(archivePath: String) {
        cancelActiveJob()
        _uiState.value = ArchiveUiState(dialogType = ArchiveDialogType.VIEWER, viewerArchivePath = archivePath, isViewerLoading = true)
        activeJob = scope.launch(ioDispatcher) {
            val result = repository.listArchive(archivePath)
            if (!isActive) return@launch
            result.fold(
                onSuccess = { listResult -> _uiState.update { it.copy(isViewerLoading = false, viewerResult = listResult) } },
                onFailure = { err -> _uiState.update { it.copy(isViewerLoading = false, errorMessage = err.message ?: "Failed to list archive") } },
            )
        }
    }

    fun openEntry(
        archivePath: String,
        entryPath: String,
        password: String?,
        onSuccess: (File) -> Unit,
        onNeedsPassword: () -> Unit,
        onError: (String) -> Unit,
    ) {
        scope.launch {
            repository.extractEntryToTemp(archivePath, entryPath, password)
                .onSuccess(onSuccess)
                .onFailure { err ->
                    val needsPw = (err as? ArchiveOperationException)?.code == Errors.ERR_ACCES
                    if (needsPw) onNeedsPassword() else onError(err.message ?: "Failed to open archive entry")
                }
        }
    }

    fun dismiss() {
        cancelActiveJob()
        _uiState.value = ArchiveUiState(dialogType = ArchiveDialogType.NONE)
    }

    fun cancelOperation() {
        cancelActiveJob()
        _uiState.update { it.copy(isOperating = false, dialogType = ArchiveDialogType.NONE, createPassword = "", extractPassword = "") }
    }

    private fun cancelActiveJob() {
        activeJob?.cancel()
        activeJob = null
    }
}
