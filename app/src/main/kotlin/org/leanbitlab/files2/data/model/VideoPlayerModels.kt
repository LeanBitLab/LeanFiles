package org.leanbitlab.files2.data.model

enum class AspectRatioMode {
    FIT,
    FILL,
}

sealed interface VideoGestureFeedback {
    data class Brightness(val percent: Int) : VideoGestureFeedback
    data class Volume(val percent: Int) : VideoGestureFeedback
    data class Seek(val targetMs: Int, val deltaSec: Int) : VideoGestureFeedback
}

data class VideoPlaylistItem(
    val path: String,
    val title: String,
)

data class VideoPlayerState(
    val path: String = "",
    val title: String = "",
    val trackIndex: Int = 0,
    val trackCount: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isCompleted: Boolean = false,
    val errorMessage: String? = null,
    val durationMs: Int = 0,
    val positionMs: Int = 0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val aspectRatio: AspectRatioMode = AspectRatioMode.FIT,
    val isOrientationLocked: Boolean = false,
    val isMuted: Boolean = false,
    val showControls: Boolean = true,
    val gestureFeedback: VideoGestureFeedback? = null,
) {
    val hasPrev: Boolean get() = trackIndex > 0
    val hasNext: Boolean get() = trackIndex + 1 < trackCount
}

object VideoFormats {
    private val EXTENSIONS = setOf(
        "mp4", "m4v", "mkv", "webm", "avi", "mov", "3gp", "ts", "flv"
    )

    fun isVideoFilename(filename: String): Boolean {
        val dot = filename.lastIndexOf('.')
        if (dot < 0 || dot == filename.length - 1) return false
        val ext = filename.substring(dot + 1).lowercase()
        return EXTENSIONS.contains(ext)
    }

    fun mimeTypeFor(filename: String): String {
        val dot = filename.lastIndexOf('.')
        if (dot < 0 || dot == filename.length - 1) return "video/*"
        return when (filename.substring(dot + 1).lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "3gp" -> "video/3gpp"
            "ts" -> "video/mp2t"
            "flv" -> "video/x-flv"
            else -> "video/*"
        }
    }
}
