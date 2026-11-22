package org.leanbitlab.files2.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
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
        val fromCache = ThumbnailCache.get(testImageFile.absolutePath)
        assertNotNull(fromCache)
        assertEquals(thumb, fromCache)
    }

    @Test
    fun loadThumbnail_nonExistentFile_returnsNull() = runBlocking {
        val result = ThumbnailCache.loadThumbnail(context, "/does/not/exist.jpg", isVideo = false)
        assertNull(result)
    }
}
