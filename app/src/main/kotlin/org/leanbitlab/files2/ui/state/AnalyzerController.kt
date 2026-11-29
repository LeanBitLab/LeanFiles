package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.leanbitlab.files2.data.model.DirNode
import org.leanbitlab.files2.data.model.DupeFunnel
import org.leanbitlab.files2.data.model.ScanResult
import org.leanbitlab.files2.data.repo.DuplicateFinder
import org.leanbitlab.files2.data.repo.StorageScanner
import java.io.File
import java.io.IOException

enum class AnalyzerTab(val label: String) {
    STORAGE("STORAGE"),
    MAP("MAP"),
    LARGEST("LARGEST"),
    TYPES("TYPES"),
    DUPES("DUPES"),
}

data class AnalyzerState(
    val rootPath: String = "",
    val scanning: Boolean = false,
    val filesSeen: Int = 0,
    val bytesSeen: Long = 0,
    val result: ScanResult? = null,
    /** Directory shown by storage explorer and treemap; walks [ScanResult.root] downwards. */
    val node: DirNode? = null,
    val tab: AnalyzerTab = AnalyzerTab.STORAGE,
    val dupesRunning: Boolean = false,
    /** 1..3 while the funnel runs (head, tail, full hash). */
    val dupeStage: Int = 0,
    val dupes: DupeFunnel? = null,
    val error: String? = null,
)

/** Storage analyzer: one walk feeds the treemap, largest list, type totals and duplicate funnel. */
class AnalyzerController(
    private val scope: CoroutineScope,
    private val scanner: StorageScanner = StorageScanner(),
) {
    private val _state = MutableStateFlow(AnalyzerState())
    val state: StateFlow<AnalyzerState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(path: String) {
        job?.cancel()
        if (path.startsWith("saf:") || path.startsWith("content://")) {
            _state.value = AnalyzerState(rootPath = path, error = "LOCAL STORAGE ONLY")
            return
        }
        _state.value = AnalyzerState(rootPath = path, scanning = true)
        job = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    scanner.scan(File(path)) { files, bytes ->
                        _state.update { it.copy(filesSeen = files, bytesSeen = bytes) }
                    }
                }
                _state.update {
                    it.copy(scanning = false, result = result, node = result.root,
                        filesSeen = result.totalFiles, bytesSeen = result.totalBytes)
                }
            } catch (e: IOException) {
                android.util.Log.w("LFAnalyze", "scan failed path=$path", e)
                _state.update { it.copy(scanning = false, error = e.message ?: e.javaClass.simpleName) }
            } catch (e: SecurityException) {
                android.util.Log.w("LFAnalyze", "scan denied path=$path", e)
                _state.update { it.copy(scanning = false, error = "ACCESS DENIED") }
            }
        }
    }

    fun selectTab(tab: AnalyzerTab) = _state.update { it.copy(tab = tab) }

    fun rescan() {
        val root = _state.value.rootPath
        if (root.isNotEmpty()) start(root)
    }

    fun open(node: DirNode) = _state.update { it.copy(node = node) }

    /** Moves the treemap one level up; false when already at the scan root. */
    fun up(): Boolean {
        val parent = _state.value.node?.parent ?: return false
        _state.update { it.copy(node = parent) }
        return true
    }

    fun findDuplicates() {
        val s = _state.value
        val groups = s.result?.sizeGroups ?: return
        if (s.dupesRunning) return
        _state.update { it.copy(dupesRunning = true, dupeStage = 0, dupes = null) }
        job = scope.launch {
            try {
                val funnel = withContext(Dispatchers.IO) {
                    DuplicateFinder.find(groups) { stage -> _state.update { it.copy(dupeStage = stage) } }
                }
                _state.update { it.copy(dupesRunning = false, dupes = funnel) }
            } catch (e: CancellationException) {
                _state.update { it.copy(dupesRunning = false) }
                throw e
            }
        }
    }

    fun close() {
        job?.cancel()
        job = null
        _state.value = AnalyzerState()
    }
}
