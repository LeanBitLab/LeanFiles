package org.leanbitlab.files2.data.model

import androidx.compose.runtime.Immutable

/** One rendered text row. [number] is null for continuation chunks of a long line. */
@Immutable
data class TextLine(val number: Int?, val text: String)

/** Raw bytes of the current page, kept for hex mode so rows are formatted lazily per visible item. */
@Immutable
class TextPageBytes(val bytes: ByteArray, val length: Int)

@Immutable
data class TextViewerState(
    val path: String = "",
    val name: String = "",
    val totalBytes: Long = 0L,
    val pageOffset: Long = 0L,
    val pageLength: Int = 0,
    val firstLine: Int = 1,
    val nextFirstLine: Int = 1,
    val hexMode: Boolean = false,
    val isEditing: Boolean = false,
    val editorText: String = "",
    val isModified: Boolean = false,
    /** Another file waits to open: ask about the unsaved text first. */
    val discardAsked: Boolean = false,
    val lines: List<TextLine> = emptyList(),
    val hexBytes: TextPageBytes? = null,
    val anchorEnd: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
) {
    val canEdit: Boolean get() = !hexMode && totalBytes <= 2 * 1024 * 1024L && error == null
    val hasPrev: Boolean get() = !isEditing && pageOffset > 0L
    val hasNext: Boolean get() = !isEditing && pageOffset + pageLength < totalBytes
    val isPaged: Boolean get() = !isEditing && (hasPrev || hasNext)
}

object TextFormats {
    private val EXTENSIONS = setOf(
        "txt", "text", "md", "markdown", "log", "csv", "tsv", "json", "xml", "html", "htm", "css",
        "yml", "yaml", "toml", "ini", "cfg", "conf", "properties", "env", "sh", "bash", "zsh",
        "py", "kt", "kts", "java", "gradle", "c", "h", "cpp", "hpp", "cc", "rs", "go", "zig",
        "js", "ts", "jsx", "tsx", "sql", "srt", "vtt", "nfo", "diff", "patch", "gitignore",
    )

    /** Known text extensions, plus extensionless names such as README, LICENSE or Makefile. */
    fun isTextFilename(filename: String): Boolean {
        val dot = filename.lastIndexOf('.')
        if (dot < 0) return filename.isNotEmpty()
        if (dot == filename.length - 1) return false
        return EXTENSIONS.contains(filename.substring(dot + 1).lowercase())
    }
}
