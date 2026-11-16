package org.leanbitlab.files2.data.repo

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import org.leanbitlab.files2.data.model.DirectoryStats
import org.leanbitlab.files2.data.model.ExifSummary
import org.leanbitlab.files2.data.model.FileProperties
import org.leanbitlab.files2.data.model.StatParser
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.FileBridge
import org.leanbitlab.files2.host.SafHost
import java.util.Locale

class PropertiesRepository(
    private val fileBridge: FileBridge,
    private val hashStore: HashStore,
    private val contentResolver: ContentResolver? = null,
) {
    suspend fun getProperties(path: String): Result<FileProperties> {
        return if (path.startsWith("saf:") || path.startsWith("content://")) {
            getSafProperties(path)
        } else {
            getPosixProperties(path)
        }
    }

    private suspend fun getPosixProperties(path: String): Result<FileProperties> {
        val (status, payload) = fileBridge.stat(path.encodeToByteArray())
        if (status != Errors.OK || payload == null) {
            return Result.failure(Exception("stat failed with code $status"))
        }
        return try {
            Result.success(StatParser.parse(path, payload))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun getSafProperties(path: String): Result<FileProperties> {
        val resolver = contentResolver ?: return Result.failure(Exception("ContentResolver required for SAF"))
        val uriStr = if (path.startsWith("saf:")) path.removePrefix("saf:") else path
        val uri = Uri.parse(uriStr)
        val cursor = try {
            resolver.query(uri, SafHost.PROJECTION, null, null, null)
        } catch (e: Exception) {
            return Result.failure(e)
        } ?: return Result.failure(Exception("Null cursor for SAF uri"))

        cursor.use {
            if (!it.moveToFirst()) return Result.failure(Exception("Empty cursor for SAF uri"))
            val nameIdx = it.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = it.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = it.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val timeIdx = it.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            val displayName = if (nameIdx >= 0) it.getString(nameIdx) ?: "SAF Document" else "SAF Document"
            val mimeType = if (mimeIdx >= 0) it.getString(mimeIdx) ?: "application/octet-stream" else "application/octet-stream"
            val size = if (sizeIdx >= 0 && !it.isNull(sizeIdx)) it.getLong(sizeIdx) else 0L
            val mtimeMs = if (timeIdx >= 0 && !it.isNull(timeIdx)) it.getLong(timeIdx) else 0L
            val isDir = mimeType == DocumentsContract.Document.MIME_TYPE_DIR

            return Result.success(
                FileProperties(
                    path = path,
                    displayName = displayName,
                    isDir = isDir,
                    isSymlink = false,
                    hasExif = false,
                    sizeBytes = size,
                    allocatedBytes = -1L,
                    uid = -1,
                    gid = -1,
                    mtimeSec = mtimeMs / 1000L,
                    atimeSec = -1L,
                    ctimeSec = -1L,
                    modeOctal = "SAF Managed",
                    symlinkTarget = "",
                    mimeType = mimeType,
                    isSaf = true,
                )
            )
        }
    }

    suspend fun getHash(path: String, mtimeSec: Long, sizeBytes: Long): Result<String> {
        if (path.startsWith("saf:") || path.startsWith("content://")) {
            return Result.failure(Exception("Hash calculation not supported for SAF"))
        }
        val cached = hashStore.getHash(path, mtimeSec, sizeBytes)
        if (cached != null) return Result.success(cached)

        val (status, payload) = fileBridge.hash(path.encodeToByteArray())
        if (status != Errors.OK || payload == null || payload.size < 32) {
            return Result.failure(Exception("hash failed with code $status"))
        }
        val hex = StatParser.formatHex(payload)
        hashStore.putHash(path, mtimeSec, sizeBytes, hex)
        return Result.success(hex)
    }

    suspend fun getDirStats(path: String): Result<DirectoryStats> {
        if (path.startsWith("saf:") || path.startsWith("content://")) {
            return Result.failure(Exception("Directory sizing not supported for SAF"))
        }
        val (status, payload) = fileBridge.dirSize(path.encodeToByteArray())
        if (status != Errors.OK || payload == null || payload.size < 24) {
            return Result.failure(Exception("dirSize failed with code $status"))
        }
        return try {
            Result.success(StatParser.parseDirStats(payload))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getExif(path: String): ExifSummary? {
        if (path.startsWith("saf:") || path.startsWith("content://")) return null
        return try {
            val exif = android.media.ExifInterface(path)
            val make = exif.getAttribute(android.media.ExifInterface.TAG_MAKE)
            val model = exif.getAttribute(android.media.ExifInterface.TAG_MODEL)
            val cameraModel = when {
                make != null && model != null -> if (model.startsWith(make, ignoreCase = true)) model else "$make $model"
                model != null -> model
                make != null -> make
                else -> null
            }
            val width = exif.getAttributeInt(android.media.ExifInterface.TAG_IMAGE_WIDTH, 0)
            val height = exif.getAttributeInt(android.media.ExifInterface.TAG_IMAGE_LENGTH, 0)
            val dimensions = if (width > 0 && height > 0) "$width x $height" else null
            val dateTime = exif.getAttribute(android.media.ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(android.media.ExifInterface.TAG_DATETIME)
            val iso = exif.getAttribute(android.media.ExifInterface.TAG_ISO_SPEED_RATINGS)
            val exp = exif.getAttribute(android.media.ExifInterface.TAG_EXPOSURE_TIME)
            val exposureTime = if (exp != null) {
                val d = exp.toDoubleOrNull()
                if (d != null && d > 0.0 && d < 1.0) "1/${(1.0 / d).toInt()}s" else "${exp}s"
            } else null
            val fNum = exif.getAttribute(android.media.ExifInterface.TAG_F_NUMBER)
            val fNumber = if (fNum != null) "f/$fNum" else null
            val focal = exif.getAttribute(android.media.ExifInterface.TAG_FOCAL_LENGTH)
            val focalLength = if (focal != null) "${focal}mm" else null
            val latLong = FloatArray(2)
            val hasGps = exif.getLatLong(latLong)
            val gps = if (hasGps) String.format(Locale.US, "%.5f, %.5f", latLong[0], latLong[1]) else null

            val summary = ExifSummary(
                cameraModel = cameraModel,
                dimensions = dimensions,
                dateTime = dateTime,
                iso = if (iso != null) "ISO $iso" else null,
                exposureTime = exposureTime,
                fNumber = fNumber,
                focalLength = focalLength,
                gpsCoordinates = gps,
            )
            if (summary.isEmpty) null else summary
        } catch (_: Exception) {
            null
        }
    }
}
