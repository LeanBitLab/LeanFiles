package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.host.SafHost
import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.leanbitlab.files2.data.model.HtmlFormats
import org.leanbitlab.files2.data.model.HtmlViewerState
import org.leanbitlab.files2.data.model.HtmlWireParser
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.FileBridge
import java.io.ByteArrayOutputStream
import java.io.File

private const val MAX_SAF_HTML_BYTES = 768 * 1024
private const val DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

class HtmlViewerController(
    private val bridge: FileBridge,
    private val resolver: ContentResolver?,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow(HtmlViewerState())
    val state: StateFlow<HtmlViewerState> = _state.asStateFlow()
    private var job: Job? = null

    fun open(path: String, displayName: String? = null) {
        job?.cancel()
        val name = displayName?.ifBlank { null }
            ?: if (path.startsWith("saf:") || path.startsWith("content://")) {
                Uri.decode(path).substringAfterLast('/').substringAfterLast(':')
            } else {
                File(path).name
            }
        val mime = if (path.startsWith("content://")) runCatching { resolver?.getType(Uri.parse(path)) }.getOrNull() else null
        val isDocx = HtmlFormats.isDocxFilename(name) || mime == DOCX_MIME
        _state.value = HtmlViewerState(path = path, name = name, isDocx = isDocx, loading = true)

        job = scope.launch {
            val result = withContext(ioDispatcher) { loadViaCore(path, isDocx) }
            result.onSuccess { doc ->
                _state.update { it.copy(document = doc, loading = false, error = null) }
            }.onFailure { err ->
                _state.update { it.copy(loading = false, error = err.message ?: "Failed to parse HTML") }
            }
        }
    }

    fun toggleSearch() {
        _state.update { s ->
            val next = !s.searchActive
            s.copy(searchActive = next, searchQuery = if (next) s.searchQuery else "")
        }
    }

    fun updateSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun stepTextScale(delta: Float) {
        _state.update { it.copy(textScale = (it.textScale + delta).coerceIn(0.85f, 1.50f)) }
    }

    fun selectLink(href: String) {
        _state.update { it.copy(selectedHref = href.ifBlank { null }) }
    }

    fun dismissLink() {
        _state.update { it.copy(selectedHref = null) }
    }

    fun close() {
        job?.cancel()
        job = null
        _state.value = HtmlViewerState()
    }

    private suspend fun loadViaCore(path: String, isDocx: Boolean): Result<org.leanbitlab.files2.data.model.HtmlDocument> = runCatching {
        val isSaf = path.startsWith("saf:") || path.startsWith("content://")
        val (status, payload) = if (isSaf && isDocx) {
            // A DOCX is a ZIP: cut at the size limit below it could not be read, so it goes through a file.
            val tmp = File.createTempFile("docx", null)
            try {
                val stream = resolver?.openInputStream(SafHost.documentUri(path)) ?: error("Unable to open document stream")
                stream.use { src -> tmp.outputStream().use { src.copyTo(it) } }
                bridge.parseHtml(tmp.path.encodeToByteArray(), isRawBytes = false, isDocx = true)
            } finally {
                tmp.delete()
            }
        } else if (isSaf) {
            val uri = SafHost.documentUri(path)
            val raw = readSafBounded(uri) ?: error("Unable to open document stream")
            bridge.parseHtml(raw, isRawBytes = true, isDocx = false)
        } else {
            bridge.parseHtml(path.encodeToByteArray(), isRawBytes = false, isDocx = isDocx)
        }
        if (status != Errors.OK || payload == null) error(Errors.nameOf(status))
        HtmlWireParser.parse(payload) ?: error("Invalid document payload")
    }

    private fun readSafBounded(uri: Uri): ByteArray? {
        val stream = resolver?.openInputStream(uri) ?: return null
        return stream.use { ins ->
            val buf = ByteArray(16 * 1024)
            val out = ByteArrayOutputStream()
            while (out.size() < MAX_SAF_HTML_BYTES) {
                val n = ins.read(buf, 0, minOf(buf.size, MAX_SAF_HTML_BYTES - out.size()))
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }
}
