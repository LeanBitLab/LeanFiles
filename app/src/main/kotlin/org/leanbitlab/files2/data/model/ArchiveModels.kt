package org.leanbitlab.files2.data.model

import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class ArchiveFormat(
    val code: Int,
    val primaryExtension: String,
    val mimeType: String,
) {
    ZIP(1, ".zip", "application/zip"),
    TAR(2, ".tar", "application/x-tar"),
    TAR_GZ(3, ".tar.gz", "application/gzip"),
    TAR_XZ(4, ".tar.xz", "application/x-xz"),
    SEVEN_Z(5, ".7z", "application/x-7z-compressed");

    companion object {
        fun fromPath(path: String): ArchiveFormat? {
            val lower = path.lowercase()
            return when {
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> TAR_GZ
                lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> TAR_XZ
                lower.endsWith(".zip") -> ZIP
                lower.endsWith(".tar") -> TAR
                lower.endsWith(".7z") -> SEVEN_Z
                else -> null
            }
        }

        fun fromCode(code: Int): ArchiveFormat? {
            return entries.firstOrNull { it.code == code }
        }
    }
}

enum class ArchiveCompressionLevel(val level: Int) {
    STORE(0),
    FAST(1),
    DEFAULT(6),
    BEST(9);

    companion object {
        fun fromLevel(level: Int): ArchiveCompressionLevel {
            return when {
                level <= 0 -> STORE
                level <= 3 -> FAST
                level >= 9 -> BEST
                else -> DEFAULT
            }
        }
    }
}

data class ArchiveEntry(
    val path: String,
    val size: Long,
    val compressedSize: Long,
    val mtimeSec: Long,
    val isDirectory: Boolean,
)

data class ArchiveListResult(
    val entries: List<ArchiveEntry>,
    val totalUncompressedBytes: Long,
    val totalCompressedBytes: Long,
)

data class ArchiveProgress(
    val transferredBytes: Long,
    val totalBytes: Long,
    val holtRate: Long,
    val holtEta: Long,
    val status: Int,
    val processedEntries: Int,
    val currentEntry: String,
)

object ArchiveWireParser {
    const val MAGIC_ARCL: Int = 0x4152434C

    fun parseListResult(buffer: ByteArray, length: Int): ArchiveListResult {
        if (length < 24) return ArchiveListResult(emptyList(), 0L, 0L)
        val bb = ByteBuffer.wrap(buffer, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        val magic = bb.int
        if (magic != MAGIC_ARCL) return ArchiveListResult(emptyList(), 0L, 0L)

        val format = bb.int
        val count = bb.int
        val reserved = bb.int
        val totalUncompressedFromHeader = bb.long
        if (count < 0) return ArchiveListResult(emptyList(), 0L, 0L)

        val entries = ArrayList<ArchiveEntry>(count.coerceAtMost(1024))
        var totalCompressed = 0L

        for (i in 0 until count) {
            if (bb.remaining() < 2) break
            val nameLen = bb.short.toInt() and 0xFFFF
            if (nameLen < 0 || bb.remaining() < nameLen + 28) break
            val pathBytes = ByteArray(nameLen)
            bb.get(pathBytes)
            val entryPath = String(pathBytes, Charsets.UTF_8)

            val uncompSize = bb.long
            val compSize = bb.long
            val mtimeSec = bb.long
            val flags = bb.int
            val isDir = (flags and 1) != 0 || entryPath.endsWith('/') || entryPath.endsWith('\\')

            entries.add(
                ArchiveEntry(
                    path = entryPath,
                    size = uncompSize,
                    compressedSize = compSize,
                    mtimeSec = mtimeSec,
                    isDirectory = isDir,
                ),
            )
            totalCompressed += compSize
        }

        val totalUncomp = if (totalUncompressedFromHeader > 0L) totalUncompressedFromHeader else entries.sumOf { it.size }
        return ArchiveListResult(
            entries = entries,
            totalUncompressedBytes = totalUncomp,
            totalCompressedBytes = totalCompressed,
        )
    }

    fun parseProgress(slab: ByteArray): ArchiveProgress {
        if (slab.len() < 36) {
            return ArchiveProgress(0L, 0L, 0L, 0L, 0, 0, "")
        }
        val bb = ByteBuffer.wrap(slab).order(ByteOrder.LITTLE_ENDIAN)
        val transferred = bb.long
        val total = bb.long
        val rate = bb.long
        val eta = bb.int.toLong()
        val status = bb.int
        val processed = bb.int

        var snippet = ""
        if (slab.size >= 64) {
            val snippetBytes = slab.copyOfRange(36, 64)
            val nullIdx = snippetBytes.indexOf(0.toByte())
            val end = if (nullIdx >= 0) nullIdx else snippetBytes.size
            snippet = String(snippetBytes, 0, end, Charsets.UTF_8)
        }

        return ArchiveProgress(
            transferredBytes = transferred,
            totalBytes = total,
            holtRate = rate,
            holtEta = eta,
            status = status,
            processedEntries = processed,
            currentEntry = snippet,
        )
    }

    private fun ByteArray.len(): Int = this.size
}
