package org.leanbitlab.files2.data.model

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable

object PdfFormats {
    fun isPdfFilename(name: String): Boolean {
        return name.lowercase().endsWith(".pdf")
    }
}

@Immutable
data class PdfViewerState(
    val path: String = "",
    val name: String = "",
    val pageIndex: Int = 0,
    val pageCount: Int = 0,
    val bitmap: Bitmap? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val isEncrypted: Boolean = false,
    val unlocking: Boolean = false,
    val passwordError: String? = null,
    val zoom: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {
    val hasPrev: Boolean get() = pageIndex > 0
    val hasNext: Boolean get() = pageIndex + 1 < pageCount
}
