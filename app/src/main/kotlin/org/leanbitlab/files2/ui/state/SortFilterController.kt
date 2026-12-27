package org.leanbitlab.files2.ui.state

import android.content.SharedPreferences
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
    private var prefs: SharedPreferences? = null

    /** The order last chosen by the user, for folders without a saved one. */
    private var defaultField: Int = stateFlow.value.sortField
    private var defaultDesc: Boolean = stateFlow.value.sortDesc

    fun attachPrefs(p: SharedPreferences) {
        prefs = p
        defaultField = p.getInt(KEY_SORT_FIELD, defaultField)
        defaultDesc = p.getBoolean(KEY_SORT_DESC, defaultDesc)
        stateFlow.value = stateFlow.value.copy(sortField = defaultField, sortDesc = defaultDesc)
    }

    fun currentSortMode(): Int = stateFlow.value.let { sortMode(it.sortField, it.sortDesc, it.dirsFirst) }

    private fun sortMode(field: Int, desc: Boolean, dirsFirst: Boolean): Int =
        field or (if (desc) SortSpec.FLAG_DESC else 0) or (if (dirsFirst) SortSpec.FLAG_DIRS_FIRST else 0)

    /** Field and direction for [path]: its saved order, newest first for Recent, else the default. */
    fun orderFor(path: String): Pair<Int, Boolean> {
        val saved = dirPrefsStore.getPrefs(path)
        return when {
            saved != null -> saved.sortField to saved.sortDesc
            path == RECENT -> SortSpec.FIELD_MTIME to true
            else -> defaultField to defaultDesc
        }
    }

    /** Sort mode for a folder that is not the active one. */
    fun sortModeFor(path: String): Int {
        val (field, desc) = orderFor(path)
        return sortMode(field, desc, dirPrefsStore.getPrefs(path)?.dirsFirst ?: stateFlow.value.dirsFirst)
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
        // Recent has its own date order, so a choice made there stays there.
        if (cur.currentPathDisplay != RECENT) {
            defaultField = field
            defaultDesc = desc
            prefs?.edit()?.putInt(KEY_SORT_FIELD, field)?.putBoolean(KEY_SORT_DESC, desc)?.apply()
        }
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

    private companion object {
        const val RECENT = "home:cat/RECENT"
        const val KEY_SORT_FIELD = "default_sort_field"
        const val KEY_SORT_DESC = "default_sort_desc"
    }
}
