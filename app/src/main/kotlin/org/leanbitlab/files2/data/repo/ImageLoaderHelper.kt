package org.leanbitlab.files2.data.repo

import org.leanbitlab.files2.host.SafHost
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import org.leanbitlab.files2.data.model.ExifSummary
import org.leanbitlab.files2.data.model.ImageFormats
import org.leanbitlab.files2.data.model.ImageLoadResult
import java.io.File
import java.io.InputStream
import kotlin.math.roundToInt
import kotlin.math.sqrt

object ImageLoaderHelper {
    // 16 MB maximum bitmap pixel buffer (4 Mpixels at 4 bytes per pixel ARGB_8888)
    const val MAX_PIXEL_COUNT = 4_194_304

    // Cross-reference: core/src/algo/sample.zig <-> app/.../ImageLoaderHelper.kt (inSampleSize)
    fun computeInSampleSize(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Int {
        if (dstW <= 0 || dstH <= 0 || srcW <= 0 || srcH <= 0) return 1
        var s = 1
        while ((s * 2L) * dstW <= srcW && (s * 2L) * dstH <= srcH) {
            s *= 2
        }
        return s
    }

    fun calculateTargetDimensions(srcW: Int, srcH: Int, viewportW: Int, viewportH: Int): Pair<Int, Int> {
        if (srcW <= 0 || srcH <= 0) return Pair(1, 1)
        val maxTargetW = (if (viewportW > 0) viewportW * 2 else srcW).coerceAtLeast(1080)
        val maxTargetH = (if (viewportH > 0) viewportH * 2 else srcH).coerceAtLeast(1920)

        var targetW = srcW.coerceAtMost(maxTargetW)
        var targetH = (srcH.toLong() * targetW / srcW).toInt().coerceAtLeast(1)

        if (targetH > maxTargetH) {
            targetH = maxTargetH
            targetW = (srcW.toLong() * targetH / srcH).toInt().coerceAtLeast(1)
        }

        val pixelCount = targetW.toLong() * targetH
        if (pixelCount > MAX_PIXEL_COUNT) {
            val scale = sqrt(MAX_PIXEL_COUNT.toDouble() / pixelCount)
            targetW = (targetW * scale).toInt().coerceAtLeast(1)
            targetH = (targetH * scale).toInt().coerceAtLeast(1)
            while (targetW.toLong() * targetH > MAX_PIXEL_COUNT) {
                if (targetW >= targetH && targetW > 1) {
                    targetW--
                } else if (targetH > 1) {
                    targetH--
                } else {
                    break
                }
            }
        }

        return Pair(targetW, targetH)
    }

    /**
     * Rounds a JPEG decode target DOWN to the nearest DCT-supported scale (1/1, 1/2, 1/4, 1/8 of the
     * source, dimensions rounded up as libjpeg does). A non-aligned target makes the decoder build a
     * full-resolution intermediate (measured: 4000x3000 to 2160x1620 spikes Native Heap by ~49 MB,
     * 4000x3000 to 2000x1500 by ~11 MB). Never rounds up. Trade-off: up to 2x fewer pixels than the
     * unaligned target, visible as softness at 5x zoom. Returns the input when no scale fits.
     */
    fun alignToJpegScale(srcW: Int, srcH: Int, targetW: Int, targetH: Int): Pair<Int, Int> {
        if (srcW <= 0 || srcH <= 0 || targetW <= 0 || targetH <= 0) return Pair(targetW, targetH)
        for (denom in intArrayOf(1, 2, 4, 8)) {
            val w = (srcW + denom - 1) / denom
            val h = (srcH + denom - 1) / denom
            if (w <= targetW && h <= targetH) return Pair(w, h)
        }
        return Pair(targetW, targetH)
    }

    private fun parseContentUri(path: String): Uri? = when {
        path.startsWith("saf:") -> SafHost.documentUri(path)
        path.startsWith("content://") -> Uri.parse(path)
        else -> null
    }

    fun load(context: Context, path: String, viewportW: Int, viewportH: Int): ImageLoadResult {
        return try {
            val uri = parseContentUri(path)
            val mime = if (uri != null) runCatching { context.contentResolver.getType(uri) }.getOrNull() else null
            val isGif = mime.equals("image/gif", ignoreCase = true) ||
                path.substringAfterLast('.', "").equals("gif", ignoreCase = true)

            val res = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                loadModern(context, path, uri, isGif, viewportW, viewportH)
            } else {
                loadLegacy(context, path, uri, viewportW, viewportH)
            }
            android.util.Log.i("LFViewer", "load path=$path result=$res")
            res
        } catch (e: Throwable) {
            ImageLoadResult.Error(e.message ?: "Failed to decode image")
        }
    }

    private fun loadModern(
        context: Context,
        path: String,
        uri: Uri?,
        isGif: Boolean,
        viewportW: Int,
        viewportH: Int,
    ): ImageLoadResult {
        val source = if (uri != null) {
            ImageDecoder.createSource(context.contentResolver, uri)
        } else {
            ImageDecoder.createSource(File(path))
        }

        if (isGif) {
            val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                val (w, h) = calculateTargetDimensions(info.size.width, info.size.height, viewportW, viewportH)
                decoder.setTargetSize(w, h)
            }
            if (drawable is AnimatedImageDrawable) {
                drawable.start()
            }
            return ImageLoadResult.Success.Animated(
                drawable = drawable,
                width = drawable.intrinsicWidth.coerceAtLeast(1),
                height = drawable.intrinsicHeight.coerceAtLeast(1),
                mimeType = "image/gif",
            )
        }

        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val srcSize = info.size
            val (targetW, targetH) = calculateTargetDimensions(srcSize.width, srcSize.height, viewportW, viewportH)
            val (alignedW, alignedH) = if (info.mimeType == "image/jpeg") {
                alignToJpegScale(srcSize.width, srcSize.height, targetW, targetH)
            } else {
                Pair(targetW, targetH)
            }
            decoder.setTargetSize(alignedW, alignedH)
            // Explicit for clarity: ALLOCATOR_DEFAULT already selects hardware on API 28+ for
            // eligible stills (measured A/B: peak PSS identical within sampling noise).
            decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
        }

        return ImageLoadResult.Success.Still(
            bitmap = bitmap,
            width = bitmap.width,
            height = bitmap.height,
            mimeType = ImageFormats.mimeTypeFor(path),
        )
    }

    private fun loadLegacy(
        context: Context,
        path: String,
        uri: Uri?,
        viewportW: Int,
        viewportH: Int,
    ): ImageLoadResult {
        fun openStream(): InputStream? = if (uri != null) {
            context.contentResolver.openInputStream(uri)
        } else {
            File(path).inputStream()
        }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        (openStream() ?: return ImageLoadResult.Error("Unable to open input stream")).use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }

        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) return ImageLoadResult.Error("Invalid image bounds")

        val (targetW, targetH) = calculateTargetDimensions(srcW, srcH, viewportW, viewportH)
        val sampleSize = computeInSampleSize(srcW, srcH, targetW, targetH)

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        var decoded = openStream()?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: return ImageLoadResult.Error("Decoding failed")

        val rotation = readExifOrientation(context, path, uri)
        if (rotation != 0) {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated != decoded) {
                decoded.recycle()
                decoded = rotated
            }
        }

        // The target was sized before rotating, so a quarter turn swaps its sides.
        val sideways = rotation == 90 || rotation == 270
        val boxW = if (sideways) targetH else targetW
        val boxH = if (sideways) targetW else targetH
        if (decoded.width > boxW * 1.2f || decoded.height > boxH * 1.2f) {
            val scaled = Bitmap.createScaledBitmap(decoded, boxW, boxH, true)
            if (scaled != decoded) {
                decoded.recycle()
                decoded = scaled
            }
        }

        return ImageLoadResult.Success.Still(
            bitmap = decoded,
            width = decoded.width,
            height = decoded.height,
            mimeType = boundsOpts.outMimeType ?: ImageFormats.mimeTypeFor(path),
        )
    }

    fun readExifOrientation(context: Context, path: String, uri: Uri?): Int {
        return try {
            val exif = if (uri != null) {
                context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
            } else {
                ExifInterface(path)
            } ?: return 0

            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (t: Throwable) {
            android.util.Log.w("LFViewer", "exif orientation failed: $path", t)
            0
        }
    }

    fun readExifSummary(context: Context, path: String): ExifSummary? {
        return try {
            val uri = parseContentUri(path)
            val exif = if (uri != null) {
                context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
            } else {
                ExifInterface(path)
            } ?: return null

            val make = exif.getAttribute(ExifInterface.TAG_MAKE)
            val model = exif.getAttribute(ExifInterface.TAG_MODEL)
            val cameraModel = when {
                make != null && model != null -> "$make $model"
                model != null -> model
                make != null -> make
                else -> null
            }

            val width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
            val height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
            val dimensions = if (width > 0 && height > 0) "${width}x${height}" else null

            val dateTime = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)

            val iso = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
            val exp = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)
            val exposureTime = exp?.toDoubleOrNull()?.let {
                if (it < 1.0 && it > 0.0) "1/${(1.0 / it).roundToInt()}s" else "${it}s"
            } ?: exp

            val fNum = exif.getAttribute(ExifInterface.TAG_F_NUMBER)
            val fNumber = fNum?.toDoubleOrNull()?.let { "f/$it" } ?: fNum

            val focal = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)
            val focalLength = focal?.toDoubleOrNull()?.let { "${it}mm" } ?: focal

            val latLong = FloatArray(2)
            val hasGps = exif.getLatLong(latLong)
            val gpsCoordinates = if (hasGps) "${latLong[0]}, ${latLong[1]}" else null

            ExifSummary(
                cameraModel = cameraModel,
                dimensions = dimensions,
                dateTime = dateTime,
                exposureTime = exposureTime,
                fNumber = fNumber,
                iso = iso,
                focalLength = focalLength,
                gpsCoordinates = gpsCoordinates,
            )
        } catch (t: Throwable) {
            android.util.Log.w("LFViewer", "exif details failed: $path", t)
            null
        }
    }
}
