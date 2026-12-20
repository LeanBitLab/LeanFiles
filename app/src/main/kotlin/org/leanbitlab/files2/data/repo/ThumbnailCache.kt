package org.leanbitlab.files2.data.repo

import org.leanbitlab.files2.host.SafHost
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalCoroutinesApi::class)
object ThumbnailCache {
    // 16 MB memory cap
    private const val MAX_CACHE_BYTES = 16 * 1024 * 1024
    private const val TARGET_SIZE_PX = 192
    private const val MAX_ASPECT = 3

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.byteCount
        }
    }

    private const val IMAGE_SLOTS = 2
    private const val VIDEO_SLOTS = 1
    private const val SYSTEM_BOX_SCALE = 2
    private const val MAX_FAILURES = 500
    private const val DISK_DIR = "thumbnails"

    /** Waiters are suspended, so a tile that leaves the screen cancels before doing any work. */
    /** Separate slots, so slow video decoders never hold up images. */
    internal val imagePermits = Semaphore(IMAGE_SLOTS)
    internal val videoPermits = Semaphore(VIDEO_SLOTS)
    private val failures = LruCache<String, Boolean>(MAX_FAILURES)
    private var disk: ThumbnailDiskCache? = null

    /** Saving runs on its own thread, so it neither delays a tile nor holds a load permit. */
    private val saveJob = SupervisorJob()
    private val saveScope = CoroutineScope(saveJob + Dispatchers.IO.limitedParallelism(1))

    internal suspend fun awaitSaves() = saveJob.children.toList().joinAll()

    /** [stamp] changes with the file's size or modification time, so a replaced file misses. */
    fun key(path: String, stamp: String, targetPx: Int = TARGET_SIZE_PX): String = "$path|$stamp|$targetPx"

    fun get(key: String): Bitmap? = synchronized(cache) {
        cache.get(key)
    }

    fun put(key: String, bitmap: Bitmap) = synchronized(cache) {
        cache.put(key, bitmap)
    }

    /** Clears memory and remembered failures; saved thumbnails stay on disk. */
    fun clear() {
        synchronized(cache) { cache.evictAll() }
        failures.evictAll()
    }

    private fun diskFor(context: Context): ThumbnailDiskCache = synchronized(cache) {
        disk ?: ThumbnailDiskCache(File(context.applicationContext.cacheDir, DISK_DIR)).also { disk = it }
    }

    /** [targetPx] is the length the thumbnail's shorter side should cover. */
    suspend fun loadThumbnail(
        context: Context,
        path: String,
        isVideo: Boolean,
        targetPx: Int = TARGET_SIZE_PX,
        stamp: String = "",
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = key(path, stamp, targetPx)
        get(key) ?: if (failures.get(key) != null) {
            null
        } else {
            // Saved copies are cheap to read, so they never wait for a decode slot.
            readSaved(context, key) ?: (if (isVideo) videoPermits else imagePermits).withPermit {
                ensureActive()
                get(key) ?: decode(context, key, path, isVideo, targetPx)
            }
        }
    }

    private fun readSaved(context: Context, key: String): Bitmap? =
        diskFor(context).read(key)?.also { put(key, it) }

    private fun decode(context: Context, key: String, path: String, isVideo: Boolean, targetPx: Int): Bitmap? {
        val bitmap = try {
            if (isVideo) {
                systemVideoThumbnail(context, path, targetPx) ?: decodeVideoThumbnail(context, path, targetPx)
            } else {
                decodeImageThumbnail(context, path, targetPx)
            }
        } catch (t: Throwable) {
            android.util.Log.w("LF_THUMB", "decode failed: $path", t)
            null
        }
        if (bitmap == null) {
            failures.put(key, true)
            return null
        }
        put(key, bitmap)
        val store = diskFor(context)
        saveScope.launch { store.write(key, bitmap) }
        return bitmap
    }

    /**
     * Android's media library thumbnail. Null (use the frame decoder instead) below Android 10,
     * for files the library does not list, and when the system cannot make one.
     */
    private fun systemVideoThumbnail(context: Context, path: String, targetPx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || path.startsWith("saf:")) return null
        return try {
            val uri = mediaStoreVideoUri(context, path) ?: return null
            // A larger box than the tile: the result fits inside it, so tall videos would be soft.
            val box = targetPx * SYSTEM_BOX_SCALE
            fitToTarget(context.contentResolver.loadThumbnail(uri, Size(box, box), null), targetPx)
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun mediaStoreVideoUri(context: Context, path: String): Uri? {
        val videos = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        @Suppress("DEPRECATION") // DATA is still the way to look up a file by its path.
        val where = "${MediaStore.Video.Media.DATA} = ?"
        return context.contentResolver
            .query(videos, arrayOf(MediaStore.Video.Media._ID), where, arrayOf(path), null)
            ?.use { if (it.moveToFirst()) ContentUris.withAppendedId(videos, it.getLong(0)) else null }
    }

    /** Downscales until the shorter side matches [targetPx]; very wide images are capped on the long side. */
    private fun fitToTarget(source: Bitmap, targetPx: Int): Bitmap {
        val scale = coverScale(source.width, source.height, targetPx)
        if (scale >= 1f) return source
        val width = (source.width * scale).roundToInt().coerceAtLeast(1)
        val height = (source.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, width, height, true)
        if (scaled != source) source.recycle()
        return scaled
    }

    private fun coverScale(width: Int, height: Int, targetPx: Int): Float = minOf(
        targetPx.toFloat() / minOf(width, height),
        (targetPx * MAX_ASPECT).toFloat() / max(width, height),
    )

    private fun decodeImageThumbnail(context: Context, path: String, targetPx: Int): Bitmap? {
        val isSaf = path.startsWith("saf:")
        val uri = if (isSaf) SafHost.documentUri(path) else null
        if (uri == null && !File(path).exists()) return null

        // Pass 1: Decode bounds
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
        } else {
            BitmapFactory.decodeFile(path, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        // Largest power of two that still leaves at least the target size
        val scale = coverScale(boundsOpts.outWidth, boundsOpts.outHeight, targetPx)
        var sampleSize = 1
        while (sampleSize * 2 * scale <= 1f) {
            sampleSize *= 2
        }

        // Pass 2: Decode bitmap
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }
        val decoded = if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            }
        } else {
            BitmapFactory.decodeFile(path, decodeOpts)
        }
        return decoded?.let { fitToTarget(it, targetPx) }
    }

    private fun decodeVideoThumbnail(context: Context, path: String, targetPx: Int): Bitmap? {
        val isSaf = path.startsWith("saf:")
        val uri = if (isSaf) SafHost.documentUri(path) else null
        if (uri == null && !File(path).exists()) return null
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri != null) {
                retriever.setDataSource(context, uri)
            } else {
                retriever.setDataSource(path)
            }
            val box = targetPx * MAX_ASPECT
            val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, box, box)
            } else {
                retriever.getFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            frame?.let { fitToTarget(it, targetPx) }
        } catch (t: Throwable) {
            android.util.Log.w("LF_THUMB", "video frame failed: $path", t)
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }
}
