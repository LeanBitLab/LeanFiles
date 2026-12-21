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
import kotlin.coroutines.coroutineContext
import org.leanbitlab.files2.data.repo.ContentGrep
import org.leanbitlab.files2.data.repo.GrepHit
import org.leanbitlab.files2.data.repo.GrepScope
import java.io.File
import java.util.regex.PatternSyntaxException

data class GrepState(
    val rootPath: String = "",
    val query: String = "",
    val regex: Boolean = false,
    val matchCase: Boolean = false,
    val scope: GrepScope = GrepScope.TEXT,
    val running: Boolean = false,
    val filesScanned: Int = 0,
    val hits: List<GrepHit> = emptyList(),
    val truncated: Boolean = false,
    /** True once a run finished or was stopped; drives the "NO MATCHES" note. */
    val done: Boolean = false,
    val error: String? = null,
)

/** Content search over local files under [GrepState.rootPath]; hits stream in as they are found. */
class GrepController(
    private val scope: CoroutineScope,
    private val grep: ContentGrep = ContentGrep(),
) {
    private val _state = MutableStateFlow(GrepState())
    val state: StateFlow<GrepState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(path: String) {
        close()
        val error = if (path.startsWith("saf:") || path.startsWith("content://")) "LOCAL STORAGE ONLY" else null
        _state.value = GrepState(rootPath = path, error = error)
    }

    fun setQuery(q: String) = _state.update { it.copy(query = q, error = if (it.error == LOCAL_ONLY) it.error else null) }
    fun toggleRegex() = _state.update { it.copy(regex = !it.regex) }
    fun toggleCase() = _state.update { it.copy(matchCase = !it.matchCase) }
    fun setScope(s: GrepScope) = _state.update { it.copy(scope = s) }

    fun run() {
        val s = _state.value
        if (s.query.isEmpty() || s.error == LOCAL_ONLY) return
        val matcher = try {
            ContentGrep.compile(s.query, s.regex, s.matchCase)
        } catch (e: PatternSyntaxException) {
            _state.update { it.copy(error = "BAD PATTERN · ${e.description}") }
            return
        }
        job?.cancel()
        _state.update { it.copy(running = true, done = false, hits = emptyList(), filesScanned = 0, truncated = false, error = null) }
        job = scope.launch {
            val batch = ArrayList<GrepHit>()
            try {
                val summary = withContext(Dispatchers.IO) {
                    grep.search(File(s.rootPath), matcher, s.scope, onHit = { hit ->
                        val full = synchronized(batch) { batch.add(hit); batch.size >= 64 }
                        if (full) flush(batch, _state.value.filesScanned)
                    }) { files -> flush(batch, files) }
                }
                flush(batch, summary.filesScanned)
                _state.update { it.copy(running = false, done = true, truncated = summary.truncated) }
            } catch (e: CancellationException) {
                // After a new run or close(), these hits belong to a state that is gone.
                if (coroutineContext[Job] === job) {
                    flush(batch, _state.value.filesScanned)
                    _state.update { it.copy(running = false, done = true) }
                }
                throw e
            } catch (e: SecurityException) {
                android.util.Log.w("LFGrep", "grep denied path=${s.rootPath}", e)
                _state.update { it.copy(running = false, done = true, error = "ACCESS DENIED") }
            }
        }
    }

    /** Publishes collected hits in batches so the list does not recompose per hit. */
    private fun flush(batch: ArrayList<GrepHit>, files: Int) {
        val add = synchronized(batch) { ArrayList(batch).also { batch.clear() } }
        _state.update { it.copy(filesScanned = files, hits = if (add.isEmpty()) it.hits else it.hits + add) }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun close() {
        stop()
        _state.value = GrepState()
    }

    private companion object {
        const val LOCAL_ONLY = "LOCAL STORAGE ONLY"
    }
}
