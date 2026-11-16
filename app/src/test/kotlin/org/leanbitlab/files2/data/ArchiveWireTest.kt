package org.leanbitlab.files2.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.data.model.ArchiveCompressionLevel
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.data.model.ArchiveWireParser
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ArchiveWireTest {

    @Test
    fun parseListResult_validTwoEntries_parsesCorrectly() {
        val path1 = "docs/readme.txt"
        val path2 = "images/"
        val p1Bytes = path1.toByteArray(Charsets.UTF_8)
        val p2Bytes = path2.toByteArray(Charsets.UTF_8)

        val totalLen = 4 + (32 + p1Bytes.size) + (32 + p2Bytes.size)
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)

        // Count = 2
        buf.putInt(2)

        // Entry 1: file
        buf.putLong(1024L) // size
        buf.putLong(512L) // compSize
        buf.putLong(1763300000L) // mtimeSec
        buf.putInt(0) // isDir = false
        buf.putInt(p1Bytes.size)
        buf.put(p1Bytes)

        // Entry 2: directory
        buf.putLong(0L) // size
        buf.putLong(0L) // compSize
        buf.putLong(1763300010L) // mtimeSec
        buf.putInt(1) // isDir = true
        buf.putInt(p2Bytes.size)
        buf.put(p2Bytes)

        val result = ArchiveWireParser.parseListResult(buf.array(), totalLen)
        assertEquals(2, result.entries.size)
        assertEquals(1024L, result.totalUncompressedBytes)
        assertEquals(512L, result.totalCompressedBytes)

        val e1 = result.entries[0]
        assertEquals("docs/readme.txt", e1.path)
        assertEquals(1024L, e1.size)
        assertEquals(512L, e1.compressedSize)
        assertEquals(1763300000L, e1.mtimeSec)
        assertFalse(e1.isDirectory)

        val e2 = result.entries[1]
        assertEquals("images/", e2.path)
        assertEquals(0L, e2.size)
        assertEquals(0L, e2.compressedSize)
        assertEquals(1763300010L, e2.mtimeSec)
        assertTrue(e2.isDirectory)
    }

    @Test
    fun parseListResult_truncatedBuffer_returnsPartialSafely() {
        val buf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(5) // claim 5 entries but provide only 16 bytes
        buf.putLong(100L)
        buf.putLong(50L)

        val result = ArchiveWireParser.parseListResult(buf.array(), 20)
        assertTrue(result.entries.isEmpty())
        assertEquals(0L, result.totalUncompressedBytes)
    }

    @Test
    fun parseProgress_validSlab_extractsAllMetricsAndSnippet() {
        val slab = ByteArray(64)
        val buf = ByteBuffer.wrap(slab).order(ByteOrder.LITTLE_ENDIAN)
        buf.putLong(5000L) // transferred
        buf.putLong(10000L) // total
        buf.putLong(2500L) // rate
        buf.putInt(2) // eta
        buf.putInt(2) // status = RUNNING
        buf.putInt(42) // processed entries

        // Snippet at offset 36
        val snippet = "sub/file.png"
        val snippetBytes = snippet.toByteArray(Charsets.UTF_8)
        System.arraycopy(snippetBytes, 0, slab, 36, snippetBytes.size)

        val prog = ArchiveWireParser.parseProgress(slab)
        assertEquals(5000L, prog.transferredBytes)
        assertEquals(10000L, prog.totalBytes)
        assertEquals(2500L, prog.holtRate)
        assertEquals(2L, prog.holtEta)
        assertEquals(2, prog.status)
        assertEquals(42, prog.processedEntries)
        assertEquals("sub/file.png", prog.currentEntry)
    }

    @Test
    fun archiveFormat_extensionDetection_mapsCorrectly() {
        assertEquals(ArchiveFormat.ZIP, ArchiveFormat.fromPath("test.zip"))
        assertEquals(ArchiveFormat.TAR, ArchiveFormat.fromPath("test.tar"))
        assertEquals(ArchiveFormat.TAR_GZ, ArchiveFormat.fromPath("test.tar.gz"))
        assertEquals(ArchiveFormat.TAR_GZ, ArchiveFormat.fromPath("test.tgz"))
        assertEquals(ArchiveFormat.TAR_XZ, ArchiveFormat.fromPath("test.tar.xz"))
        assertEquals(ArchiveFormat.TAR_XZ, ArchiveFormat.fromPath("test.txz"))
        assertNull(ArchiveFormat.fromPath("test.7z"))
    }

    @Test
    fun archiveCompressionLevel_levelMapping_mapsExpectedRanges() {
        assertEquals(ArchiveCompressionLevel.STORE, ArchiveCompressionLevel.fromLevel(0))
        assertEquals(ArchiveCompressionLevel.FAST, ArchiveCompressionLevel.fromLevel(1))
        assertEquals(ArchiveCompressionLevel.FAST, ArchiveCompressionLevel.fromLevel(3))
        assertEquals(ArchiveCompressionLevel.DEFAULT, ArchiveCompressionLevel.fromLevel(6))
        assertEquals(ArchiveCompressionLevel.BEST, ArchiveCompressionLevel.fromLevel(9))
    }
}
