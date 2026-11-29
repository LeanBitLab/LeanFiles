package org.leanbitlab.files2.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThumbnailCacheTest {

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "thumb_test_${System.currentTimeMillis()}").apply { mkdirs() }
        ThumbnailCache.clear()
    }

    @After
    fun tearDown() {
        ThumbnailCache.clear()
        tempDir.deleteRecursively()
    }

    @Test
    fun cachePutAndGet_returnsCachedBitmap() {
        val bmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val path = "/test/image.jpg"

        assertNull(ThumbnailCache.get(path))
        ThumbnailCache.put(path, bmp)

        val retrieved = ThumbnailCache.get(path)
        assertNotNull(retrieved)
        assertEquals(bmp, retrieved)
    }

    @Test
    fun clear_evictsAllEntries() {
        val bmp = Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888)
        ThumbnailCache.put("/test/1.png", bmp)
        ThumbnailCache.put("/test/2.png", bmp)

        ThumbnailCache.clear()
        assertNull(ThumbnailCache.get("/test/1.png"))
        assertNull(ThumbnailCache.get("/test/2.png"))
    }

    @Test
    fun loadThumbnail_decodesSampleImage() = runBlocking {
        val testImageFile = File(tempDir, "sample.png")
        val srcBmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            val paint = Paint().apply { color = Color.RED }
            canvas.drawRect(0f, 0f, 400f, 300f, paint)
        }
        FileOutputStream(testImageFile).use { out ->
            srcBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        val thumb = ThumbnailCache.loadThumbnail(context, testImageFile.absolutePath, isVideo = false, targetPx = 192)
        assertNotNull(thumb)
        assertTrue(thumb!!.width <= 400)
        assertTrue(thumb.height <= 300)

        // Verify it was placed in cache
        val fromCache = ThumbnailCache.get(ThumbnailCache.key(testImageFile.absolutePath, "", 192))
        assertNotNull(fromCache)
        assertEquals(thumb, fromCache)
    }

    @Test
    fun loadThumbnail_shorterSideCoversTarget() = runBlocking {
        val wide = pngFile("wide.png", 1600, 800)
        val thumb = ThumbnailCache.loadThumbnail(context, wide.absolutePath, isVideo = false, targetPx = 100)
        assertEquals(200, thumb?.width)
        assertEquals(100, thumb?.height)
    }

    @Test
    fun loadThumbnail_panoramaIsCappedOnLongSide() = runBlocking {
        val panorama = pngFile("panorama.png", 2000, 100)
        val thumb = ThumbnailCache.loadThumbnail(context, panorama.absolutePath, isVideo = false, targetPx = 100)
        assertEquals(300, thumb?.width)
    }

    @Test
    fun loadThumbnail_savedCopySurvivesMemoryClear() = runBlocking {
        val image = pngFile("saved.png", 400, 400)
        val path = image.absolutePath
        assertNotNull(ThumbnailCache.loadThumbnail(context, path, isVideo = false, stamp = "disk-a"))
        ThumbnailCache.awaitSaves()
        ThumbnailCache.clear()
        image.delete()

        assertNotNull(ThumbnailCache.loadThumbnail(context, path, isVideo = false, stamp = "disk-a"))
        assertNull(ThumbnailCache.loadThumbnail(context, path, isVideo = false, stamp = "disk-b"))
    }

    @Test
    fun savedThumbnail_loadsWhileEverySlotIsBusy() = runBlocking {
        val path = pngFile("busy.png", 400, 400).absolutePath
        assertNotNull(ThumbnailCache.loadThumbnail(context, path, isVideo = false, stamp = "busy"))
        ThumbnailCache.awaitSaves()
        ThumbnailCache.clear()

        holdingAll(ThumbnailCache.imagePermits) {
            holdingAll(ThumbnailCache.videoPermits) {
                assertNotNull(withTimeout(5_000) { ThumbnailCache.loadThumbnail(context, path, isVideo = false, stamp = "busy") })
            }
        }
    }

    @Test
    fun busyVideoSlot_doesNotBlockImages() = runBlocking {
        val path = pngFile("free.png", 400, 400).absolutePath
        holdingAll(ThumbnailCache.videoPermits) {
            assertNotNull(withTimeout(5_000) { ThumbnailCache.loadThumbnail(context, path, isVideo = false, stamp = "free") })
        }
    }

    @Test
    fun slots_areTwoForImagesAndOneForVideos() {
        assertEquals(2, ThumbnailCache.imagePermits.availablePermits)
        assertEquals(1, ThumbnailCache.videoPermits.availablePermits)
    }

    private suspend fun holdingAll(slots: Semaphore, block: suspend () -> Unit) {
        var held = 0
        while (slots.tryAcquire()) held++
        try {
            block()
        } finally {
            repeat(held) { slots.release() }
        }
    }

    @Test
    fun loadThumbnail_failureIsRememberedUntilStampChanges() = runBlocking {
        val file = File(tempDir, "later.png").apply { delete() }
        assertNull(ThumbnailCache.loadThumbnail(context, file.absolutePath, isVideo = false, stamp = "fail-a"))
        pngFile("later.png", 200, 200)

        assertNull(ThumbnailCache.loadThumbnail(context, file.absolutePath, isVideo = false, stamp = "fail-a"))
        assertNotNull(ThumbnailCache.loadThumbnail(context, file.absolutePath, isVideo = false, stamp = "fail-b"))
    }

    @Test
    fun diskCache_removesLeastRecentlyUsedWhenOverCap() {
        val dir = File(tempDir, "disk")
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val probe = ThumbnailDiskCache(dir)
        probe.write("probe", bmp)
        val entryBytes = dir.listFiles().orEmpty().sumOf { it.length() }
        dir.deleteRecursively()

        val store = ThumbnailDiskCache(dir, maxBytes = entryBytes * 5 / 2)
        store.write("old", bmp)
        dir.listFiles().orEmpty().forEach { it.setLastModified(1_000L) }
        store.write("mid", bmp)
        store.write("new", bmp)

        assertNull(store.read("old"))
        assertNotNull(store.read("new"))
        assertTrue(dir.listFiles().orEmpty().sumOf { it.length() } <= entryBytes * 5 / 2)
    }

    private fun pngFile(name: String, width: Int, height: Int): File {
        val file = File(tempDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    @Test
    fun loadThumbnail_nonExistentFile_returnsNull() = runBlocking {
        val result = ThumbnailCache.loadThumbnail(context, "/does/not/exist.jpg", isVideo = false)
        assertNull(result)
    }
}
