package org.leanbitlab.files2.data.model

import androidx.compose.runtime.Immutable
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class HtmlBlockKind { H1, H2, H3, PARAGRAPH, LIST_ITEM, QUOTE, PRE, RULE }

@Immutable
data class HtmlSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val linkHref: String? = null,
)

@Immutable
data class HtmlBlock(
    val kind: HtmlBlockKind,
    val text: String,
    val spans: List<HtmlSpan> = emptyList(),
)

@Immutable
data class HtmlDocument(
    val title: String,
    val blocks: List<HtmlBlock>,
    val truncated: Boolean = false,
)

@Immutable
data class HtmlViewerState(
    val path: String = "",
    val name: String = "",
    val isDocx: Boolean = false,
    val document: HtmlDocument? = null,
    val searchActive: Boolean = false,
    val searchQuery: String = "",
    val textScale: Float = 1f,
    val selectedHref: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

object HtmlFormats {
    private val HTML_EXT = setOf("html", "htm", "xhtml")

    fun isHtmlFilename(filename: String): Boolean {
        val dot = filename.lastIndexOf('.')
        if (dot <= 0 || dot == filename.length - 1) return false
        return HTML_EXT.contains(filename.substring(dot + 1).lowercase())
    }

    fun isDocxFilename(filename: String): Boolean =
        filename.substringAfterLast('.', "").equals("docx", ignoreCase = true) && filename.contains('.')

    fun isDocumentFilename(filename: String): Boolean = isHtmlFilename(filename) || isDocxFilename(filename)
}

object HtmlWireParser {
    private const val MAGIC = 0x4C464854
    private const val STYLE_BOLD = 1
    private const val STYLE_ITALIC = 2
    private const val STYLE_CODE = 4
    private const val STYLE_LINK = 8

    /** Decodes Zig core ops.parse_html binary output into UTF-16 char-indexed [HtmlDocument]. */
    fun parse(bytes: ByteArray): HtmlDocument? {
        if (bytes.size < 14) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bb.int != MAGIC) return null
        val blockCount = bb.int
        val flags = bb.int
        val titleLen = bb.short.toInt() and 0xFFFF
        if (bb.remaining() < titleLen) return null
        val title = readUtf8(bb, titleLen)

        val blocks = ArrayList<HtmlBlock>(blockCount.coerceIn(0, 4096))
        for (idx in 0 until blockCount) {
            if (bb.remaining() < 7) break
            val kindOrd = bb.get().toInt() and 0xFF
            val spanCount = bb.short.toInt() and 0xFFFF
            val textLen = bb.int
            if (textLen < 0 || bb.remaining() < textLen) break
            val rawText = ByteArray(textLen)
            if (textLen > 0) bb.get(rawText)
            val text = rawText.decodeToString()
            val byteToChar = buildUtf8ToUtf16Map(rawText)

            val spans = ArrayList<HtmlSpan>(spanCount.coerceIn(0, 512))
            for (s in 0 until spanCount) {
                if (bb.remaining() < 9) break
                val startByte = bb.int.coerceIn(0, textLen)
                val endByte = bb.int.coerceIn(startByte, textLen)
                val style = bb.get().toInt() and 0xFF
                var href: String? = null
                if ((style and STYLE_LINK) != 0) {
                    if (bb.remaining() < 2) break
                    val hrefLen = bb.short.toInt() and 0xFFFF
                    if (bb.remaining() < hrefLen) break
                    href = if (hrefLen > 0) readUtf8(bb, hrefLen) else ""
                }
                val startChar = byteToChar[startByte].coerceIn(0, text.length)
                val endChar = byteToChar[endByte].coerceIn(startChar, text.length)
                if (endChar > startChar) {
                    spans.add(
                        HtmlSpan(
                            start = startChar,
                            end = endChar,
                            bold = (style and STYLE_BOLD) != 0,
                            italic = (style and STYLE_ITALIC) != 0,
                            code = (style and STYLE_CODE) != 0,
                            linkHref = href,
                        ),
                    )
                }
            }
            val kind = HtmlBlockKind.entries.getOrElse(kindOrd) { HtmlBlockKind.PARAGRAPH }
            blocks.add(HtmlBlock(kind = kind, text = text, spans = spans))
        }
        return HtmlDocument(title = title, blocks = blocks, truncated = (flags and 1) != 0)
    }

    private fun readUtf8(bb: ByteBuffer, len: Int): String {
        if (len <= 0) return ""
        val buf = ByteArray(len)
        bb.get(buf)
        return buf.decodeToString()
    }

    private fun buildUtf8ToUtf16Map(utf8: ByteArray): IntArray {
        val map = IntArray(utf8.size + 1)
        var i = 0
        var c = 0
        while (i < utf8.size) {
            map[i] = c
            val b = utf8[i].toInt() and 0xFF
            val seqLen = when {
                b < 0x80 -> 1
                (b and 0xE0) == 0xC0 -> 2
                (b and 0xF0) == 0xE0 -> 3
                (b and 0xF8) == 0xF0 -> 4
                else -> 1
            }.coerceAtMost(utf8.size - i)
            val utf16Units = if (seqLen == 4) 2 else 1
            for (k in 1 until seqLen) map[i + k] = c
            i += seqLen
            c += utf16Units
        }
        map[utf8.size] = c
        return map
    }
}
