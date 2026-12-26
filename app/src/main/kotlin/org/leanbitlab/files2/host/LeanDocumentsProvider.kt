package org.leanbitlab.files2.host

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import org.leanbitlab.files2.data.repo.sanitizeName
import org.leanbitlab.files2.data.repo.uniqueTarget
import org.leanbitlab.files2.ui.state.TrashFileOps
import java.io.File
import java.io.FileNotFoundException

/**
 * Exposes the storage root to the system file picker (SAF). Document IDs are absolute paths;
 * every ID is canonicalised and must stay inside the current root, so crafted IDs with `..`
 * or symlinks cannot reach app-private files. Uses java.io directly: a provider can run
 * without the activity, so the native bridge is not assumed to be up.
 */
class LeanDocumentsProvider : DocumentsProvider() {

    override fun onCreate(): Boolean = true

    private fun ctx(): Context = context ?: throw IllegalStateException("provider not attached")

    private fun authority(): String = "${ctx().packageName}.documents"

    /** External storage when this app can read it, otherwise the app's own files dir. */
    private fun rootDir(): File {
        val ext = Environment.getExternalStorageDirectory()
        return if (ext.canRead()) ext else ctx().filesDir
    }

    private fun isInside(child: File, parent: File): Boolean =
        child.path == parent.path || child.path.startsWith(parent.path + File.separator)

    private fun fileFor(documentId: String): File {
        val file = File(documentId)
        if (!isInside(file.canonicalFile, rootDir().canonicalFile)) {
            throw FileNotFoundException("outside root: $documentId")
        }
        if (!file.exists()) throw FileNotFoundException("missing: $documentId")
        return file
    }

    private fun isRoot(file: File): Boolean = file.canonicalFile == rootDir().canonicalFile

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val root = rootDir()
        val cursor = MatrixCursor(projection ?: ROOT_PROJECTION)
        cursor.newRow().apply {
            add(Root.COLUMN_ROOT_ID, ROOT_ID)
            add(Root.COLUMN_DOCUMENT_ID, root.absolutePath)
            add(Root.COLUMN_TITLE, "LeanFiles")
            add(Root.COLUMN_SUMMARY, root.absolutePath)
            add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD or Root.FLAG_LOCAL_ONLY)
            add(Root.COLUMN_ICON, appIcon())
            add(Root.COLUMN_AVAILABLE_BYTES, root.freeSpace)
            add(Root.COLUMN_MIME_TYPES, "*/*")
        }
        return cursor
    }

    private fun appIcon(): Int = ctx().applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.sym_def_app_icon

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val cursor = MatrixCursor(projection ?: DOCUMENT_PROJECTION)
        addRow(cursor, fileFor(documentId))
        return cursor
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val parent = fileFor(parentDocumentId)
        val cursor = MatrixCursor(projection ?: DOCUMENT_PROJECTION)
        parent.listFiles()
            ?.filter { !it.name.startsWith(".") }
            ?.forEach { addRow(cursor, it) }
        cursor.setNotificationUri(ctx().contentResolver, childrenUri(parent))
        return cursor
    }

    private fun addRow(cursor: MatrixCursor, file: File) {
        var flags = 0
        if (file.isDirectory) {
            if (file.canWrite()) flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
        } else if (file.canWrite()) {
            flags = flags or Document.FLAG_SUPPORTS_WRITE
        }
        if (!isRoot(file) && file.parentFile?.canWrite() == true) {
            flags = flags or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
        }
        cursor.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, file.absolutePath)
            add(Document.COLUMN_DISPLAY_NAME, file.name)
            add(Document.COLUMN_SIZE, if (file.isDirectory) null else file.length())
            add(Document.COLUMN_MIME_TYPE, mimeOf(file))
            add(Document.COLUMN_LAST_MODIFIED, file.lastModified())
            add(Document.COLUMN_FLAGS, flags)
        }
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        val file = fileFor(documentId)
        if (file.isDirectory) throw FileNotFoundException("is a directory: $documentId")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
    }

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val parent = fileFor(parentDocumentId)
        val isDir = mimeType == Document.MIME_TYPE_DIR
        val target = uniqueTarget(parent, nameWithExtension(sanitizeName(displayName), mimeType, isDir), whole = isDir)
        val created = if (isDir) target.mkdir() else target.createNewFile()
        if (!created) throw IllegalStateException("create failed: ${target.path}")
        notifyChildren(parent)
        return target.absolutePath
    }

    private fun nameWithExtension(name: String, mimeType: String, isDir: Boolean): String {
        if (isDir || name.contains('.')) return name
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: return name
        return "$name.$ext"
    }

    override fun deleteDocument(documentId: String) {
        val file = fileFor(documentId)
        if (isRoot(file)) throw IllegalStateException("refusing to delete the root")
        if (!TrashFileOps.deleteTree(file)) throw IllegalStateException("delete failed: ${file.path}")
        revokeDocumentPermission(documentId)
        file.parentFile?.let(::notifyChildren)
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val file = fileFor(documentId)
        if (isRoot(file)) throw IllegalStateException("refusing to rename the root")
        val parent = file.parentFile ?: throw IllegalStateException("no parent: ${file.path}")
        val target = File(parent, sanitizeName(displayName))
        if (target.exists()) throw IllegalStateException("name taken: ${target.path}")
        if (!file.renameTo(target)) throw IllegalStateException("rename failed: ${file.path}")
        revokeDocumentPermission(documentId)
        notifyChildren(parent)
        return target.absolutePath
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean = runCatching {
        val parent = File(parentDocumentId).canonicalFile
        val child = File(documentId).canonicalFile
        child.path != parent.path && isInside(child, parent) && isInside(child, rootDir().canonicalFile)
    }.getOrDefault(false)

    override fun getDocumentType(documentId: String): String = mimeOf(fileFor(documentId))

    private fun mimeOf(file: File): String {
        if (file.isDirectory) return Document.MIME_TYPE_DIR
        val ext = file.extension.lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun childrenUri(dir: File) = DocumentsContract.buildChildDocumentsUri(authority(), dir.absolutePath)

    private fun notifyChildren(dir: File) {
        ctx().contentResolver.notifyChange(childrenUri(dir), null)
    }

    private companion object {
        const val ROOT_ID = "lf_root"
        val ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
            Root.COLUMN_AVAILABLE_BYTES,
            Root.COLUMN_MIME_TYPES,
        )
        val DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_SIZE,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
        )
    }
}
