package org.leanbitlab.files2.data.model

/** One scanned directory. Filled during the walk, then read-only; children sorted by [bytes] descending. */
class DirNode(val name: String, val path: String, val parent: DirNode?) {
    var bytes: Long = 0
        internal set
    /** Bytes and count of regular files directly inside this directory. */
    var fileBytes: Long = 0
        internal set
    var fileCount: Int = 0
        internal set
    val children: MutableList<DirNode> = ArrayList()
}

data class SizedFile(val path: String, val bytes: Long) {
    val name: String get() = path.substringAfterLast('/')
}

enum class FileCategory(val label: String) {
    IMAGES("IMAGES"), VIDEO("VIDEO"), AUDIO("AUDIO"), DOCUMENTS("DOCUMENTS"),
    ARCHIVES("ARCHIVES"), APPS("APPS"), CODE("CODE & TEXT"), OTHER("OTHER");

    companion object {
        fun of(name: String): FileCategory {
            val dot = name.lastIndexOf('.')
            if (dot <= 0 || dot == name.length - 1) return OTHER
            return when (name.substring(dot + 1).lowercase()) {
                "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "svg", "dng", "raw", "avif" -> IMAGES
                "mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v", "ts", "flv", "wmv" -> VIDEO
                "mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "amr", "wma", "mid" -> AUDIO
                "pdf", "doc", "docx", "odt", "xls", "xlsx", "ods", "ppt", "pptx", "odp", "epub", "rtf" -> DOCUMENTS
                "zip", "tar", "gz", "tgz", "xz", "7z", "rar", "zst", "bz2" -> ARCHIVES
                "apk", "apks", "xapk", "aab", "obb" -> APPS
                "txt", "md", "json", "xml", "csv", "log", "kt", "java", "py", "js", "ts", "html", "css", "c", "h", "zig", "sh", "yaml", "yml", "toml", "ini" -> CODE
                else -> OTHER
            }
        }
    }
}

data class CategoryTotal(val category: FileCategory, val bytes: Long, val count: Int)

/**
 * Result of one walk. [sizeGroups] holds only sizes shared by 2+ files at or above the
 * duplicate threshold: the input to the duplicate funnel.
 */
class ScanResult(
    val root: DirNode,
    val largest: List<SizedFile>,
    val categories: List<CategoryTotal>,
    val totalFiles: Int,
    val totalBytes: Long,
    val skipped: Int,
    val sizeGroups: Map<Long, List<String>>,
)

data class DupeGroup(val bytes: Long, val paths: List<String>)

/** Files left after each funnel stage: same size, same first 4 KiB, same last 4 KiB, same SHA-256. */
data class DupeFunnel(
    val sameSize: Int,
    val sameHead: Int,
    val sameTail: Int,
    val sameHash: Int,
    val groups: List<DupeGroup>,
) {
    val reclaimable: Long get() = groups.sumOf { it.bytes * (it.paths.size - 1) }
}
