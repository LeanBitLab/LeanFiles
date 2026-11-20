package org.leanbitlab.files2.host

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/** Hands files the app cannot view itself to another app via ACTION_VIEW. */
object ExternalOpener {
    private const val TAG = "LFOpen"
    private const val FALLBACK_MIME = "*/*"

    fun authority(context: Context): String = context.packageName + ".files"

    fun mimeFor(name: String): String {
        val ext = name.substringAfterLast('/').substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return FALLBACK_MIME
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: FALLBACK_MIME
    }

    /** Returns false (and shows a toast) when no app can open the file. */
    fun open(context: Context, path: String): Boolean {
        val (uri, mime) = resolve(context, path)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "no handler for $mime", e)
            Toast.makeText(context, "No app can open this file", Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun resolve(context: Context, path: String): Pair<Uri, String> {
        if (path.startsWith("saf:")) {
            val uri = Uri.parse(path.removePrefix("saf:"))
            val type = runCatching { context.contentResolver.getType(uri) }
                .onFailure { Log.w(TAG, "getType failed", it) }
                .getOrNull()
            return uri to (type ?: mimeFor(Uri.decode(path)))
        }
        val uri = FileProvider.getUriForFile(context, authority(context), File(path))
        return uri to mimeFor(path)
    }
}
