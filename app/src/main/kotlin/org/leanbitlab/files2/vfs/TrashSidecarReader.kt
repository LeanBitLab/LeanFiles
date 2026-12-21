package org.leanbitlab.files2.vfs

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class TrashSidecar(
    val version: Int,
    val flags: Int,
    val id: Long,
    val deletedAt: Long,
    val origMtime: Long,
    val size: Long,
    val stDev: Long,
    val mode: Int,
    val origPath: String,
    val crc32c: Int,
)

object TrashSidecarReader {
    private val CRC32C_TABLE = IntArray(256) { i ->
        var c = i
        for (j in 0 until 8) {
            c = if ((c and 1) != 0) (c ushr 1) xor 0x82F63B78.toInt() else c ushr 1
        }
        c
    }

    fun crc32c(data: ByteArray, length: Int): Int {
        var crc = -1
        for (i in 0 until length) {
            val b = data[i].toInt() and 0xFF
            crc = (crc ushr 8) xor CRC32C_TABLE[(crc xor b) and 0xFF]
        }
        return crc.inv()
    }

    fun parseSidecar(bytes: ByteArray): TrashSidecar? {
        if (bytes.size < 60) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4)
        buf.get(magic)
        if (!magic.contentEquals("LFTR".encodeToByteArray())) return null

        val version = buf.short.toInt() and 0xFFFF
        val flags = buf.short.toInt() and 0xFFFF
        val id = buf.long
        val deletedAt = buf.long
        val origMtime = buf.long
        val size = buf.long
        val stDev = buf.long
        val mode = buf.int
        val pathLen = buf.int

        if (pathLen < 0 || pathLen > bytes.size - 60) return null
        val pathBytes = ByteArray(pathLen)
        buf.get(pathBytes)
        val expectedCrc = buf.int

        val computedCrc = crc32c(bytes, 56 + pathLen)
        if (expectedCrc != computedCrc) return null

        return TrashSidecar(
            version = version,
            flags = flags,
            id = id,
            deletedAt = deletedAt,
            origMtime = origMtime,
            size = size,
            stDev = stDev,
            mode = mode,
            origPath = pathBytes.decodeToString(),
            crc32c = expectedCrc,
        )
    }

    fun scanTrashDir(trashDir: File): List<TrashSidecar> {
        val files = trashDir.listFiles() ?: return emptyList()
        val sidecars = ArrayList<TrashSidecar>()
        for (f in files) {
            if (f.isFile && f.name.endsWith(".lftrash")) {
                val prefix = f.name.removeSuffix(".lftrash")
                val payload = File(trashDir, "$prefix.payload")
                if (!payload.exists()) continue
                val bytes = runCatching { f.readBytes() }.getOrNull() ?: continue
                val parsed = parseSidecar(bytes) ?: continue
                sidecars.add(parsed)
            }
        }
        return sidecars
    }
}
