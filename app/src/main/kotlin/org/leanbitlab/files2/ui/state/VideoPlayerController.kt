package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.host.SafHost
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.leanbitlab.files2.data.model.AspectRatioMode
import org.leanbitlab.files2.data.model.VideoGestureFeedback
import org.leanbitlab.files2.data.model.VideoPlayerState
import org.leanbitlab.files2.data.model.VideoPlaylistItem
import java.io.File
import kotlin.math.roundToInt

class VideoPlayerController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(VideoPlayerState())
    val state: StateFlow<VideoPlayerState> = _state.asStateFlow()

    private var player: MediaPlayer? = null
    private var attachedSurface: Surface? = null
    private var boundActivity: Activity? = null
    private var positionJob: Job? = null
    private var autoHideJob: Job? = null
    private var feedbackJob: Job? = null
    private var playlist: List<VideoPlaylistItem> = emptyList()

    private val audioHelper by lazy { VideoAudioHelper(context, ::pause) }
    private val brightnessHelper by lazy { VideoBrightnessHelper(context) }

    fun setSurface(surface: Surface?) {
        attachedSurface = surface
        player?.setSurface(surface)
    }

    fun open(path: String, displayName: String? = null, items: List<VideoPlaylistItem> = emptyList()) {
        release()
        brightnessHelper.captureOriginal()
        playlist = items.ifEmpty { listOf(VideoPlaylistItem(path, resolveTitle(path, displayName))) }
        val idx = playlist.indexOfFirst { it.path == path }.coerceAtLeast(0)
        loadVideo(playlist[idx].path, idx, displayName ?: playlist[idx].title)
    }

    fun previousVideo() = stepVideo(-1)
    fun nextVideo() = stepVideo(1)

    private fun stepVideo(delta: Int) {
        val idx = _state.value.trackIndex + delta
        if (idx in playlist.indices) loadVideo(playlist[idx].path, idx, playlist[idx].title)
    }

    private fun resolveTitle(path: String, displayName: String?): String =
        displayName?.ifBlank { null }
            ?: if (path.startsWith("saf:") || path.startsWith("content://")) {
                Uri.parse(path.removePrefix("saf:")).lastPathSegment ?: "Video"
            } else File(path).name

    private fun loadVideo(path: String, index: Int, displayName: String? = null) {
        releasePlayerOnly()
        val prevState = _state.value
        val title = resolveTitle(path, displayName)
        _state.value = VideoPlayerState(
            path = path,
            title = title,
            trackIndex = index,
            trackCount = playlist.size.coerceAtLeast(1),
            // Only the first open shows "Loading..."; stepping keeps the old size so the surface does not jump.
            isBuffering = prevState.path.isEmpty(),
            videoWidth = prevState.videoWidth,
            videoHeight = prevState.videoHeight,
            aspectRatio = prevState.aspectRatio,
            isOrientationLocked = prevState.isOrientationLocked,
            isMuted = prevState.isMuted,
        )

        val mp = MediaPlayer()
        try {
            mp.apply {
                when {
                    path.startsWith("saf:") -> setDataSource(context, SafHost.documentUri(path))
                    path.startsWith("content://") -> setDataSource(context, Uri.parse(path))
                    else -> setDataSource(path)
                }
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                if (prevState.isMuted) setVolume(0f, 0f)
                attachedSurface?.let { setSurface(it) }
                setOnPreparedListener { mp ->
                    _state.update {
                        it.copy(isBuffering = false, durationMs = mp.duration, videoWidth = mp.videoWidth, videoHeight = mp.videoHeight)
                    }
                    play()
                }
                setOnCompletionListener {
                    _state.update { it.copy(isPlaying = false, isCompleted = true, showControls = true) }
                    stopPlaybackHelpers()
                }
                setOnErrorListener { _, what, extra ->
                    stopPlaybackHelpers()
                    _state.update { it.copy(isBuffering = false, isPlaying = false, errorMessage = "Unable to play video (code: $what, extra: $extra)") }
                    true
                }
                prepareAsync()
            }
            player = mp
        } catch (e: Exception) {
            mp.release()
            _state.update { it.copy(isBuffering = false, errorMessage = e.message ?: "Failed to open video") }
        }
    }

    fun play() {
        val mp = player ?: return
        if (audioHelper.requestAudioFocus()) {
            mp.start()
            _state.update { it.copy(isPlaying = true, isCompleted = false) }
            startPositionPolling()
            brightnessHelper.setWakeLock(true)
            scheduleAutoHide()
        }
    }

    fun pause() {
        player?.pause()
        _state.update { it.copy(isPlaying = false) }
        stopPositionPolling()
        autoHideJob?.cancel()
        brightnessHelper.setWakeLock(false)
    }

    fun togglePlayPause() {
        when {
            _state.value.isCompleted -> {
                seekTo(0)
                play()
            }
            _state.value.isPlaying -> pause()
            else -> play()
        }
    }

    fun seekTo(positionMs: Int) {
        val duration = _state.value.durationMs
        val clamped = positionMs.coerceIn(0, if (duration > 0) duration else 0)
        player?.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped, isCompleted = false) }
        scheduleAutoHide()
    }

    fun skipRelative(deltaSeconds: Int) {
        val cur = _state.value.positionMs
        val target = (cur + deltaSeconds * 1000).coerceIn(0, _state.value.durationMs.coerceAtLeast(0))
        seekTo(target)
        showFeedback(VideoGestureFeedback.Seek(target, deltaSeconds))
    }

    /** One step of a horizontal swipe: moves by [stepSeconds], and the overlay shows the swipe total. */
    fun scrubRelative(stepSeconds: Int, totalSeconds: Int) {
        val target = (_state.value.positionMs + stepSeconds * 1000).coerceIn(0, _state.value.durationMs.coerceAtLeast(0))
        seekTo(target)
        showFeedback(VideoGestureFeedback.Seek(target, totalSeconds))
    }

    fun bindActivity(activity: Activity?) {
        boundActivity = activity
        brightnessHelper.bindActivity(activity)
    }

    fun unbindActivity() {
        restoreOrientation()
        boundActivity = null
        brightnessHelper.unbindActivity()
    }

    fun toggleOrientationLock() {
        val next = !_state.value.isOrientationLocked
        _state.update { it.copy(isOrientationLocked = next) }
        boundActivity?.let { act ->
            act.requestedOrientation = if (next) {
                ActivityInfo.SCREEN_ORIENTATION_LOCKED
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    private fun restoreOrientation() {
        if (_state.value.isOrientationLocked) {
            boundActivity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            _state.update { it.copy(isOrientationLocked = false) }
        }
    }

    fun adjustBrightness(deltaFraction: Float) {
        val pct = brightnessHelper.adjust(deltaFraction)
        showFeedback(VideoGestureFeedback.Brightness(pct))
    }

    /** Silences this player only (not the system stream); stays on across videos until toggled off. */
    fun toggleMute() = setMuted(!_state.value.isMuted)

    private fun setMuted(muted: Boolean) {
        player?.setVolume(if (muted) 0f else 1f, if (muted) 0f else 1f)
        _state.update { it.copy(isMuted = muted) }
    }

    fun adjustVolume(deltaFraction: Float) {
        if (_state.value.isMuted) setMuted(false)
        val pct = audioHelper.adjust(deltaFraction)
        showFeedback(VideoGestureFeedback.Volume(pct))
    }

    fun toggleAspectRatio() {
        _state.update {
            it.copy(aspectRatio = if (it.aspectRatio == AspectRatioMode.FIT) AspectRatioMode.FILL else AspectRatioMode.FIT)
        }
    }

    fun toggleControls() {
        val next = !_state.value.showControls
        _state.update { it.copy(showControls = next) }
        if (next && _state.value.isPlaying) scheduleAutoHide() else autoHideJob?.cancel()
    }

    fun pingControls() {
        audioHelper.resetAdjustment()
        _state.update { it.copy(showControls = true) }
        if (_state.value.isPlaying) scheduleAutoHide()
    }

    private fun showFeedback(feedback: VideoGestureFeedback) {
        _state.update { it.copy(gestureFeedback = feedback) }
        feedbackJob?.cancel()
        feedbackJob = scope.launch {
            delay(1200L)
            _state.update { it.copy(gestureFeedback = null) }
        }
    }

    private fun scheduleAutoHide() {
        autoHideJob?.cancel()
        autoHideJob = scope.launch {
            delay(3000L)
            _state.update { it.copy(showControls = false) }
        }
    }

    private fun startPositionPolling() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive) {
                player?.let { mp ->
                    if (mp.isPlaying) {
                        _state.update { it.copy(positionMs = mp.currentPosition) }
                    }
                }
                delay(250L)
            }
        }
    }

    private fun stopPlaybackHelpers() {
        stopPositionPolling()
        brightnessHelper.setWakeLock(false)
        audioHelper.abandonAudioFocus()
    }

    private fun stopPositionPolling() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun releasePlayerOnly() {
        audioHelper.abandonAudioFocus()
        audioHelper.resetAdjustment()
        positionJob?.cancel()
        autoHideJob?.cancel()
        feedbackJob?.cancel()
        brightnessHelper.setWakeLock(false)
        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {}
        player = null
    }

    fun release() {
        restoreOrientation()
        brightnessHelper.restore()
        releasePlayerOnly()
        playlist = emptyList()
        _state.value = VideoPlayerState()
    }
}
