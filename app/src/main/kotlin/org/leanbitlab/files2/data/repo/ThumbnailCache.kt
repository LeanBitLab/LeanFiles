package org.leanbitlab.files2.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import kotlin.math.max

object ThumbnailCache {
    // 16 MB memory cap
    private const val MAX_CACHE_BYTES = 16 * 1024 * 1024
    private const val TARGET_SIZE_PX = 192

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.byteCount
        }
    }

    fun get(path: String): Bitmap? = synchronized(cache) {
        cache.get(path)
    }

    fun put(path: String, bitmap: Bitmap) = synchronized(cache) {
        cache.put(path, bitmap)
    }

    fun clear() = synchronized(cache) {
        cache.evictAll()
    }

    suspend fun loadThumbnail(
        context: Context,
        path: String,
        isVideo: Boolean,
        targetPx: Int = TARGET_SIZE_PX,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cached = get(path)
        if (cached != null) return@withContext cached

        val bitmap = try {
            if (isVideo) {
                decodeVideoThumbnail(context, path, targetPx)
            } else {
                decodeImageThumbnail(context, path, targetPx)
            }
        } catch (_: Throwable) {
            null
        }

        if (bitmap != null) {
            put(path, bitmap)
        }
        bitmap
    }

    private fun decodeImageThumbnail(context: Context, path: String, targetPx: Int): Bitmap? {
        val isSaf = path.startsWith("saf:")
        val uri = if (isSaf) Uri.parse(path.removePrefix("saf:")) else null

        fun openStream(): InputStream? = if (uri != null) {
            context.contentResolver.openInputStream(uri)
        } else {
            val file = File(path)
            if (file.exists() && file.canRead()) file.inputStream() else null
        }

        // Pass 1: Decode bounds
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream()?.use { BitmapFactory.decodeStream(it, null, boundsOpts) } ?: return null
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        // Calculate inSampleSize
        val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
        var sampleSize = 1
        while (maxDim / (sampleSize * 2) >= targetPx) {
            sampleSize *= 2
        }

        // Pass 2: Decode bitmap
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return openStream()?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
    }

    private fun decodeVideoThumbnail(context: Context, path: String, targetPx: Int): Bitmap? {
        val isSaf = path.startsWith("saf:")
        val uri = if (isSaf) Uri.parse(path.removePrefix("saf:")) else null
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri != null) {
                retriever.setDataSource(context, uri)
            } else {
                retriever.setDataSource(path)
            }
            val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, targetPx, targetPx)
            } else {
                retriever.getFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            if (frame != null && (frame.width > targetPx || frame.height > targetPx)) {
                val scale = targetPx.toFloat() / max(frame.width, frame.height)
                val scaledW = (frame.width * scale).toInt().coerceAtLeast(1)
                val scaledH = (frame.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(frame, scaledW, scaledH, true)
            } else {
                frame
            }
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {}
        }
    }
}
