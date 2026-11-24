package org.leanbitlab.files2.ui.state

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import kotlin.math.roundToInt

fun findActivity(ctx: Context): Activity? {
    var c = ctx
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

class VideoAudioHelper(
    context: Context,
    onFocusLost: () -> Unit,
) {
    private val audioManager by lazy { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private var audioFocusRequest: AudioFocusRequest? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focus ->
        when (focus) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> onFocusLost()
        }
    }

    fun requestAudioFocus(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            audioFocusRequest = req
            audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusChangeListener)
        }
        audioFocusRequest = null
    }

    fun getVolume(): Int = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    fun getMaxVolume(): Int = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    fun setVolume(volume: Int) {
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume.coerceIn(0, getMaxVolume()), 0)
    }

    private var currentFraction: Float = -1f

    fun adjust(deltaFraction: Float): Int {
        val maxVol = getMaxVolume()
        if (currentFraction < 0f) {
            currentFraction = if (maxVol > 0) getVolume().toFloat() / maxVol else 0.5f
        }
        currentFraction = (currentFraction + deltaFraction).coerceIn(0f, 1f)
        val targetStep = (currentFraction * maxVol).roundToInt()
        setVolume(targetStep)
        return (currentFraction * 100).roundToInt()
    }

    fun resetAdjustment() {
        currentFraction = -1f
    }
}

class VideoBrightnessHelper(private val context: Context) {
    private var activity: Activity? = null
    private var originalBrightness: Float = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    private var currentBrightness: Float = -1f

    fun bindActivity(act: Activity?) {
        activity = act
        act?.let {
            originalBrightness = it.window.attributes.screenBrightness
        }
    }

    fun unbindActivity() {
        restore()
        activity = null
    }

    fun captureOriginal() {
        activity?.let { act ->
            originalBrightness = act.window.attributes.screenBrightness
        }
    }

    fun adjust(deltaFraction: Float): Int {
        val act = activity ?: return 50
        if (currentBrightness < 0f) {
            val winBrightness = act.window.attributes.screenBrightness
            val initial = if (winBrightness in 0.01f..1.0f) {
                winBrightness
            } else {
                try {
                    Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
                } catch (_: Exception) {
                    0.5f
                }
            }
            currentBrightness = initial
        }

        currentBrightness = (currentBrightness + deltaFraction).coerceIn(0.01f, 1.0f)
        val lp = act.window.attributes
        lp.screenBrightness = currentBrightness
        act.window.attributes = lp
        return (currentBrightness * 100).roundToInt()
    }

    fun restore() {
        activity?.let { act ->
            val lp = act.window.attributes
            lp.screenBrightness = originalBrightness
            act.window.attributes = lp
        }
        currentBrightness = -1f
    }

    fun setWakeLock(enable: Boolean) {
        activity?.let { act ->
            if (enable) {
                act.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}
