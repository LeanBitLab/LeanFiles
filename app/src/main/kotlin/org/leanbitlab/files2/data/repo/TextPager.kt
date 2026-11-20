package org.leanbitlab.files2.data.repo

import org.leanbitlab.files2.data.model.TextLine
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Pure paging helpers for the text/hex viewer. Memory is bounded to one page of bytes plus its
 * decoded lines; nothing outside the current page is held.
 */
object TextPager {
    const val TEXT_PAGE_BYTES = 128 * 1024
    const val HEX_PAGE_BYTES = 64 * 1024
    const val MAX_LINE_CHUNK = 1000
    private const val SNIFF_BYTES = 8192
    private val HEX = "0123456789ABCDEF".toCharArray()

    /** Reads up to [max] bytes at [offset]; returns the buffer and the number of bytes read. */
    fun read(channel: FileChannel, offset: Long, max: Int): Pair<ByteArray, Int> {
        val buf = ByteArray(max)
        val bb = ByteBuffer.wrap(buf)
        var pos = offset
        while (bb.hasRemaining()) {
            val n = channel.read(bb, pos)
            if (n <= 0) break
            pos += n
        }
        return buf to bb.position()
    }

    /** NUL bytes, or more than 10% control bytes (excluding tab, LF, CR, FF, ESC), mark content as binary. */
    fun isBinary(bytes: ByteArray, length: Int): Boolean {
        val n = minOf(length, SNIFF_BYTES)
        if (n == 0) return false
        var control = 0
        for (i in 0 until n) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return true
            if (b < 0x20 && b != 0x09 && b != 0x0A && b != 0x0D && b != 0x0C && b != 0x1B) control++
        }
        return control * 10 > n
    }

    /**
     * Length of the page to show so it ends on a line break, or failing that on a UTF-8 character
     * boundary. At end of file the whole read is kept.
     */
    fun alignEnd(bytes: ByteArray, length: Int, atEof: Boolean): Int {
        if (atEof || length == 0) return length
        for (i in length - 1 downTo 0) {
            if (bytes[i] == '\n'.code.toByte()) return i + 1
        }
        var k = length - 1
        while (k > 0 && (bytes[k].toInt() and 0xC0) == 0x80) k--
        val lead = bytes[k].toInt() and 0xFF
        val need = when {
            lead < 0x80 -> 1
            lead >= 0xF0 -> 4
            lead >= 0xE0 -> 3
            lead >= 0xC0 -> 2
            else -> 1
        }
        return if (k + need <= length || k == 0) length else k
    }

    fun countNewlines(bytes: ByteArray, length: Int): Int {
        var c = 0
        for (i in 0 until length) if (bytes[i] == '\n'.code.toByte()) c++
        return c
    }

    /** Decodes UTF-8 (malformed input replaced), strips a leading BOM when [atStart], splits CRLF/LF lines. */
    fun toLines(bytes: ByteArray, length: Int, firstLine: Int, atStart: Boolean, maxChunk: Int = MAX_LINE_CHUNK): List<TextLine> {
        val bom = atStart && length >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        val start = if (bom) 3 else 0
        val text = String(bytes, start, length - start, Charsets.UTF_8)
        val out = ArrayList<TextLine>()
        var lineNo = firstLine
        var from = 0
        while (from <= text.length) {
            val nl = text.indexOf('\n', from)
            val end = if (nl < 0) text.length else nl
            if (nl < 0 && from == text.length && from > 0) break
            var stop = end
            if (stop > from && text[stop - 1] == '\r') stop--
            addChunked(out, text, from, stop, lineNo, maxChunk)
            lineNo++
            if (nl < 0) break
            from = nl + 1
        }
        return out
    }

    private fun addChunked(out: MutableList<TextLine>, text: String, from: Int, to: Int, lineNo: Int, maxChunk: Int) {
        if (to - from <= maxChunk) {
            out.add(TextLine(lineNo, text.substring(from, to)))
            return
        }
        var s = from
        var first = true
        while (s < to) {
            var e = minOf(s + maxChunk, to)
            if (e < to && Character.isHighSurrogate(text[e - 1])) e--
            out.add(TextLine(if (first) lineNo else null, text.substring(s, e)))
            first = false
            s = e
        }
    }

    fun hexRowCount(length: Int, bytesPerRow: Int): Int = (length + bytesPerRow - 1) / bytesPerRow

    /** One hex dump row: absolute offset, hex bytes (gap after each 8), printable ASCII column. */
    fun hexRow(bytes: ByteArray, length: Int, row: Int, bytesPerRow: Int, baseOffset: Long): String {
        val start = row * bytesPerRow
        val end = minOf(start + bytesPerRow, length)
        val sb = StringBuilder(10 + bytesPerRow * 4 + bytesPerRow / 8)
        sb.append(java.lang.Long.toHexString(baseOffset + start).uppercase().padStart(8, '0')).append("  ")
        for (i in 0 until bytesPerRow) {
            if (i > 0 && i % 8 == 0) sb.append(' ')
            if (start + i < end) {
                val b = bytes[start + i].toInt() and 0xFF
                sb.append(HEX[b ushr 4]).append(HEX[b and 0x0F]).append(' ')
            } else {
                sb.append("   ")
            }
        }
        sb.append(' ')
        for (i in start until end) {
            val b = bytes[i].toInt() and 0xFF
            sb.append(if (b in 0x20..0x7E) b.toChar() else '.')
        }
        return sb.toString()
    }
}
