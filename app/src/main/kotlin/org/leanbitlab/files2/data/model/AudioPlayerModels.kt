package org.leanbitlab.files2.data.model

import androidx.compose.runtime.Immutable

object AudioFormats {
    private val EXTENSIONS = setOf("mp3", "flac", "ogg", "opus", "wav", "m4a", "aac", "mka")

    fun isAudioFilename(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in EXTENSIONS
    }
}

@Immutable
data class AudioPlayerState(
    val path: String = "",
    val title: String = "",
    val trackIndex: Int = 0,
    val trackCount: Int = 0,
    val isPlaying: Boolean = false,
    val isPrepared: Boolean = false,
    val repeatOne: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val error: String? = null,
) {
    val hasPrev: Boolean get() = trackIndex > 0
    val hasNext: Boolean get() = trackIndex + 1 < trackCount
}
