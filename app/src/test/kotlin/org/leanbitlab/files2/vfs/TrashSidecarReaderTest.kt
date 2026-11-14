package org.leanbitlab.files2.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TrashSidecarReaderTest {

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

    private fun crc32c(data: ByteArray, length: Int): Int {
        var crc = -1
        for (i in 0 until length) {
            val b = data[i].toInt() and 0xFF
            crc = (crc ushr 8) xor CRC32C_TABLE[(crc xor b) and 0xFF]
        }
        return crc.inv()
    }

    private fun parseSidecar(bytes: ByteArray): TrashSidecar {
        assertTrue("Sidecar too small", bytes.size >= 60)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4)
        buf.get(magic)
        assertEquals("LFTR", magic.decodeToString())

        val version = buf.short.toInt() and 0xFFFF
        val flags = buf.short.toInt() and 0xFFFF
        val id = buf.long
        val deletedAt = buf.long
        val origMtime = buf.long
        val size = buf.long
        val stDev = buf.long
        val mode = buf.int
        val pathLen = buf.int

        assertTrue("Invalid pathLen", bytes.size >= 56 + pathLen + 4)
        val pathBytes = ByteArray(pathLen)
        buf.get(pathBytes)
        val expectedCrc = buf.int

        val computedCrc = crc32c(bytes, 56 + pathLen)
        assertEquals("CRC32C checksum mismatch", expectedCrc, computedCrc)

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

    @Test
    fun parseSyntheticSidecar_validatesHeaderAndCrc() {
        val path = "/storage/emulated/0/Download/report.pdf"
        val pathBytes = path.encodeToByteArray()
        val totalLen = 56 + pathBytes.size + 4

        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("LFTR".encodeToByteArray())
        buf.putShort(1.toShort())
        buf.putShort(0.toShort())
        buf.putLong(0x123456789abcdef0L)
        buf.putLong(1762900000000L)
        buf.putLong(1762800000000L)
        buf.putLong(1048576L)
        buf.putLong(42L)
        buf.putInt(0b1000000110100100) // 0o100644
        buf.putInt(pathBytes.size)
        buf.put(pathBytes)

        val dataToHash = buf.array()
        val checksum = crc32c(dataToHash, 56 + pathBytes.size)
        buf.putInt(checksum)

        val sidecar = parseSidecar(buf.array())
        assertEquals(1, sidecar.version)
        assertEquals(0, sidecar.flags)
        assertEquals(0x123456789abcdef0L, sidecar.id)
        assertEquals(1048576L, sidecar.size)
        assertEquals(42L, sidecar.stDev)
        assertEquals(path, sidecar.origPath)
        assertEquals(checksum, sidecar.crc32c)
    }

    companion object {
        private val CRC32C_TABLE = IntArray(256) { i ->
            var c = i
            for (j in 0 until 8) {
                c = if ((c and 1) != 0) {
                    (c ushr 1) xor 0x82F63B78.toInt()
                } else {
                    c ushr 1
                }
            }
            c
        }
    }
}
