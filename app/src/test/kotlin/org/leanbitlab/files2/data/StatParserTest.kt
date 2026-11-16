package org.leanbitlab.files2.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.data.model.StatParser
import java.nio.ByteBuffer
import java.nio.ByteOrder

class StatParserTest {

    @Test
    fun parse_validHeaderAndStrings_extractsAllFields() {
        val mode = "0644"
        val symlink = "/target/symlink"
        val mime = "application/pdf"

        val modeBytes = mode.toByteArray(Charsets.UTF_8)
        val symlinkBytes = symlink.toByteArray(Charsets.UTF_8)
        val mimeBytes = mime.toByteArray(Charsets.UTF_8)

        val totalLen = 56 + 2 + modeBytes.size + 2 + symlinkBytes.size + 2 + mimeBytes.size
        val payload = ByteArray(totalLen)
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)

        // Header
        buf.putInt(0x53544154) // Magic
        buf.putInt(0b101) // Flags: is_symlink (1), has_exif (4)
        buf.putLong(12345678L) // size
        buf.putLong(12350000L) // allocated bytes
        buf.putInt(1001) // uid
        buf.putInt(1002) // gid
        buf.putLong(1763300010L) // mtime
        buf.putLong(1763300020L) // atime
        buf.putLong(1763300030L) // ctime

        // Variable strings
        buf.putShort(modeBytes.size.toShort())
        buf.put(modeBytes)
        buf.putShort(symlinkBytes.size.toShort())
        buf.put(symlinkBytes)
        buf.putShort(mimeBytes.size.toShort())
        buf.put(mimeBytes)

        val props = StatParser.parse("/storage/report.pdf", payload)

        assertEquals("report.pdf", props.displayName)
        assertEquals("/storage/report.pdf", props.path)
        assertTrue(props.isSymlink)
        assertFalse(props.isDir)
        assertTrue(props.hasExif)
        assertEquals(12345678L, props.sizeBytes)
        assertEquals(12350000L, props.allocatedBytes)
        assertEquals(1001, props.uid)
        assertEquals(1002, props.gid)
        assertEquals(1763300010L, props.mtimeSec)
        assertEquals(1763300020L, props.atimeSec)
        assertEquals(1763300030L, props.ctimeSec)
        assertEquals("0644", props.modeOctal)
        assertEquals("/target/symlink", props.symlinkTarget)
        assertEquals("application/pdf", props.mimeType)
        assertFalse(props.isSaf)
    }

    @Test
    fun parse_invalidMagic_throwsIllegalArgumentException() {
        val payload = ByteArray(64)
        assertThrows(IllegalArgumentException::class.java) {
            StatParser.parse("/test", payload)
        }
    }

    @Test
    fun parse_truncatedPayload_throwsIllegalArgumentException() {
        val payload = ByteArray(32)
        assertThrows(IllegalArgumentException::class.java) {
            StatParser.parse("/test", payload)
        }
    }

    @Test
    fun parseDirStats_extractsCountsCorrectly() {
        val payload = ByteArray(24)
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        buf.putLong(9876543210L) // total_bytes
        buf.putLong(4321L) // file_count
        buf.putLong(123L) // dir_count

        val stats = StatParser.parseDirStats(payload)
        assertEquals(9876543210L, stats.totalBytes)
        assertEquals(4321L, stats.fileCount)
        assertEquals(123L, stats.dirCount)
    }

    @Test
    fun formatHex_formats32BytesTo64HexChars() {
        val bytes = ByteArray(32) { it.toByte() }
        val hex = StatParser.formatHex(bytes)
        assertEquals(64, hex.length)
        assertEquals("000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f", hex)
    }
}
