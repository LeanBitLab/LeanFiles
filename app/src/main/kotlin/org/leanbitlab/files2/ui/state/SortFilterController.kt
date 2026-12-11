package org.leanbitlab.files2.ui.state

import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.host.FileBridge

class SortFilterController(
    private val bridge: FileBridge,
    metaRepo: MetadataRepository?,
    private val scope: CoroutineScope,
    private val stateFlow: MutableStateFlow<DirUiState>,
    private val rowCache: LruCache<Long, DecodedRow>,
    private val reloadPath: () -> Unit,
) {
    val dirPrefsStore = DirPrefsStore(metaRepo)

    fun currentSortMode(): Int {
        val s = stateFlow.value
        return s.sortField or
            (if (s.sortDesc) SortSpec.FLAG_DESC else 0) or
            (if (s.dirsFirst) SortSpec.FLAG_DIRS_FIRST else 0)
    }

    fun currentFilterFlags(): Int = if (stateFlow.value.showHidden) 0 else 1

    fun toggleHidden() {
        val cur = stateFlow.value
        val nextShow = !cur.showHidden
        stateFlow.value = cur.copy(showHidden = nextShow)
        persistCurrentPrefs()
        val snap = cur.snapshot
        if (snap != null && !nextShow && !cur.isVirtual) applyInPlaceSort(snap) else reloadPath()
    }

    fun toggleDirsFirst() {
        val cur = stateFlow.value
        val next = !cur.dirsFirst
        stateFlow.value = cur.copy(dirsFirst = next)
        persistCurrentPrefs()
        val snap = cur.snapshot
        if (snap != null && !cur.isVirtual) applyInPlaceSort(snap) else reloadPath()
    }

    fun cycleSort() {
        val cur = stateFlow.value
        val (nextField, nextDesc) = when {
            !cur.sortDesc -> cur.sortField to true
            cur.sortField == SortSpec.FIELD_NAME -> SortSpec.FIELD_SIZE to false
            cur.sortField == SortSpec.FIELD_SIZE -> SortSpec.FIELD_MTIME to false
            cur.sortField == SortSpec.FIELD_MTIME -> SortSpec.FIELD_EXT to false
            else -> SortSpec.FIELD_NAME to false
        }
        setSort(nextField, nextDesc)
    }

    fun setSort(field: Int, desc: Boolean) {
        val cur = stateFlow.value
        if (cur.sortField == field && cur.sortDesc == desc) return
        stateFlow.value = cur.copy(sortField = field, sortDesc = desc)
        persistCurrentPrefs()
        val snap = cur.snapshot
        if (snap != null && !cur.isVirtual) applyInPlaceSort(snap) else reloadPath()
    }

    fun persistCurrentPrefs() {
        val s = stateFlow.value
        dirPrefsStore.savePrefs(s.currentPathDisplay, s.sortField, s.sortDesc, s.dirsFirst, s.showHidden)
    }

    fun applyInPlaceSort(snap: DirSnapshot) {
        val sortMode = currentSortMode()
        val filterFlags = currentFilterFlags()
        val path = stateFlow.value.currentPathDisplay
        scope.launch {
            val (status, updated) = bridge.sortDir(snap, sortMode, filterFlags)
            // The user may have moved on, or picked another order, while this one was running.
            if (stateFlow.value.currentPathDisplay != path || currentSortMode() != sortMode) return@launch
            if (status == Errors.OK) {
                rowCache.evictAll()
                stateFlow.value = stateFlow.value.copy(snapshot = updated, errorCode = null, errorMessage = null)
            } else {
                reloadPath()
            }
        }
    }
}
