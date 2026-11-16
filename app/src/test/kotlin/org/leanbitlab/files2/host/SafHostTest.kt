package org.leanbitlab.files2.host

import android.database.MatrixCursor
import android.provider.DocumentsContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafHostTest {

    @Test
    fun testErrorBufferMatchesSpec() {
        val err = SafHost.createErrorBuffer()
        assertEquals(16, err.size)
        val buf = ByteBuffer.wrap(err).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(SafHost.MAGIC, buf.getInt(0))
        assertEquals(0, buf.getInt(4)) // count
        assertEquals(1, buf.getInt(8)) // reserved / error flag
        assertEquals(16, buf.getInt(12)) // total_bytes
    }

    @Test
    fun testPackCursorMatchesWireFormat() {
        val cursor = MatrixCursor(SafHost.PROJECTION)
        cursor.addRow(arrayOf(
            "primary:DCIM",
            "DCIM",
            DocumentsContract.Document.MIME_TYPE_DIR,
            0L,
            1609459200000L,
            DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE
        ))
        cursor.addRow(arrayOf(
            "primary:document.pdf",
            "document.pdf",
            "application/pdf",
            1048576L,
            1609459200000L,
            0
        ))
        cursor.addRow(arrayOf(
            "primary:.hidden_file",
            ".hidden_file",
            "text/plain",
            2048L,
            1609459200000L,
            0
        ))

        val packed = SafHost.packCursor(cursor)
        assertTrue(packed.size > SafHost.HEADER_BYTES)

        val buf = ByteBuffer.wrap(packed).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(SafHost.MAGIC, buf.getInt(0))
        assertEquals(3, buf.getInt(4)) // 3 entries
        assertEquals(0, buf.getInt(8)) // reserved = 0
        assertEquals(packed.size, buf.getInt(12)) // total_bytes matches length

        // Read first entry
        var offset = 16
        val dLen1 = buf.getShort(offset).toInt() and 0xFFFF
        offset += 2
        val docId1 = String(packed, offset, dLen1)
        offset += dLen1
        assertEquals("primary:DCIM", docId1)

        val nLen1 = buf.getShort(offset).toInt() and 0xFFFF
        offset += 2
        val name1 = String(packed, offset, nLen1)
        offset += nLen1
        assertEquals("DCIM", name1)

        val mLen1 = buf.getShort(offset).toInt() and 0xFFFF
        offset += 2
        val mime1 = String(packed, offset, mLen1)
        offset += mLen1
        assertEquals(DocumentsContract.Document.MIME_TYPE_DIR, mime1)

        val flags1 = buf.getInt(offset)
        offset += 4
        assertTrue("is_dir bit 0 must be set for directory", (flags1 and 1) != 0)

        val size1 = buf.getLong(offset)
        offset += 8
        assertEquals(0L, size1)

        val mtime1 = buf.getLong(offset)
        offset += 8
        assertEquals(1609459200000L, mtime1)
    }
}
