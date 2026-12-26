package org.leanbitlab.files2.data.repo

import org.leanbitlab.files2.host.ExternalOpener
import org.leanbitlab.files2.host.SafHost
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
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("LF_ARCHIVE", "saf list failed", e)
                Result.failure(archiveError(Errors.ERR_IO, "Archive listing failed"))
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
                return if (status == Errors.OK) Result.success(bytes) else Result.failure(extractError(status, destDir))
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
                if (status != Errors.OK) return Result.failure(extractError(status, File(effectiveDestPath)))
                if (destIsSaf) copyStagedOutToSaf(File(effectiveDestPath), destDirPath)
                Result.success(bytes)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("LF_ARCHIVE", "saf extract failed", e)
                Result.failure(archiveError(Errors.ERR_IO, "Extraction failed"))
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
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Providers throw for folders and for documents that do not exist yet.
                android.util.Log.w("LF_ARCHIVE", "saf archive create failed", e)
                Result.failure(archiveError(Errors.ERR_IO, "Archive creation failed"))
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
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("LF_ARCHIVE", "saf entry preview failed", e)
                previewDir.deleteRecursively()
                Result.failure(archiveError(Errors.ERR_IO, "Entry preview failed"))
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

    /** A folder that cannot be written also gives ERR_ACCES, which the dialogs read as "password needed". */
    private fun extractError(status: Int, dest: File): Throwable {
        val writable = generateSequence(dest) { it.parentFile }.firstOrNull { it.exists() }?.canWrite() == true
        return archiveError(if (status == Errors.ERR_ACCES && !writable) Errors.ERR_IO else status, "Extraction failed")
    }

    private fun createStagingDir(): File {
        val root = File(context.cacheDir, "archives")
        val session = File(root, UUID.randomUUID().toString())
        session.mkdirs()
        return session
    }

    private fun stageSafInput(safPath: String, stagingDir: File): File? {
        val resolver = contentResolver ?: return null
        val uri = SafHost.documentUri(safPath)

        val statFs = StatFs(context.cacheDir.path)
        val available = statFs.availableBlocksLong * statFs.blockSizeLong

        var size = 0L
        var name = "archive.tmp"
        val columns = arrayOf(DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        try {
            resolver.query(uri, columns, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    size = c.getLong(0)
                    c.getString(1)?.let { name = it.replace('/', '_') }
                }
            }
        } catch (e: Exception) { android.util.Log.w("LF_ARCHIVE", "saf size query failed: $uri", e) }

        if (size > 0 && available < 2 * size) return null

        // A folder per file keeps the real name, which is what a new archive stores. 255 bytes is the longest file name.
        val safeName = if (name.toByteArray().size > 255) name.takeLast(60) else name
        val destFile = File(File(stagingDir, UUID.randomUUID().toString()).apply { mkdirs() }, safeName)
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
                    copyRecursive(child, dirUri ?: throw java.io.IOException("cannot create ${child.name}"))
                } else {
                    val mime = ExternalOpener.mimeFor(child.name)
                    val fileUri = DocumentsContract.createDocument(
                        resolver,
                        parentUri,
                        mime,
                        child.name,
                    )
                    val out = fileUri?.let { resolver.openOutputStream(it) }
                        ?: throw java.io.IOException("cannot write ${child.name}")
                    out.use { child.inputStream().use { input -> input.copyTo(it) } }
                }
            }
        }

        copyRecursive(stagedDir, SafHost.documentUri(safDestTree))
    }

    private fun copyStagedFileToSaf(stagedFile: File, safDestDoc: String) {
        val resolver = contentResolver ?: return
        val uri = SafHost.documentUri(safDestDoc)
        val out = resolver.openOutputStream(uri) ?: throw java.io.IOException("cannot write $uri")
        out.use { stream -> stagedFile.inputStream().use { it.copyTo(stream) } }
    }

    private fun archiveError(code: Int, message: String): Exception =
        ArchiveOperationException(code, "$message: ${Errors.nameOf(code)} ($code)")

    private companion object {
        const val PREVIEW_DIR = "archive_preview"
    }
}

class ArchiveOperationException(val code: Int, message: String) : Exception(message)
