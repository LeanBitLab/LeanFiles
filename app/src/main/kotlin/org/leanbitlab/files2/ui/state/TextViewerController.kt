package org.leanbitlab.files2.ui.state

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.leanbitlab.files2.data.model.TextLine
import org.leanbitlab.files2.data.model.TextPageBytes
import org.leanbitlab.files2.data.model.TextViewerState
import org.leanbitlab.files2.data.repo.TextPager
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.nio.channels.FileChannel

/** Read-only paged text/hex viewer. Holds one page at a time; prior page starts are kept for Prev. */
class TextViewerController(
    private val resolver: ContentResolver?,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(TextViewerState())
    val state: StateFlow<TextViewerState> = _state.asStateFlow()

    private val history = ArrayList<Pair<Long, Int>>()
    private var job: Job? = null

    /** Opens at a line start (content grep hit); Prev then returns to the file start. */
    fun open(path: String, atOffset: Long = 0L, atLine: Int = 1) {
        job?.cancel()
        history.clear()
        val name = if (path.startsWith("saf:")) Uri.decode(path).substringAfterLast('/').substringAfterLast(':')
        else File(path).name
        _state.value = TextViewerState(path = path, name = name, loading = true)
        if (atOffset > 0L) history.add(0L to 1)
        load(offset = atOffset, firstLine = atLine, hex = if (atOffset > 0L) false else null, anchorEnd = false)
    }

    fun nextPage() {
        val s = _state.value
        if (!s.hasNext || s.loading) return
        history.add(s.pageOffset to s.firstLine)
        load(s.pageOffset + s.pageLength, s.nextFirstLine, s.hexMode, anchorEnd = false)
    }

    fun previousPage() {
        val s = _state.value
        if (s.loading) return
        val (offset, line) = history.removeLastOrNull() ?: return
        load(offset, line, s.hexMode, anchorEnd = true)
    }

    fun toggleHex() {
        val s = _state.value
        if (s.loading || s.error != null) return
        load(s.pageOffset, s.firstLine, !s.hexMode, anchorEnd = false)
    }

    fun close() {
        job?.cancel()
        history.clear()
        _state.value = TextViewerState()
    }

    private class Page(
        val total: Long,
        val length: Int,
        val hex: Boolean,
        val lines: List<TextLine>,
        val bytes: TextPageBytes?,
        val nextFirstLine: Int,
    )

    /** [hex] null = auto-detect from content (first page only). */
    private fun load(offset: Long, firstLine: Int, hex: Boolean?, anchorEnd: Boolean) {
        job?.cancel()
        val path = _state.value.path
        _state.update { it.copy(loading = true, error = null) }
        job = scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { readPage(path, offset, firstLine, hex) } }
            result.fold(
                onSuccess = { p ->
                    _state.update {
                        it.copy(
                            totalBytes = p.total, pageOffset = offset, pageLength = p.length,
                            firstLine = firstLine, nextFirstLine = p.nextFirstLine, hexMode = p.hex,
                            lines = p.lines, hexBytes = p.bytes, anchorEnd = anchorEnd, loading = false, error = null,
                        )
                    }
                },
                onFailure = { e ->
                    android.util.Log.w("LFText", "read failed path=$path offset=$offset", e)
                    _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
                },
            )
        }
    }

    private fun readPage(path: String, offset: Long, firstLine: Int, hex: Boolean?): Page = openChannel(path).use { ch ->
        val total = ch.size()
        val max = if (hex == true) TextPager.HEX_PAGE_BYTES else TextPager.TEXT_PAGE_BYTES
        val (buf, n) = TextPager.read(ch, offset, max)
        val hexMode = hex ?: TextPager.isBinary(buf, n)
        if (hexMode) {
            // Auto-detected binary was read at text page size; trim to the hex page size.
            val len = minOf(n, TextPager.HEX_PAGE_BYTES)
            Page(total, len, true, emptyList(), TextPageBytes(buf, len), firstLine + TextPager.countNewlines(buf, len))
        } else {
            val len = TextPager.alignEnd(buf, n, atEof = offset + n >= total)
            val lines = TextPager.toLines(buf, len, firstLine, atStart = offset == 0L)
            Page(total, len, false, lines, null, firstLine + TextPager.countNewlines(buf, len))
        }
    }

    private fun openChannel(path: String): FileChannel {
        if (!path.startsWith("saf:")) return FileInputStream(File(path)).channel
        val cr = resolver ?: throw IllegalStateException("No content resolver for SAF path")
        val pfd = cr.openFileDescriptor(Uri.parse(path.removePrefix("saf:")), "r")
            ?: throw FileNotFoundException(path)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).channel
    }
}
