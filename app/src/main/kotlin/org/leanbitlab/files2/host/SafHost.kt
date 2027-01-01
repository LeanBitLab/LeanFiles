package org.leanbitlab.files2.host

import java.util.concurrent.ConcurrentHashMap
import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object SafHost {
    const val MAGIC: Int = 0x53414643 // "SAFC"
    const val HEADER_BYTES: Int = 16
    const val MAX_ENTRIES: Int = 16384
    const val KIND_SAF_LIST: Int = 1

    val PROJECTION = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        DocumentsContract.Document.COLUMN_FLAGS,
    )

    // Paths read "saf:<treeUri>/name/name"; providers address folders by document id, not by name.
    private val VOLUME_ID = Regex("[0-9A-Fa-f-]+")
    private val docIds = ConcurrentHashMap<String, String>()
    @Volatile private var resolver: ContentResolver? = null

    /** Tree URI and document id of a "saf:" tree path, or null for anything else. */
    fun resolve(contentResolver: ContentResolver, path: String): Pair<Uri, String>? {
        resolver = contentResolver
        val raw = path.removePrefix("saf:")
        val marker = raw.indexOf("/tree/")
        if (marker < 0) return null
        val end = raw.indexOf('/', marker + "/tree/".length).let { if (it < 0) raw.length else it }
        val tree = Uri.parse(raw.substring(0, end))
        var docId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        var key = raw.substring(0, end)
        for (name in raw.substring(end).split('/').filter { it.isNotEmpty() }) {
            key = "$key/$name"
            docId = docIds[key] ?: childId(contentResolver, tree, docId, name)?.also { docIds[key] = it } ?: return null
        }
        return tree to docId
    }

    /** The URI to open for [path]; a path that is not a tree path is parsed as it is. */
    fun documentUri(path: String): Uri {
        val found = if (path.startsWith("saf:")) resolver?.let { resolve(it, path) } else null
        return found?.let { DocumentsContract.buildDocumentUriUsingTree(it.first, it.second) }
            ?: Uri.parse(path.removePrefix("saf:"))
    }

    /**
     * The plain path of a "saf:" path in a folder picked on internal storage or an SD card.
     * Other paths come back as they are; null when the folder belongs to another provider.
     */
    fun plainPath(path: String): String? {
        if (!path.startsWith("saf:") && !path.startsWith("content://")) return path
        val raw = path.removePrefix("saf:")
        val marker = raw.indexOf("/tree/")
        if (marker < 0) return null
        val end = raw.indexOf('/', marker + "/tree/".length).let { if (it < 0) raw.length else it }
        val tree = Uri.parse(raw.substring(0, end))
        if (tree.authority != "com.android.externalstorage.documents") return null
        val (volume, folder) = DocumentsContract.getTreeDocumentId(tree).split(':', limit = 2).takeIf { it.size == 2 } ?: return null
        val root = when {
            volume == "primary" -> Environment.getExternalStorageDirectory().path
            volume == "home" -> Environment.getExternalStorageDirectory().path + "/Documents"
            VOLUME_ID.matches(volume) -> "/storage/$volume"
            else -> return null
        }
        return root + (if (folder.isEmpty()) "" else "/$folder") + raw.substring(end)
    }

    fun forgetIds() = docIds.clear()

    private fun childId(contentResolver: ContentResolver, tree: Uri, parentId: String, name: String): String? = runCatching {
        childNames(contentResolver, tree, parentId)?.firstOrNull { it.second == name }?.first
    }.getOrNull()

    /** Id and name of everything in a folder, or null when the provider does not answer. */
    fun childNames(contentResolver: ContentResolver, tree: Uri, parentId: String): List<Pair<String, String>>? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        return contentResolver.query(children, PROJECTION, null, null, null)?.use { c ->
            val id = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val display = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            generateSequence { if (c.moveToNext()) c.getString(id).orEmpty() to c.getString(display).orEmpty() else null }.toList()
        }
    }

    fun createErrorBuffer(): ByteArray {
        // A cached id may point at a folder that was replaced: look the names up again on the next try.
        forgetIds()
        val buf = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(MAGIC)
        buf.putInt(0) // entry_count = 0
        buf.putInt(1) // reserved = 1 (error flag)
        buf.putInt(HEADER_BYTES)
        return buf.array()
    }

    fun queryChildren(
        contentResolver: ContentResolver,
        treeUri: Uri,
        parentDocId: String? = null,
    ): ByteArray {
        val docId = parentDocId ?: try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            treeUri.lastPathSegment ?: ""
        }
        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        } catch (_: Exception) {
            return createErrorBuffer()
        }

        val cursor = try {
            contentResolver.query(childrenUri, PROJECTION, null, null, null)
        } catch (_: Exception) {
            null
        } ?: return createErrorBuffer()

        return cursor.use { packCursor(it) }
    }

    fun packCursor(cursor: Cursor): ByteArray {
        val baos = ByteArrayOutputStream(64 * 1024)
        val header = ByteArray(HEADER_BYTES)
        baos.write(header) // Reserve header bytes

        var count = 0
        val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
        val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
        val mtimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        val flagsCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)

        val entryBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)

        while (cursor.moveToNext() && count < MAX_ENTRIES) {
            val docId = if (idCol >= 0 && !cursor.isNull(idCol)) cursor.getString(idCol) else ""
            val name = if (nameCol >= 0 && !cursor.isNull(nameCol)) cursor.getString(nameCol) else ""
            val mime = if (mimeCol >= 0 && !cursor.isNull(mimeCol)) cursor.getString(mimeCol) else ""
            val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
            val mtime = if (mtimeCol >= 0 && !cursor.isNull(mtimeCol)) cursor.getLong(mtimeCol) else 0L
            var flags = if (flagsCol >= 0 && !cursor.isNull(flagsCol)) cursor.getInt(flagsCol) else 0

            val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR || (flags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE) != 0
            // Bit 0 means "folder" on the wire; the provider uses it for FLAG_SUPPORTS_THUMBNAIL.
            flags = if (isDir) flags or 1 else flags and 1.inv()

            val docIdBytes = docId.encodeToByteArray()
            val nameBytes = name.encodeToByteArray()
            val mimeBytes = mime.encodeToByteArray()

            val dLen = docIdBytes.size.coerceAtMost(65534)
            val nLen = nameBytes.size.coerceAtMost(65534)
            val mLen = mimeBytes.size.coerceAtMost(65534)

            entryBuf.clear()
            entryBuf.putShort(dLen.toShort())
            baos.write(entryBuf.array(), 0, 2)
            baos.write(docIdBytes, 0, dLen)

            entryBuf.clear()
            entryBuf.putShort(nLen.toShort())
            baos.write(entryBuf.array(), 0, 2)
            baos.write(nameBytes, 0, nLen)

            entryBuf.clear()
            entryBuf.putShort(mLen.toShort())
            baos.write(entryBuf.array(), 0, 2)
            baos.write(mimeBytes, 0, mLen)

            entryBuf.clear()
            entryBuf.putInt(flags)
            entryBuf.putLong(size)
            entryBuf.putLong(mtime)
            baos.write(entryBuf.array(), 0, 20)

            count += 1
        }

        val allBytes = baos.toByteArray()
        val totalBytes = allBytes.size

        val hBuf = ByteBuffer.wrap(allBytes, 0, HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        hBuf.putInt(MAGIC)
        hBuf.putInt(count)
        hBuf.putInt(0) // reserved = 0 (success)
        hBuf.putInt(totalBytes)

        return allBytes
    }
}
