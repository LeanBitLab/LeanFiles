package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.host.SafHost
import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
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
import org.leanbitlab.files2.data.model.TextLine
import org.leanbitlab.files2.data.model.TextPageBytes
import org.leanbitlab.files2.data.model.TextViewerState
import org.leanbitlab.files2.data.repo.TextPager
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.CharacterCodingException

/** Paged text/hex viewer and editor. */
class TextViewerController(
    private val resolver: ContentResolver?,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow(TextViewerState())
    val state: StateFlow<TextViewerState> = _state.asStateFlow()

    private val history = ArrayList<Pair<Long, Int>>()
    private var job: Job? = null
    private var held: (() -> Unit)? = null

    /** Opens at a line start (content grep hit); Prev then returns to the file start. */
    fun open(path: String, atOffset: Long = 0L, atLine: Int = 1, displayName: String? = null) {
        job?.cancel()
        held = null
        history.clear()
        val name = displayName?.ifBlank { null }
            ?: if (path.startsWith("saf:") || path.startsWith("content://")) {
                Uri.decode(path).substringAfterLast('/').substringAfterLast(':')
            } else {
                File(path).name
            }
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

    fun toggleEdit(enabled: Boolean? = null) {
        val s = _state.value
        // Leaving the editor always works, also after a failed save.
        if (!s.isEditing && !s.canEdit) return
        val target = enabled ?: !s.isEditing
        if (target == s.isEditing) return
        if (target) {
            job?.cancel()
            _state.update { it.copy(loading = true, error = null) }
            job = scope.launch {
                withContext(ioDispatcher) { runCatching { readFullText(s.path) } }.fold(
                    onSuccess = { text ->
                        _state.update { it.copy(isEditing = true, editorText = text, isModified = false, loading = false) }
                    },
                    // An empty editor here would overwrite the file on Save.
                    onFailure = { e ->
                        _state.update { it.copy(loading = false, error = e.message ?: "Read failed") }
                    },
                )
            }
        } else {
            _state.update { it.copy(isEditing = false) }
            load(s.pageOffset, s.firstLine, s.hexMode, anchorEnd = false)
        }
    }

    fun updateEditorText(text: String) {
        _state.update { it.copy(editorText = text, isModified = true) }
    }

    fun saveText(onDone: ((Boolean) -> Unit)? = null) {
        val s = _state.value
        val textToSave = s.editorText
        val path = s.path
        scope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val result = withContext(ioDispatcher) {
                runCatching {
                    val bytes = textToSave.toByteArray(Charsets.UTF_8)
                    val uri = contentUriOrNull(path)
                    if (uri != null) {
                        val cr = resolver ?: throw IllegalStateException("No content resolver")
                        cr.openOutputStream(uri, "wt")?.use { os ->
                            os.write(bytes)
                        } ?: throw FileNotFoundException(path)
                    } else {
                        val file = File(path)
                        val tmp = File.createTempFile("lfsave", ".tmp", file.parentFile)
                        try {
                            tmp.writeBytes(bytes)
                        } catch (e: IOException) {
                            tmp.delete()
                            throw e
                        }
                        if (!tmp.renameTo(file)) {
                            file.writeBytes(bytes)
                            tmp.delete()
                        }
                    }
                    bytes.size.toLong()
                }
            }
            result.fold(
                onSuccess = { newSize ->
                    // Another file may be open by now, and text typed during the save is still unsaved.
                    _state.update { if (it.path != path) it else it.copy(isModified = it.isModified && it.editorText != textToSave, totalBytes = newSize, loading = false) }
                    onDone?.invoke(true)
                },
                onFailure = { e ->
                    android.util.Log.e("LFText", "save failed $path", e)
                    _state.update { if (it.path != path) it else it.copy(loading = false, error = "Save failed: ${e.message}") }
                    onDone?.invoke(false)
                }
            )
        }
    }

    /** Keeps [open] until [answerHeld] and returns true, if opening now would lose unsaved text. */
    fun holdIfUnsaved(open: () -> Unit): Boolean {
        if (!_state.value.isEditing || !_state.value.isModified) return false
        held = open
        _state.update { it.copy(discardAsked = true) }
        return true
    }

    fun answerHeld(discard: Boolean) {
        val open = held
        held = null
        _state.update { it.copy(discardAsked = false) }
        if (discard) open?.invoke()
    }

    fun close() {
        job?.cancel()
        held = null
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
            val result = withContext(ioDispatcher) { runCatching { readPage(path, offset, firstLine, hex) } }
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

    private fun readPage(path: String, offset: Long, firstLine: Int, hex: Boolean?): Page {
        val uri = contentUriOrNull(path)
        if (uri != null) {
            return runCatching { readChannelPage(openChannel(path), offset, firstLine, hex) }
                .getOrElse { if (offset == 0L) readStreamFirstPage(uri, firstLine, hex) else throw it }
        }
        return readChannelPage(openChannel(path), offset, firstLine, hex)
    }

    private fun readChannelPage(channel: FileChannel, offset: Long, firstLine: Int, hex: Boolean?): Page = channel.use { ch ->
        val total = ch.size()
        val max = if (hex == true) TextPager.HEX_PAGE_BYTES else TextPager.TEXT_PAGE_BYTES
        val (buf, n) = TextPager.read(ch, offset, max)
        buildPage(buf, n, total, offset, firstLine, hex)
    }

    private fun readStreamFirstPage(uri: Uri, firstLine: Int, hex: Boolean?): Page {
        val cr = resolver ?: throw IllegalStateException("No content resolver")
        val max = TextPager.TEXT_PAGE_BYTES
        val buf = ByteArray(max)
        val n = cr.openInputStream(uri)?.use { it.read(buf) }?.coerceAtLeast(0) ?: throw FileNotFoundException(uri.toString())
        return buildPage(buf, n, n.toLong(), 0L, firstLine, hex)
    }

    private fun buildPage(buf: ByteArray, n: Int, total: Long, offset: Long, firstLine: Int, hex: Boolean?): Page {
        val hexMode = hex ?: TextPager.isBinary(buf, n)
        return if (hexMode) {
            // Auto-detected binary was read at text page size; trim to the hex page size.
            val len = minOf(n, TextPager.HEX_PAGE_BYTES)
            Page(total, len, true, emptyList(), TextPageBytes(buf, len), firstLine + TextPager.countNewlines(buf, len))
        } else {
            val len = TextPager.alignEnd(buf, n, atEof = offset + n >= total)
            val lines = TextPager.toLines(buf, len, firstLine, atStart = offset == 0L)
            Page(total, len, false, lines, null, firstLine + TextPager.countNewlines(buf, len))
        }
    }

    private fun contentUriOrNull(path: String): Uri? = when {
        path.startsWith("saf:") -> SafHost.documentUri(path)
        path.startsWith("content://") -> Uri.parse(path)
        else -> null
    }

    private fun openChannel(path: String): FileChannel {
        val uri = contentUriOrNull(path) ?: return FileInputStream(File(path)).channel
        val cr = resolver ?: throw IllegalStateException("No content resolver for SAF path")
        val pfd = cr.openFileDescriptor(uri, "r") ?: throw FileNotFoundException(path)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).channel
    }

    private fun readFullText(path: String): String = openChannel(path).use { ch ->
        val size = ch.size().toInt()
        val buf = ByteArray(size)
        val bb = ByteBuffer.wrap(buf)
        while (bb.hasRemaining()) {
            val n = ch.read(bb)
            if (n <= 0) break
        }
        // Strict, unlike String(): replaced characters would be written back over the file on Save.
        try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(buf, 0, bb.position())).toString()
        } catch (e: CharacterCodingException) {
            throw IOException("Not UTF-8 text, editing would damage it", e)
        }
    }
}
