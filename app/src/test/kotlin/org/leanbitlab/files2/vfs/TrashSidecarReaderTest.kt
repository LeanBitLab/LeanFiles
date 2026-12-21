package org.leanbitlab.files2.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TrashSidecarReaderTest {

    @Test
    fun parseRealSampleFromPhone() {
        val bytes = byteArrayOf(
            76, 70, 84, 82, 1, 0, 0, 0, -87, -47, 55, -112, 10, -126, 14, 59, 72, -53, 74, -38, -95, 1, 0, 0, -2, -56, 74, -38, -95, 1, 0, 0, 5, 0, 0, 0, 0, 0, 0, 0, 119, 0, 0, 0, 0, 0, 0, 0, -80, -127, 0, 0, 34, 0, 0, 0, 47, 115, 116, 111, 114, 97, 103, 101, 47, 101, 109, 117, 108, 97, 116, 101, 100, 47, 48, 47, 116, 101, 115, 116, 95, 100, 101, 98, 117, 103, 46, 116, 120, 116, 27, 126, 117, -75
        )
        val sidecar = TrashSidecarReader.parseSidecar(bytes)
        assertNotNull("Sidecar should not be null", sidecar)
        assertEquals("/storage/emulated/0/test_debug.txt", sidecar?.origPath)
    }

    @Test
    fun scanTrashDir_recoversValidSidecarWithPayload() {
        val tempDir = File("/tmp/test_trash_scan_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val sidecarFile = File(tempDir, "0000000000000001.lftrash")
            val payloadFile = File(tempDir, "0000000000000001.payload")
            payloadFile.writeText("payload content")

            val path = "/sdcard/test.txt"
            val pathBytes = path.encodeToByteArray()
            val totalLen = 56 + pathBytes.size + 4
            val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
            buf.put("LFTR".encodeToByteArray())
            buf.putShort(1.toShort())
            buf.putShort(0.toShort())
            buf.putLong(1L)
            buf.putLong(1000L)
            buf.putLong(1000L)
            buf.putLong(15L)
            buf.putLong(1L)
            buf.putInt(0x81a4)
            buf.putInt(pathBytes.size)
            buf.put(pathBytes)
            val checksum = TrashSidecarReader.crc32c(buf.array(), 56 + pathBytes.size)
            buf.putInt(checksum)
            sidecarFile.writeBytes(buf.array())

            val recovered = TrashSidecarReader.scanTrashDir(tempDir)
            assertEquals(1, recovered.size)
            assertEquals(1L, recovered[0].id)
            assertEquals(path, recovered[0].origPath)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun negativePathLengthIsRejected() {
        val bytes = java.nio.ByteBuffer.allocate(64).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        bytes.put("LFTR".toByteArray()).position(56 - 4)
        bytes.putInt(-1)
        org.junit.Assert.assertNull(TrashSidecarReader.parseSidecar(bytes.array()))
    }
}
