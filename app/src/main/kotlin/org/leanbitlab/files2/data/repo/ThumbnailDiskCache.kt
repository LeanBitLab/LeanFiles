package org.leanbitlab.files2.data.repo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Size-capped thumbnail store; the least recently used files are removed first.
 * Call from a background thread. A missing or unwritable folder only disables caching.
 */
class ThumbnailDiskCache(private val dir: File, private val maxBytes: Long = MAX_DISK_BYTES) {
    /** Bytes in [dir]; -1 until the folder is first listed. */
    private var totalBytes = -1L

    fun read(key: String): Bitmap? {
        val file = fileFor(key)
        if (!file.isFile) return null
        val bitmap = BitmapFactory.decodeFile(file.path)
        if (bitmap != null) file.setLastModified(System.currentTimeMillis())
        return bitmap
    }

    fun write(key: String, bitmap: Bitmap) {
        if (!dir.isDirectory && !dir.mkdirs()) return
        val target = fileFor(key)
        val temp = try {
            File.createTempFile("thumb", TEMP_SUFFIX, dir)
        } catch (_: IOException) {
            return
        }
        try {
            // WEBP keeps transparency; the lossy-specific constant needs API 30.
            @Suppress("DEPRECATION")
            val encoded = temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.WEBP, QUALITY, it) }
            if (encoded) commit(temp, target)
        } catch (_: IOException) {
            // Storage full or folder cleared by the system: the thumbnail stays memory-only.
        } finally {
            temp.delete()
        }
    }

    @Synchronized
    private fun commit(temp: File, target: File) {
        if (totalBytes < 0) totalBytes = entries().sumOf { it.length() }
        val replaced = target.length()
        val added = temp.length()
        if (!temp.renameTo(target)) return
        totalBytes += added - replaced
        if (totalBytes > maxBytes) trim()
    }

    /** Trims to 90% of the cap so that not every following write has to list the folder. */
    private fun trim() {
        val files = entries().map { Triple(it, it.lastModified(), it.length()) }.sortedBy { it.second }
        var total = files.sumOf { it.third }
        for ((file, _, length) in files) {
            if (total <= maxBytes * 9 / 10) break
            if (file.delete()) total -= length
        }
        totalBytes = total
    }

    private fun entries(): List<File> =
        dir.listFiles()?.filter { !it.name.endsWith(TEMP_SUFFIX) }.orEmpty()

    private fun fileFor(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        return File(dir, digest.joinToString("") { "%02x".format(it) })
    }

    companion object {
        const val MAX_DISK_BYTES = 32L * 1024 * 1024
        private const val QUALITY = 85
        private const val TEMP_SUFFIX = ".tmp"
    }
}
