package org.leanbitlab.files2.data.repo

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Saves content shared into the app (ACTION_SEND / SEND_MULTIPLE) as new files in a folder.
 * Only foreign content:// URIs are accepted: file:// URIs and this app's own providers could
 * otherwise be used to copy app-private files into shared storage.
 */
class ShareImporter(private val resolver: ContentResolver, private val ownPackage: String) {

    /** Copies each accepted URI into [dir] without overwriting; returns how many were written. */
    suspend fun importStreams(uris: List<Uri>, dir: File): Int = withContext(Dispatchers.IO) {
        var written = 0
        for (uri in uris) {
            if (!isAccepted(uri)) {
                Log.w(TAG, "share import rejected: $uri")
                continue
            }
            val target = runCatching { createUniqueFile(dir, displayName(uri)) }
                .onFailure { e -> Log.w(TAG, "share import failed: $uri -> ${dir.path}", e) }
                .getOrNull() ?: continue
            runCatching {
                val input = resolver.openInputStream(uri) ?: error("no stream for $uri")
                input.use { src -> target.outputStream().use { src.copyTo(it) } }
            }.onSuccess {
                written++
            }.onFailure { e ->
                Log.w(TAG, "share import failed: $uri -> ${target.path}", e)
                if (target.exists() && !target.delete()) Log.w(TAG, "partial file left: ${target.path}")
            }
        }
        written
    }

    /** Writes shared plain text to a new `shared-<timestamp>.txt` in [dir]. */
    suspend fun importText(text: String, dir: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val target = createUniqueFile(dir, "shared-${System.currentTimeMillis()}.txt")
            runCatching { target.writeText(text) }.onFailure { target.delete() }.getOrThrow()
        }
            .onFailure { e -> Log.w(TAG, "share text failed: ${dir.path}", e) }
            .isSuccess
    }

    internal fun isAccepted(uri: Uri): Boolean {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
        // host, not authority: `content://0@<pkg>.files/x` carries a user id that Android strips when routing.
        val host = uri.host?.lowercase() ?: return false
        val own = ownPackage.lowercase()
        return host != own && !host.startsWith("$own.")
    }

    private fun displayName(uri: Uri): String {
        val queried = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
            }
        }.onFailure { e -> Log.w(TAG, "share name query failed: $uri", e) }.getOrNull()
        return sanitizeName(queried ?: uri.lastPathSegment ?: "shared-${System.currentTimeMillis()}")
    }

    private companion object {
        const val TAG = "LF_SHARE"
    }
}

/** Makes [raw] safe as a single path segment. */
fun sanitizeName(raw: String): String {
    val cleaned = raw.replace('/', '_').replace('\u0000', '_').trim()
    return if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") "shared" else cleaned
}

/** True if the name is taken, including by a dangling symlink. */
fun nameTaken(file: File): Boolean = file.exists() || file.parentFile?.list()?.contains(file.name) == true

/**
 * Returns `dir/name`, or `dir/base (n).ext` with the first free n when the name is taken.
 * [whole] is for folders: their names are not split at a dot.
 */
fun uniqueTarget(dir: File, name: String, whole: Boolean = false): File {
    val first = File(dir, name)
    if (!nameTaken(first)) return first
    val dot = if (whole) -1 else name.lastIndexOf('.')
    val base = if (dot > 0) name.substring(0, dot) else name
    val ext = if (dot > 0) name.substring(dot) else ""
    return generateSequence(1) { it + 1 }.map { File(dir, "$base ($it)$ext") }.first { !nameTaken(it) }
}

/** Like [uniqueTarget] but claims the name atomically, so two writers never share one file. */
fun createUniqueFile(dir: File, name: String): File {
    while (true) {
        val target = uniqueTarget(dir, name)
        if (target.createNewFile()) return target
    }
}
