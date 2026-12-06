package org.leanbitlab.files2.data.repo

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import org.leanbitlab.files2.data.model.ArchiveCompressionLevel
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.data.model.ArchiveListResult
import org.leanbitlab.files2.data.model.ArchiveWireParser
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.FileBridge
import org.leanbitlab.files2.ui.state.TrashFileOps
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class ArchiveRepository(
    private val fileBridge: FileBridge,
    private val context: Context,
    private val contentResolver: ContentResolver? = null,
) {
    suspend fun listArchive(path: String, password: String? = null): Result<ArchiveListResult> {
        val isSaf = isSafPath(path)
        val pwBytes = password?.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
        try {
            if (!isSaf) {
                val (status, payload) = fileBridge.archiveList(path.encodeToByteArray(), pwBytes)
                if (status != Errors.OK || payload == null) {
                    return Result.failure(archiveError(status, "Archive listing failed"))
                }
                return Result.success(ArchiveWireParser.parseListResult(payload, payload.size))
            }

            val stagingDir = createStagingDir()
            return try {
                val stagedFile = stageSafInput(path, stagingDir)
                    ?: return Result.failure(archiveError(Errors.ERR_NOSPC, "Insufficient space for SAF staging"))
                val (status, payload) = fileBridge.archiveList(stagedFile.absolutePath.encodeToByteArray(), pwBytes)
                if (status != Errors.OK || payload == null) {
                    Result.failure(archiveError(status, "Archive listing failed"))
                } else {
                    Result.success(ArchiveWireParser.parseListResult(payload, payload.size))
                }
            } finally {
                stagingDir.deleteRecursively()
            }
        } finally {
            pwBytes?.fill(0)
        }
    }

    suspend fun extractArchive(
        archivePath: String,
        destDirPath: String,
        onProgress: ((cur: Long, total: Long, rate: Long, etaSeconds: Long, processed: Int) -> Unit)? = null,
        password: String? = null,
    ): Result<Long> {
        val archiveIsSaf = isSafPath(archivePath)
        val destIsSaf = isSafPath(destDirPath)
        val pwBytes = password?.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
        try {
            if (!archiveIsSaf && !destIsSaf) {
                val destDir = File(destDirPath)
                val created = destDir.mkdirs()
                val (status, bytes) = fileBridge.archiveExtract(archivePath.encodeToByteArray(), destDirPath.encodeToByteArray(), onProgress, pwBytes)
                // Only a folder made for this run is removed, and only once native has stopped.
                if (status == Errors.ERR_CANCELLED && created) TrashFileOps.deleteTree(destDir)
                return if (status == Errors.OK) Result.success(bytes) else Result.failure(archiveError(status, "Extraction failed"))
            }
            val stagingDir = createStagingDir()
            return try {
                val effectiveArchivePath = if (archiveIsSaf) {
                    val staged = stageSafInput(archivePath, stagingDir)
                        ?: return Result.failure(archiveError(Errors.ERR_NOSPC, "Insufficient space for SAF archive staging"))
                    staged.absolutePath
                } else archivePath
                val effectiveDestPath = if (destIsSaf) File(stagingDir, "out").apply { mkdirs() }.absolutePath else destDirPath
                val (status, bytes) = fileBridge.archiveExtract(effectiveArchivePath.encodeToByteArray(), effectiveDestPath.encodeToByteArray(), onProgress, pwBytes)
                if (status != Errors.OK) return Result.failure(archiveError(status, "Extraction failed"))
                if (destIsSaf) copyStagedOutToSaf(File(effectiveDestPath), destDirPath)
                Result.success(bytes)
            } finally {
                stagingDir.deleteRecursively()
            }
        } finally {
            pwBytes?.fill(0)
        }
    }

    suspend fun createArchive(
        format: ArchiveFormat,
        level: ArchiveCompressionLevel,
        destPath: String,
        itemPaths: List<String>,
        onProgress: ((cur: Long, total: Long, rate: Long, etaSeconds: Long, processed: Int) -> Unit)? = null,
        password: String? = null,
    ): Result<Long> {
        if (format == ArchiveFormat.TAR_XZ || format == ArchiveFormat.SEVEN_Z) {
            return Result.failure(archiveError(Errors.ERR_UNSUPPORTED, "${format.name} creation is unsupported"))
        }
        val pwBytes = if (format == ArchiveFormat.ZIP) password?.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8) else null
        try {
            val destIsSaf = isSafPath(destPath)
            val hasSafItems = itemPaths.any { isSafPath(it) }
            if (!destIsSaf && !hasSafItems) {
                val (status, bytes) = fileBridge.archiveCreate(
                    format.code, level.level, destPath.encodeToByteArray(), itemPaths.map { it.encodeToByteArray() }, onProgress, pwBytes,
                )
                return if (status == Errors.OK) Result.success(bytes) else Result.failure(archiveError(status, "Archive creation failed"))
            }
            val stagingDir = createStagingDir()
            return try {
                val effectiveItems = itemPaths.map { item ->
                    if (isSafPath(item)) stageSafInput(item, stagingDir)?.absolutePath
                        ?: return Result.failure(archiveError(Errors.ERR_NOSPC, "Insufficient space for SAF item staging"))
                    else item
                }
                val effectiveDestPath = if (destIsSaf) File(stagingDir, "output" + format.primaryExtension).absolutePath else destPath
                val (status, bytes) = fileBridge.archiveCreate(
                    format.code, level.level, effectiveDestPath.encodeToByteArray(), effectiveItems.map { it.encodeToByteArray() }, onProgress, pwBytes,
                )
                if (status != Errors.OK) return Result.failure(archiveError(status, "Archive creation failed"))
                if (destIsSaf) copyStagedFileToSaf(File(effectiveDestPath), destPath)
                Result.success(bytes)
            } finally {
                stagingDir.deleteRecursively()
            }
        } finally {
            pwBytes?.fill(0)
        }
    }

    suspend fun extractEntryToTemp(archivePath: String, entryPath: String, password: String? = null): Result<File> {
        val previewDir = File(File(context.cacheDir, PREVIEW_DIR), UUID.randomUUID().toString()).apply { mkdirs() }
        val safeName = entryPath.substringAfterLast('/').substringAfterLast('\\').ifEmpty { "entry.bin" }
        val destFile = File(previewDir, safeName)
        val pwBytes = password?.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
        try {
            if (!isSafPath(archivePath)) {
                val (status, _) = fileBridge.archiveExtractEntry(
                    archivePath.encodeToByteArray(), entryPath.encodeToByteArray(), destFile.absolutePath.encodeToByteArray(), pwBytes,
                )
                if (status == Errors.OK && destFile.isFile) return Result.success(destFile)
                previewDir.deleteRecursively()
                return Result.failure(archiveError(status, "Entry preview failed"))
            }
            val stagingDir = createStagingDir()
            return try {
                val staged = stageSafInput(archivePath, stagingDir) ?: run {
                    previewDir.deleteRecursively()
                    return Result.failure(archiveError(Errors.ERR_NOSPC, "Insufficient space for SAF staging"))
                }
                val (status, _) = fileBridge.archiveExtractEntry(
                    staged.absolutePath.encodeToByteArray(), entryPath.encodeToByteArray(), destFile.absolutePath.encodeToByteArray(), pwBytes,
                )
                if (status == Errors.OK && destFile.isFile) Result.success(destFile)
                else {
                    previewDir.deleteRecursively()
                    Result.failure(archiveError(status, "Entry preview failed"))
                }
            } finally {
                stagingDir.deleteRecursively()
            }
        } finally {
            pwBytes?.fill(0)
        }
    }

    fun clearPreviewCache() {
        File(context.cacheDir, PREVIEW_DIR).deleteRecursively()
    }

    private fun isSafPath(path: String): Boolean =
        path.startsWith("saf:") || path.startsWith("content://")

    private fun createStagingDir(): File {
        val root = File(context.cacheDir, "archives")
        val session = File(root, UUID.randomUUID().toString())
        session.mkdirs()
        return session
    }

    private fun stageSafInput(safPath: String, stagingDir: File): File? {
        val resolver = contentResolver ?: return null
        val uriStr = if (safPath.startsWith("saf:")) safPath.removePrefix("saf:") else safPath
        val uri = Uri.parse(uriStr)

        val statFs = StatFs(context.cacheDir.path)
        val available = statFs.availableBlocksLong * statFs.blockSizeLong

        var size = 0L
        val ext = safPath.substringAfterLast('.', "tmp")
        try {
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) size = c.getLong(0)
            }
        } catch (e: Exception) { android.util.Log.w("LF_ARCHIVE", "saf size query failed: $uri", e) }

        if (size > 0 && available < 2 * size) return null

        val destFile = File(stagingDir, "input_" + System.currentTimeMillis() + "." + ext)
        val input = resolver.openInputStream(uri) ?: return null
        input.use { inStream ->
            FileOutputStream(destFile).use { outStream ->
                inStream.copyTo(outStream)
            }
        }
        return destFile
    }

    private fun copyStagedOutToSaf(stagedDir: File, safDestTree: String) {
        val resolver = contentResolver ?: return
        val uriStr = if (safDestTree.startsWith("saf:")) safDestTree.removePrefix("saf:") else safDestTree
        val treeUri = Uri.parse(uriStr)

        fun copyRecursive(dir: File, parentUri: Uri) {
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (child.isDirectory) {
                    val dirUri = DocumentsContract.createDocument(
                        resolver,
                        parentUri,
                        DocumentsContract.Document.MIME_TYPE_DIR,
                        child.name,
                    )
                    if (dirUri != null) copyRecursive(child, dirUri)
                } else {
                    val mime = child.extension.let { ext ->
                        ArchiveFormat.fromPath(child.name)?.mimeType ?: "application/octet-stream"
                    }
                    val fileUri = DocumentsContract.createDocument(
                        resolver,
                        parentUri,
                        mime,
                        child.name,
                    )
                    if (fileUri != null) {
                        resolver.openOutputStream(fileUri)?.use { out ->
                            child.inputStream().use { it.copyTo(out) }
                        }
                    }
                }
            }
        }

        copyRecursive(stagedDir, treeUri)
    }

    private fun copyStagedFileToSaf(stagedFile: File, safDestDoc: String) {
        val resolver = contentResolver ?: return
        val uriStr = if (safDestDoc.startsWith("saf:")) safDestDoc.removePrefix("saf:") else safDestDoc
        val uri = Uri.parse(uriStr)
        resolver.openOutputStream(uri)?.use { out ->
            stagedFile.inputStream().use { it.copyTo(out) }
        }
    }

    private fun archiveError(code: Int, message: String): Exception =
        ArchiveOperationException(code, "$message: ${Errors.nameOf(code)} ($code)")

    private companion object {
        const val PREVIEW_DIR = "archive_preview"
    }
}

class ArchiveOperationException(val code: Int, message: String) : Exception(message)
