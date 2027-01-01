package org.leanbitlab.files2.host

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import org.leanbitlab.files2.data.repo.HomeRepository
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.RowDecoder
import java.io.File

/** Hands files the app cannot view itself to another app via ACTION_VIEW or ACTION_SEND. */
object ExternalOpener {
    private const val TAG = "LFOpen"
    private const val FALLBACK_MIME = "*/*"

    fun authority(context: Context): String = context.packageName + ".files"

    fun mimeFor(name: String): String {
        val ext = name.substringAfterLast('/').substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return FALLBACK_MIME
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: FALLBACK_MIME
    }

    /** Opens a web link in the browser; false when no app can handle it. */
    fun openUrl(context: Context, url: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        true
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "no browser for $url", e)
        false
    }

    /** Returns false when the path is blocked, unresolvable, or no app can open the file. */
    fun open(context: Context, path: String): Boolean {
        val (uri, mime) = try {
            resolve(context, path)
        } catch (e: Exception) {
            Log.w(TAG, "cannot open $path", e)
            return false
        }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "no handler for $mime", e)
            false
        }
    }

    /** The one selected folder, when it has a plain path that can be opened again later. */
    fun resolveSelectedFolder(state: DirUiState, homeRepository: HomeRepository): String? {
        val plain = state.currentPathDisplay.startsWith("/") && !state.isSearchActive
        if (!plain || state.selectedIds.size != 1) return null
        return resolveSelectedFilePaths(state, homeRepository, dirs = true).singleOrNull()
    }

    fun resolveSelectedFilePaths(state: DirUiState, homeRepository: HomeRepository, dirs: Boolean = false): List<String> {
        val snap = state.snapshot ?: return emptyList()
        if (state.selectedIds.isEmpty()) return emptyList()
        val cur = state.currentPathDisplay
        val out = ArrayList<String>()
        for (row in 0 until snap.count) {
            val id = snap.id(row)
            if (!state.selectedIds.contains(id)) continue
            val item = RowDecoder.decode(row, snap)
            if (item.isDir != dirs) continue
            val path = if (state.isHomeCategory) {
                homeRepository.resolvePath(id)
            } else if (cur == "/") {
                "/${item.name}"
            } else {
                "$cur/${item.name}"
            }
            if (path != null) out.add(path)
        }
        return out
    }

    fun share(context: Context, paths: List<String>): Boolean {
        if (paths.isEmpty()) return false
        val resolved = runCatching { paths.map { resolve(context, it) } }
            .onFailure { Log.w(TAG, "share resolve failed", it) }
            .getOrNull() ?: return false
        val intent = if (resolved.size == 1) {
            val (uri, mime) = resolved[0]
            Intent(Intent.ACTION_SEND)
                .setType(mime)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            val uris = ArrayList<Uri>(resolved.size)
            resolved.forEach { uris.add(it.first) }
            val mimes = resolved.map { it.second }.distinct()
            val commonMime = if (mimes.size == 1) mimes[0] else FALLBACK_MIME
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .setType(commonMime)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return try {
            context.startActivity(Intent.createChooser(intent, null))
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "no share handler", e)
            false
        }
    }

    internal fun isAllowedPath(context: Context, path: String): Boolean {
        if (path.startsWith("saf:") || path.startsWith("content://")) {
            val uri = Uri.parse(path.removePrefix("saf:"))
            // host, not authority: `content://0@<pkg>.files/x` carries a user id that Android strips when routing.
            val auth = uri.host?.lowercase() ?: return false
            val pkg = context.packageName.lowercase()
            return auth != "$pkg.files" && auth != "$pkg.documents"
        }
        return runCatching {
            val canon = File(path).canonicalFile
            // filesDir.parentFile works back to API 23 (Context.getDataDir requires API 24).
            val dataRoot = context.filesDir.parentFile?.canonicalFile
            if (dataRoot != null && isInside(canon, dataRoot)) {
                val filesRoot = context.filesDir.canonicalFile
                val previewRoot = File(context.cacheDir, "archive_preview").canonicalFile
                isInside(canon, filesRoot) || isInside(canon, previewRoot)
            } else {
                true
            }
        }.getOrDefault(false)
    }

    private fun isInside(child: File, parent: File): Boolean =
        child.path == parent.path || child.path.startsWith(parent.path + File.separator)

    private fun resolve(context: Context, path: String): Pair<Uri, String> {
        if (!isAllowedPath(context, path)) throw SecurityException("blocked path: $path")
        if (path.startsWith("saf:")) {
            val uri = SafHost.documentUri(path)
            val type = runCatching { context.contentResolver.getType(uri) }
                .onFailure { Log.w(TAG, "getType failed", it) }
                .getOrNull()
            return uri to (type ?: mimeFor(Uri.decode(path)))
        }
        val uri = FileProvider.getUriForFile(context, authority(context), File(path))
        return uri to mimeFor(path)
    }
}
