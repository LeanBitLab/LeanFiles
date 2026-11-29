package org.leanbitlab.files2.host

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.data.model.AudioFormats
import org.leanbitlab.files2.data.model.HtmlFormats
import org.leanbitlab.files2.data.model.ImageFormats
import org.leanbitlab.files2.data.model.PdfFormats
import org.leanbitlab.files2.data.model.TextFormats
import org.leanbitlab.files2.data.model.VideoFormats

enum class ExternalViewKind {
    IMAGE, VIDEO, AUDIO, PDF, DOCX, HTML, TEXT, ARCHIVE, UNSUPPORTED
}

data class ExternalViewTarget(
    val kind: ExternalViewKind,
    val path: String,
    val displayName: String,
    val mimeType: String,
)

object ExternalUriResolver {
    private const val DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    private val EXTRA_TEXT_MIMES = setOf(
        "application/json",
        "application/xml",
        "application/javascript",
        "application/x-yaml",
        "application/yaml",
        "application/x-markdown",
        "application/markdown",
    )

    fun resolveViewTarget(intent: Intent?, resolver: ContentResolver?): ExternalViewTarget? {
        if (intent == null || intent.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        val path = when (uri.scheme?.lowercase()) {
            "file" -> uri.path ?: return null
            "content" -> uri.toString()
            else -> return null
        }
        val name = queryDisplayName(uri, resolver)
            ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
            ?: path.substringAfterLast('/')
        val mime = resolveMime(uri, intent.type, resolver, name)
        return ExternalViewTarget(
            kind = classify(name, mime),
            path = path,
            displayName = name,
            mimeType = mime,
        )
    }

    fun classify(name: String, mimeType: String?): ExternalViewKind {
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        val hasKnownTextExt = name.contains('.') && TextFormats.isTextFilename(name)
        return when {
            mime == "application/pdf" || PdfFormats.isPdfFilename(name) -> ExternalViewKind.PDF
            mime == DOCX_MIME || HtmlFormats.isDocxFilename(name) -> ExternalViewKind.DOCX
            mime == "text/html" || mime == "application/xhtml+xml" || HtmlFormats.isHtmlFilename(name) -> ExternalViewKind.HTML
            mime.startsWith("image/") || ImageFormats.isImageFilename(name) -> ExternalViewKind.IMAGE
            mime.startsWith("video/") || VideoFormats.isVideoFilename(name) -> ExternalViewKind.VIDEO
            mime.startsWith("audio/") || AudioFormats.isAudioFilename(name) -> ExternalViewKind.AUDIO
            ArchiveFormat.fromPath(name) != null -> ExternalViewKind.ARCHIVE
            mime.startsWith("text/") || mime in EXTRA_TEXT_MIMES || hasKnownTextExt -> ExternalViewKind.TEXT
            else -> ExternalViewKind.UNSUPPORTED
        }
    }

    private fun resolveMime(uri: Uri, intentMime: String?, resolver: ContentResolver?, name: String): String {
        val fromResolver = if (uri.scheme == "content") runCatching { resolver?.getType(uri) }.getOrNull() else null
        val raw = fromResolver ?: intentMime
        if (!raw.isNullOrBlank() && raw != "*/*" && raw != "application/octet-stream") return raw
        return ExternalOpener.mimeFor(name)
    }

    private fun queryDisplayName(uri: Uri, resolver: ContentResolver?): String? {
        if (uri.scheme != "content" || resolver == null) return null
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull()
    }
}
