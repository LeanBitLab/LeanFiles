package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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

    /** The folder changed: its listing is loaded by the caller, so nothing is reloaded here. */
    fun endSearch() {
        searchJob?.cancel()
        stateFlow.value = stateFlow.value.copy(isSearchActive = false, searchQuery = "")
    }

    /** [onFailed] runs when there are no results to show, for a caller that needs the listing refreshed anyway. */
    fun updateSearchQuery(currentPathBytes: ByteArray, query: String, onFailed: () -> Unit = {}) {
        stateFlow.value = stateFlow.value.copy(searchQuery = query)
        searchJob?.cancel()
        if (query.isBlank()) {
            onReloadCurrentPath()
            return
        }
        searchJob = scope.launch {
            delay(200) // Searches run one after another, so one per typed letter would pile up.
            val (status, snap) = bridge.search(currentPathBytes, query)
            // The native call does not stop on cancel, so its late result is dropped here.
            if (!isActive || stateFlow.value.currentPathDisplay != currentPathBytes.decodeToString()) return@launch
            if (status == Errors.OK && snap != null && stateFlow.value.isSearchActive) {
                onClearRowCache()
                stateFlow.value = stateFlow.value.withListing(snap)
            } else {
                onFailed()
            }
        }
    }
}
