package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.host.SafHost
import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.leanbitlab.files2.data.model.AudioFormats
import org.leanbitlab.files2.data.model.AudioPlayerState
import java.io.File

class AudioPlayerController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(AudioPlayerState())
    val state: StateFlow<AudioPlayerState> = _state.asStateFlow()

    private var player: MediaPlayer? = null
    private var pollJob: Job? = null
    private var playlist: List<String> = emptyList()
    private val audioHelper = VideoAudioHelper(context) {
        if (_state.value.isPlaying) pause()
    }

    fun open(path: String, displayName: String? = null) {
        playlist = if (path.startsWith("content://") || path.startsWith("saf:")) listOf(path) else buildFolderPlaylist(path)
        val idx = playlist.indexOf(path).coerceAtLeast(0)
        loadTrack(path, idx, displayName)
    }

    fun previousTrack() {
        val idx = _state.value.trackIndex - 1
        if (idx in playlist.indices) loadTrack(playlist[idx], idx)
    }

    fun nextTrack() {
        val idx = _state.value.trackIndex + 1
        if (idx in playlist.indices) loadTrack(playlist[idx], idx)
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else play()
    }

    fun toggleRepeat() {
        val next = !_state.value.repeatOne
        player?.isLooping = next
        _state.value = _state.value.copy(repeatOne = next)
    }

    fun seekTo(ms: Long) {
        val p = player ?: return
        if (!_state.value.isPrepared) return
        val clamped = ms.coerceIn(0L, _state.value.durationMs.coerceAtLeast(0L))
        p.seekTo(clamped.toInt())
        _state.value = _state.value.copy(positionMs = clamped)
    }

    fun release() {
        pollJob?.cancel()
        pollJob = null
        audioHelper.abandonAudioFocus()
        releasePlayerOnly()
        _state.value = AudioPlayerState()
    }

    private fun loadTrack(path: String, index: Int, displayName: String? = null) {
        pollJob?.cancel()
        releasePlayerOnly()
        val title = displayName?.ifBlank { null } ?: path.substringAfterLast('/').ifEmpty { "Audio" }
        _state.value = AudioPlayerState(
            path = path,
            title = title,
            trackIndex = index,
            trackCount = playlist.size.coerceAtLeast(1),
            repeatOne = _state.value.repeatOne,
        )
        val mp = MediaPlayer()
        try {
            mp.apply {
                when {
                    path.startsWith("saf:") -> setDataSource(context, SafHost.documentUri(path))
                    path.startsWith("content://") -> setDataSource(context, Uri.parse(path))
                    else -> setDataSource(path)
                }
                isLooping = _state.value.repeatOne
                setOnPreparedListener { ready ->
                    _state.value = _state.value.copy(
                        isPrepared = true,
                        durationMs = ready.duration.toLong().coerceAtLeast(0L),
                    )
                    play()
                }
                setOnCompletionListener {
                    if (!_state.value.repeatOne) {
                        if (_state.value.hasNext) {
                            nextTrack()
                        } else {
                            _state.value = _state.value.copy(isPlaying = false, positionMs = 0L)
                            audioHelper.abandonAudioFocus()
                            seekTo(0L)
                        }
                    }
                }
                setOnErrorListener { _, what, extra ->
                    audioHelper.abandonAudioFocus()
                    _state.value = _state.value.copy(
                        isPrepared = false,
                        isPlaying = false,
                        error = "Cannot play audio ($what/$extra)",
                    )
                    true
                }
                prepareAsync()
            }
            player = mp
        } catch (t: Throwable) {
            mp.release()
            _state.value = _state.value.copy(error = t.message ?: "Unable to open audio")
        }
    }

    private fun play() {
        val mp = player ?: return
        if (!_state.value.isPrepared) return
        if (!audioHelper.requestAudioFocus()) return
        mp.start()
        _state.value = _state.value.copy(isPlaying = true)
        startPolling()
    }

    private fun pause() {
        val mp = player ?: return
        if (mp.isPlaying) mp.pause()
        _state.value = _state.value.copy(isPlaying = false)
        pollJob?.cancel()
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive && _state.value.isPlaying) {
                player?.let { mp ->
                    if (_state.value.isPrepared) {
                        _state.value = _state.value.copy(positionMs = mp.currentPosition.toLong())
                    }
                }
                delay(250L)
            }
        }
    }

    private fun releasePlayerOnly() {
        try {
            player?.stop()
        } catch (_: Throwable) {
        }
        try {
            player?.release()
        } catch (_: Throwable) {
        }
        player = null
    }

    private fun buildFolderPlaylist(path: String): List<String> {
        val parent = File(path).parentFile ?: return listOf(path)
        val siblings = parent.listFiles()
            ?.filter { it.isFile && AudioFormats.isAudioFilename(it.name) }
            ?.sortedBy { it.name.lowercase() }
            ?.map { it.absolutePath }
        return if (!siblings.isNullOrEmpty() && path in siblings) siblings else listOf(path)
    }
}
