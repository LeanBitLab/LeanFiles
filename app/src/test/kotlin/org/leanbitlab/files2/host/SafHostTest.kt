package org.leanbitlab.files2.host

import android.database.MatrixCursor
import org.robolectric.Robolectric
import androidx.test.core.app.ApplicationProvider
import android.net.Uri
import android.database.Cursor
import android.content.Context
import android.content.ContentValues
import android.content.ContentProvider
import android.provider.DocumentsContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.leanbitlab.files2.ui.state.PathCrumbBuilder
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

    private fun row(id: String, name: String, mime: String, flags: Int) = arrayOf<Any>(id, name, mime, 1L, 0L, flags)

    @Test
    fun thumbnailFlagDoesNotMarkAFileAsFolder() {
        val cursor = MatrixCursor(SafHost.PROJECTION)
        cursor.addRow(row("a", "a.jpg", "image/jpeg", DocumentsContract.Document.FLAG_SUPPORTS_THUMBNAIL))
        val packed = SafHost.packCursor(cursor)
        val flagsAt = SafHost.HEADER_BYTES + 2 + 1 + 2 + "a.jpg".length + 2 + "image/jpeg".length
        assertEquals(0, ByteBuffer.wrap(packed).order(ByteOrder.LITTLE_ENDIAN).getInt(flagsAt) and 1)
    }

    class TreeProvider : ContentProvider() {
        private val children = mapOf("root" to ("Sub" to "id-sub"), "id-sub" to ("a b.txt" to "id-file"))
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
            val cursor = MatrixCursor(SafHost.PROJECTION)
            val parent = uri.pathSegments[uri.pathSegments.size - 2]
            children[parent]?.let { (name, id) -> cursor.addRow(arrayOf<Any>(id, name, "x", 0L, 0L, 0)) }
            return cursor
        }
        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    @Test
    fun treePathResolvesNamesToDocumentIds() {
        Robolectric.setupContentProvider(TreeProvider::class.java, "test.docs")
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        val tree = "saf:content://test.docs/tree/root"
        assertEquals("root", SafHost.resolve(resolver, tree)?.second)
        assertEquals("id-sub", SafHost.resolve(resolver, "$tree/Sub")?.second)
        assertEquals("id-file", DocumentsContract.getDocumentId(SafHost.documentUri("$tree/Sub/a b.txt")))
        assertEquals(null, SafHost.resolve(resolver, "$tree/Missing"))
    }

    @Test
    fun onlyFoldersOnDeviceStorageHaveAPlainPath() {
        val root = android.os.Environment.getExternalStorageDirectory().path
        val tree = "content://com.android.externalstorage.documents/tree"
        val expected = mapOf(
            "/storage/emulated/0/a" to "/storage/emulated/0/a",
            "saf:$tree/primary%3A" to root,
            "saf:$tree/primary%3A/a.txt" to "$root/a.txt",
            "$tree/primary%3AMy%20Files%2FWork/100%25 a:b.txt" to "$root/My Files/Work/100%25 a:b.txt",
            "saf:$tree/home%3ANotes/a" to "$root/Documents/Notes/a",
            "saf:$tree/1A2B-3C4D%3AMusic/sub/a" to "/storage/1A2B-3C4D/Music/sub/a",
            "saf:$tree/..%3Aa/b" to null,
            "saf:$tree/primary/b" to null,
            "saf:content://com.cloud.documents/tree/primary%3Aa/b" to null,
            "content://media/external/file/1" to null,
        )
        for ((path, plain) in expected) assertEquals(path, plain, SafHost.plainPath(path))
    }

    @Test
    fun pickedFolderPathsBuildNamedCrumbs() {
        val path = "saf:content://test.docs/tree/primary%3ADocuments/Work/Old".encodeToByteArray()
        val crumbs = PathCrumbBuilder.buildCrumbs(path, "/storage/emulated/0".encodeToByteArray())
        assertEquals(listOf("Documents", "Work", "Old"), crumbs.map { it.label })
        assertEquals("saf:content://test.docs/tree/primary%3ADocuments/Work", crumbs[1].pathBytes.decodeToString())
    }
}
