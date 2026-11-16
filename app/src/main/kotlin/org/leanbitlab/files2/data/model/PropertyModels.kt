package org.leanbitlab.files2.data.model

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class FileProperties(
    val path: String,
    val displayName: String,
    val isDir: Boolean,
    val isSymlink: Boolean,
    val hasExif: Boolean,
    val sizeBytes: Long,
    val allocatedBytes: Long,
    val uid: Int,
    val gid: Int,
    val mtimeSec: Long,
    val atimeSec: Long,
    val ctimeSec: Long,
    val modeOctal: String,
    val symlinkTarget: String,
    val mimeType: String,
    val isSaf: Boolean = false,
)

data class DirectoryStats(
    val totalBytes: Long,
    val fileCount: Long,
    val dirCount: Long,
)

data class ExifSummary(
    val cameraModel: String? = null,
    val dimensions: String? = null,
    val dateTime: String? = null,
    val iso: String? = null,
    val exposureTime: String? = null,
    val fNumber: String? = null,
    val focalLength: String? = null,
    val gpsCoordinates: String? = null,
) {
    val isEmpty: Boolean
        get() = cameraModel == null && dimensions == null && dateTime == null &&
            iso == null && exposureTime == null && fNumber == null &&
            focalLength == null && gpsCoordinates == null
}

object StatParser {
    const val STAT_MAGIC: Int = 0x53544154

    fun parse(path: String, payload: ByteArray): FileProperties {
        require(payload.size >= 56) { "Payload too small for stat header: ${payload.size}" }
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.getInt(0)
        require(magic == STAT_MAGIC) { "Invalid stat magic: 0x${magic.toString(16)}" }

        val flags = buf.getInt(4)
        val isSymlink = (flags and (1 shl 0)) != 0
        val isDir = (flags and (1 shl 1)) != 0
        val hasExif = (flags and (1 shl 2)) != 0
        val sizeBytes = buf.getLong(8)
        val allocatedBytes = buf.getLong(16)
        val uid = buf.getInt(24)
        val gid = buf.getInt(28)
        val mtimeSec = buf.getLong(32)
        val atimeSec = buf.getLong(40)
        val ctimeSec = buf.getLong(48)

        var off = 56
        require(payload.size >= off + 2) { "Truncated mode length" }
        val modeLen = buf.getShort(off).toInt() and 0xFFFF
        off += 2
        require(payload.size >= off + modeLen) { "Truncated mode string" }
        val modeOctal = String(payload, off, modeLen, Charsets.UTF_8)
        off += modeLen

        require(payload.size >= off + 2) { "Truncated symlink length" }
        val symlinkLen = buf.getShort(off).toInt() and 0xFFFF
        off += 2
        require(payload.size >= off + symlinkLen) { "Truncated symlink target" }
        val symlinkTarget = String(payload, off, symlinkLen, Charsets.UTF_8)
        off += symlinkLen

        require(payload.size >= off + 2) { "Truncated mime length" }
        val mimeLen = buf.getShort(off).toInt() and 0xFFFF
        off += 2
        require(payload.size >= off + mimeLen) { "Truncated mime string" }
        val mimeType = String(payload, off, mimeLen, Charsets.UTF_8)

        val name = File(path).name.ifEmpty { path }
        return FileProperties(
            path = path,
            displayName = name,
            isDir = isDir,
            isSymlink = isSymlink,
            hasExif = hasExif,
            sizeBytes = sizeBytes,
            allocatedBytes = allocatedBytes,
            uid = uid,
            gid = gid,
            mtimeSec = mtimeSec,
            atimeSec = atimeSec,
            ctimeSec = ctimeSec,
            modeOctal = modeOctal,
            symlinkTarget = symlinkTarget,
            mimeType = mimeType,
            isSaf = false,
        )
    }

    fun parseDirStats(payload: ByteArray): DirectoryStats {
        require(payload.size >= 24) { "Payload too small for dir stats: ${payload.size}" }
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        return DirectoryStats(
            totalBytes = buf.getLong(0),
            fileCount = buf.getLong(8),
            dirCount = buf.getLong(16),
        )
    }

    fun formatHex(digestBytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val chars = CharArray(digestBytes.size * 2)
        for (i in digestBytes.indices) {
            val v = digestBytes[i].toInt() and 0xFF
            chars[i * 2] = hexChars[v ushr 4]
            chars[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(chars)
    }
}
