package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.FileBridge

class SearchController(
    private val bridge: FileBridge,
    private val scope: CoroutineScope,
    private val stateFlow: MutableStateFlow<DirUiState>,
    private val onReloadCurrentPath: () -> Unit,
    private val onClearRowCache: () -> Unit,
) {
    private var searchJob: Job? = null

    fun openSearch() {
        stateFlow.value = stateFlow.value.copy(isSearchActive = true, searchQuery = "")
    }

    fun closeSearch() {
        searchJob?.cancel()
        stateFlow.value = stateFlow.value.copy(isSearchActive = false, searchQuery = "")
        onReloadCurrentPath()
    }

    fun updateSearchQuery(currentPathBytes: ByteArray, query: String) {
        stateFlow.value = stateFlow.value.copy(searchQuery = query)
        searchJob?.cancel()
        if (query.isBlank()) {
            onReloadCurrentPath()
            return
        }
        searchJob = scope.launch {
            val (status, snap) = bridge.search(currentPathBytes, query)
            if (status == Errors.OK && snap != null && stateFlow.value.isSearchActive) {
                onClearRowCache()
                stateFlow.value = stateFlow.value.copy(
                    snapshot = snap,
                    isLoading = false,
                    errorCode = null,
                    errorMessage = null,
                )
            }
        }
    }
}
