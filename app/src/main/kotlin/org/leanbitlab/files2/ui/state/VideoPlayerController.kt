package org.leanbitlab.files2.ui.state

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

    private val audioHelper by lazy { VideoAudioHelper(context, ::pause) }
    private val brightnessHelper by lazy { VideoBrightnessHelper(context) }

    fun setSurface(surface: Surface?) {
        attachedSurface = surface
        player?.setSurface(surface)
    }

    fun open(path: String, displayName: String? = null) {
        release()
        val title = displayName?.ifBlank { null }
            ?: if (path.startsWith("saf:") || path.startsWith("content://")) {
                Uri.parse(path.removePrefix("saf:")).lastPathSegment ?: "Video"
            } else {
                File(path).name
            }

        _state.value = VideoPlayerState(path = path, title = title, isBuffering = true)
        brightnessHelper.captureOriginal()

        try {
            val mp = MediaPlayer().apply {
                if (path.startsWith("saf:")) {
                    setDataSource(context, Uri.parse(path.removePrefix("saf:")))
                } else if (path.startsWith("content://")) {
                    setDataSource(context, Uri.parse(path))
                } else {
                    setDataSource(path)
                }
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                attachedSurface?.let { setSurface(it) }

                setOnPreparedListener { preparedMp ->
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            durationMs = preparedMp.duration,
                            videoWidth = preparedMp.videoWidth,
                            videoHeight = preparedMp.videoHeight,
                        )
                    }
                    play()
                }

                setOnCompletionListener {
                    _state.update { it.copy(isPlaying = false, isCompleted = true, showControls = true) }
                    stopPositionPolling()
                    brightnessHelper.setWakeLock(false)
                }

                setOnErrorListener { _, what, extra ->
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            errorMessage = "Unable to play video (code: $what, extra: $extra)",
                        )
                    }
                    true
                }

                prepareAsync()
            }
            player = mp
        } catch (e: Exception) {
            _state.update {
                it.copy(isBuffering = false, errorMessage = e.message ?: "Failed to open video")
            }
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
        val target = (cur + deltaSeconds * 1000).coerceIn(0, _state.value.durationMs)
        seekTo(target)
        showFeedback(VideoGestureFeedback.Seek(target, deltaSeconds))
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

    fun adjustVolume(deltaFraction: Float) {
        val pct = audioHelper.adjust(deltaFraction)
        showFeedback(VideoGestureFeedback.Volume(pct))
    }

    fun toggleAspectRatio() {
        _state.update {
            it.copy(
                aspectRatio = if (it.aspectRatio == AspectRatioMode.FIT) AspectRatioMode.FILL else AspectRatioMode.FIT
            )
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

    private fun stopPositionPolling() {
        positionJob?.cancel()
        positionJob = null
    }

    fun release() {
        restoreOrientation()
        brightnessHelper.restore()
        brightnessHelper.setWakeLock(false)
        audioHelper.abandonAudioFocus()
        audioHelper.resetAdjustment()
        positionJob?.cancel()
        autoHideJob?.cancel()
        feedbackJob?.cancel()
        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {}
        player = null
        _state.value = VideoPlayerState()
    }
}
