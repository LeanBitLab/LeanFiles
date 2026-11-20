package org.leanbitlab.files2.data.repo

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.leanbitlab.files2.data.model.FileCategory
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

/** Which files a content search reads. ANY sniffs the first chunk and skips binary files. */
enum class GrepScope(val label: String) { TEXT("TEXT & CODE"), ANY("ALL FILES") }

/** One matching line; [line] is 1-based, [offset] is the byte offset of the line start. */
data class GrepHit(val path: String, val line: Int, val offset: Long, val snippet: String, val matchStart: Int, val matchEnd: Int)

data class GrepSummary(val filesScanned: Int, val hits: Int, val truncated: Boolean)

/**
 * Streaming content search: files are read in 64 KiB chunks and split into lines without
 * loading whole files, so memory is bounded by [maxLine]. Cancellation is checked per chunk.
 * Symlinks are skipped, like the analyzer walk.
 */
class ContentGrep(
    private val maxFileBytes: Long = 16L * 1024 * 1024,
    private val maxHits: Int = 1000,
    private val maxHitsPerFile: Int = 50,
    private val maxLine: Int = 16 * 1024,
    private val linkProbe: (File) -> Boolean? = StorageScanner::lstatIsLink,
) {
    private class Run(val regex: Regex, val scope: GrepScope, val onHit: (GrepHit) -> Unit, val onFile: (Int) -> Unit) {
        var files = 0
        var hits = 0
        var truncated = false
    }

    suspend fun search(
        root: File,
        regex: Regex,
        scope: GrepScope,
        onHit: (GrepHit) -> Unit,
        onFile: (scanned: Int) -> Unit = {},
    ): GrepSummary {
        val run = Run(regex, scope, onHit, onFile)
        if (root.isFile) grepFile(root, run) else walk(root, run)
        return GrepSummary(run.files, run.hits, run.truncated)
    }

    private suspend fun walk(dir: File, run: Run) {
        val entries = dir.listFiles() ?: return
        entries.sortBy { it.name }
        for (f in entries) {
            if (run.truncated) return
            currentCoroutineContext().ensureActive()
            if (linkProbe(f) != false) continue
            if (f.isDirectory) walk(f, run) else if (inScope(f, run.scope)) grepFile(f, run)
        }
    }

    private fun inScope(f: File, scope: GrepScope): Boolean {
        if (f.length() > maxFileBytes) return false
        val cat = FileCategory.of(f.name)
        return when (scope) {
            GrepScope.TEXT -> cat == FileCategory.CODE
            GrepScope.ANY -> cat == FileCategory.CODE || cat == FileCategory.OTHER
        }
    }

    private suspend fun grepFile(f: File, run: Run) {
        run.files++
        if (run.files and 0x3F == 0) run.onFile(run.files)
        try {
            FileInputStream(f).use { grepStream(f.path, it, run) }
        } catch (e: IOException) {
            // Unreadable files (permission, vanished mid-walk) are skipped, not fatal for the search.
            android.util.Log.d("LFGrep", "skip ${f.path}: ${e.message}")
        }
    }

    private suspend fun grepStream(path: String, input: InputStream, run: Run) {
        val buf = ByteArray(CHUNK)
        val line = ByteArray(maxLine)
        var lineLen = 0
        var lineNo = 1
        var lineStart = 0L
        var pos = 0L
        var fileHits = 0
        var first = true
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buf)
            if (n < 0) break
            if (first) {
                first = false
                if (run.scope == GrepScope.ANY && TextPager.isBinary(buf, n)) return
            }
            for (i in 0 until n) {
                val b = buf[i]
                if (b == NL) {
                    if (match(path, line, lineLen, lineNo, lineStart, run) && ++fileHits >= maxHitsPerFile) return
                    if (run.truncated) return
                    lineNo++
                    lineLen = 0
                    lineStart = pos + i + 1
                } else if (lineLen < maxLine) {
                    line[lineLen++] = b
                }
            }
            pos += n
        }
        if (lineLen > 0) match(path, line, lineLen, lineNo, lineStart, run)
    }

    private fun match(path: String, bytes: ByteArray, len: Int, lineNo: Int, start: Long, run: Run): Boolean {
        var end = len
        if (end > 0 && bytes[end - 1] == CR) end--
        val text = String(bytes, 0, end, Charsets.UTF_8)
        val m = run.regex.find(text) ?: return false
        val from = (m.range.first - CONTEXT).coerceAtLeast(0)
        val to = (from + SNIPPET).coerceAtMost(text.length).coerceAtLeast(m.range.last + 1)
        val snippet = text.substring(from, to).replace('\t', ' ')
        run.onHit(GrepHit(path, lineNo, start, snippet, m.range.first - from, (m.range.last + 1 - from).coerceAtMost(snippet.length)))
        if (++run.hits >= maxHits) run.truncated = true
        return true
    }

    companion object {
        private const val CHUNK = 64 * 1024
        private const val CONTEXT = 32
        private const val SNIPPET = 160
        private const val NL = '\n'.code.toByte()
        private const val CR = '\r'.code.toByte()

        /** Builds the matcher; a literal query is escaped. Throws PatternSyntaxException for bad regex. */
        fun compile(query: String, regex: Boolean, matchCase: Boolean): Regex {
            val opts = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
            return Regex(if (regex) query else Regex.escape(query), opts)
        }
    }
}
