package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.leanbitlab.files2.data.model.JobOpType
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.host.FileBridge

/** Joins a parent path and a raw child name with exactly one '/'. */
fun joinPath(parent: ByteArray, childRaw: ByteArray): ByteArray {
    val slash = '/'.code.toByte()
    return if (parent.isNotEmpty() && parent.last() == slash) parent + childRaw else parent + slash + childRaw
}

/** Passive pane: plain class so every update is a distinct StateFlow value. */
class PaneState(
    val pathBytes: ByteArray = ByteArray(0),
    val crumbs: List<PathCrumb> = emptyList(),
    val snapshot: DirSnapshot? = null,
    val errorMessage: String? = null,
)

/**
 * Second pane for wide layouts. The active pane is always the full [DirScreenModel]; moving focus
 * swaps paths, so there is one selection, one clipboard and one transfer queue.
 */
class DualPaneController(
    private val bridge: FileBridge,
    private val scope: CoroutineScope,
    private val activeState: MutableStateFlow<DirUiState>,
    private val rootPathBytes: () -> ByteArray,
    private val sortMode: (String) -> Int,
    private val filterFlags: () -> Int,
    private val transferController: TransferController? = null,
    private val virtualLoader: (suspend (String, Int, Int) -> Result<DirSnapshot>?)? = null,
    private val onHomeShown: (() -> Unit)? = null,
) {
    private val _pane = MutableStateFlow(PaneState())
    val pane: StateFlow<PaneState> = _pane.asStateFlow()
    private val _activeOnLeft = MutableStateFlow(true)
    val activeOnLeft: StateFlow<Boolean> = _activeOnLeft.asStateFlow()

    /** Set from the layout; F5/F6 and passive reloads only run while two panes are shown. */
    var enabled: Boolean = false
        private set

    fun setEnabled(on: Boolean, activePath: ByteArray) {
        enabled = on
        if (on && _pane.value.pathBytes.isEmpty()) load(activePath)
    }

    /** Only the newest load may publish: a bridge call cannot be cancelled. */
    private var loadGen = 0

    fun load(pathBytes: ByteArray) {
        val gen = ++loadGen
        val display = pathBytes.decodeToString()
        val crumbs = PathCrumbBuilder.buildCrumbs(pathBytes, rootPathBytes())
        if (display == "home:") {
            onHomeShown?.invoke()
            _pane.value = PaneState(pathBytes, crumbs)
            return
        }
        _pane.value = PaneState(pathBytes, crumbs)
        val sort = sortMode(display)
        val filter = filterFlags()
        scope.launch {
            val vRes = virtualLoader?.invoke(display, sort, filter)
            val (status, snap, err) = if (vRes != null) {
                vRes.fold(
                    onSuccess = { Triple(Errors.OK, it, null) },
                    onFailure = { Triple(Errors.ERR_IO, null, it.message ?: "Virtual load failed") },
                )
            } else {
                val (st, s) = bridge.listDir(pathBytes, pathBytes.contentHashCode().toLong(), sort, filter)
                Triple(st, s, if (st != Errors.OK) "${Errors.nameOf(st)} · $display" else null)
            }
            if (gen != loadGen || !_pane.value.pathBytes.contentEquals(pathBytes)) return@launch
            _pane.value = if (status == Errors.OK && snap != null) {
                PaneState(pathBytes, crumbs, snap)
            } else {
                PaneState(pathBytes, crumbs, errorMessage = err)
            }
        }
    }

    fun reload() {
        if (enabled && _pane.value.pathBytes.isNotEmpty()) load(_pane.value.pathBytes)
    }

    fun openDirectory(row: Int) {
        val p = _pane.value
        val snap = p.snapshot ?: return
        if ((snap.entryFlags(row) and EntryFlag.IS_DIR) == 0) return
        val cur = p.pathBytes.decodeToString()
        val nextBytes = if (cur.startsWith("zip:") || cur.startsWith("archive:")) {
            val child = snap.rawNameBytes(row).decodeToString()
            (if (!cur.contains('!')) "$cur!$child" else "$cur/$child").encodeToByteArray()
        } else {
            joinPath(p.pathBytes, snap.rawNameBytes(row))
        }
        load(nextBytes)
    }

    fun navigateUp() {
        val crumbs = _pane.value.crumbs
        if (crumbs.size > 1) load(crumbs[crumbs.size - 2].pathBytes)
    }

    /** Moves focus to the passive side. Returns the path the active model must load, or null. */
    fun swap(activePath: ByteArray): ByteArray? {
        val target = _pane.value.pathBytes
        if (!enabled || target.isEmpty()) return null
        load(activePath)
        _activeOnLeft.value = !_activeOnLeft.value
        return target
    }

    /** F5/F6: copies or moves the active selection into the passive folder, then reloads both panes. */
    fun transferSelected(isCut: Boolean, activePath: ByteArray, onDone: () -> Unit): Boolean {
        val st = activeState.value
        val snap = st.snapshot ?: return false
        val dst = _pane.value.pathBytes
        if (!enabled || dst.isEmpty() || dst.contentEquals(activePath) || isVirtualPath(dst.decodeToString())) return false
        if (isVirtualPath(activePath.decodeToString())) return false
        val selRows = (0 until snap.count).filter { st.selectedIds.contains(snap.id(it)) }
        if (selRows.isEmpty()) return false
        val pairs = selRows.map { row ->
            val name = snap.rawNameBytes(row)
            joinPath(activePath, name).decodeToString() to joinPath(dst, name).decodeToString()
        }
        val sizes = selRows.map { snap.size(it) }
        activeState.value = st.copy(selectedIds = emptySet())
        return transferItems(isCut, pairs, sizes, onDone)
    }

    /** Copies or moves explicit source->dest pairs across panes via queue or direct bridge fallback. */
    fun transferItems(isCut: Boolean, pairs: List<Pair<String, String>>, sizes: List<Long>, onDone: () -> Unit): Boolean {
        if (!enabled || pairs.isEmpty()) return false
        val controller = transferController
        if (controller != null) {
            val op = if (isCut) JobOpType.MOVE else JobOpType.COPY
            controller.enqueueTransfer(op, pairs, sizes)
        } else {
            activeState.value = activeState.value.copy(isLoading = true)
            scope.launch {
                for ((src, to) in pairs) bridge.transfer(src.encodeToByteArray(), to.encodeToByteArray(), if (isCut) 1 else 0)
                onDone()
            }
        }
        return true
    }

    companion object {
        fun isVirtualPath(path: String): Boolean =
            path == "home:" || path.startsWith("home:cat/") ||
                path == "trash:" || path.startsWith("trash:/") ||
                path.startsWith("zip:") || path.startsWith("archive:")
    }
}
