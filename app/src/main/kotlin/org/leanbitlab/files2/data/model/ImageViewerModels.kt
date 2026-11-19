package org.leanbitlab.files2.data.model

import android.graphics.Bitmap
import android.graphics.drawable.Drawable

data class ImageFileItem(
    val id: Long,
    val name: String,
    val path: String,
    val isSaf: Boolean = false,
)

data class ZoomPanState(
    val scale: Float = 1.0f,
    val offsetX: Float = 0.0f,
    val offsetY: Float = 0.0f,
)

sealed interface ImageLoadResult {
    data object Loading : ImageLoadResult

    sealed interface Success : ImageLoadResult {
        val width: Int
        val height: Int
        val mimeType: String

        data class Still(
            val bitmap: Bitmap,
            override val width: Int,
            override val height: Int,
            override val mimeType: String,
        ) : Success

        data class Animated(
            val drawable: Drawable,
            override val width: Int,
            override val height: Int,
            override val mimeType: String,
        ) : Success
    }

    data class Error(val message: String) : ImageLoadResult
}

data class ImageViewerState(
    val currentItem: ImageFileItem? = null,
    val items: List<ImageFileItem> = emptyList(),
    val currentIndex: Int = 0,
    val loadResult: ImageLoadResult = ImageLoadResult.Loading,
    val zoomPan: ZoomPanState = ZoomPanState(),
    val showChrome: Boolean = true,
    val showExifDrawer: Boolean = false,
    val exif: ExifSummary? = null,
)

object ImageFormats {
    private val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

    fun isImageFilename(filename: String): Boolean {
        val dot = filename.lastIndexOf('.')
        if (dot < 0 || dot == filename.length - 1) return false
        val ext = filename.substring(dot + 1).lowercase()
        return EXTENSIONS.contains(ext)
    }

    fun mimeTypeFor(filename: String): String {
        val dot = filename.lastIndexOf('.')
        if (dot < 0 || dot == filename.length - 1) return "image/*"
        return when (filename.substring(dot + 1).lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            else -> "image/*"
        }
    }
}
