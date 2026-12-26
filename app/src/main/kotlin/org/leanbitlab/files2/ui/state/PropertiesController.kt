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
import org.leanbitlab.files2.data.model.DirectoryStats
import org.leanbitlab.files2.data.model.ExifSummary
import org.leanbitlab.files2.data.model.FileProperties
import org.leanbitlab.files2.data.repo.PropertiesRepository

data class PropertiesUiState(
    val isLoading: Boolean = false,
    val properties: FileProperties? = null,
    val hash: String? = null,
    val isHashLoading: Boolean = false,
    val dirStats: DirectoryStats? = null,
    val isDirStatsLoading: Boolean = false,
    val exif: ExifSummary? = null,
    val errorMessage: String? = null,
)

class PropertiesController(
    private val repository: PropertiesRepository,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _uiState = MutableStateFlow(PropertiesUiState())
    val uiState: StateFlow<PropertiesUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private var hashJob: Job? = null
    private var dirStatsJob: Job? = null

    fun load(path: String) {
        cancelAll()
        _uiState.value = PropertiesUiState(isLoading = true)

        activeJob = scope.launch(ioDispatcher) {
            val result = repository.getProperties(path)
            result.fold(
                onSuccess = { props ->
                    val exifSummary = if (props.hasExif) repository.getExif(path) else null
                    // A cancelled load can still return, and the dialog may show another file by then.
                    if (!isActive) return@launch
                    _uiState.update {
                        if (!isActive) it else it.copy(
                            isLoading = false,
                            properties = props,
                            exif = exifSummary,
                        )
                    }

                    if (!props.isDir && !props.isSaf) {
                        loadHash(props.path, props.mtimeSec, props.sizeBytes)
                    } else if (props.isDir && !props.isSaf) {
                        loadDirStats(props.path)
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        if (!isActive) it else it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Failed to read properties",
                        )
                    }
                },
            )
        }
    }

    private fun loadHash(path: String, mtimeSec: Long, sizeBytes: Long) {
        hashJob?.cancel()
        _uiState.update { it.copy(isHashLoading = true) }
        hashJob = scope.launch(ioDispatcher) {
            val res = repository.getHash(path, mtimeSec, sizeBytes)
            _uiState.update {
                if (!isActive) it else it.copy(
                    isHashLoading = false,
                    hash = res.getOrNull(),
                )
            }
        }
    }

    private fun loadDirStats(path: String) {
        dirStatsJob?.cancel()
        _uiState.update { it.copy(isDirStatsLoading = true) }
        dirStatsJob = scope.launch(ioDispatcher) {
            val res = repository.getDirStats(path)
            _uiState.update {
                if (!isActive) it else it.copy(
                    isDirStatsLoading = false,
                    dirStats = res.getOrNull(),
                )
            }
        }
    }

    fun cancelAll() {
        activeJob?.cancel()
        hashJob?.cancel()
        dirStatsJob?.cancel()
        activeJob = null
        hashJob = null
        dirStatsJob = null
    }

    fun dismiss() {
        cancelAll()
        _uiState.value = PropertiesUiState()
    }
}
