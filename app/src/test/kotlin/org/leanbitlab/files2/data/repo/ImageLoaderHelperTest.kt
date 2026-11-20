package org.leanbitlab.files2.data.repo

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.ImageFormats
import org.leanbitlab.files2.data.model.ImageLoadResult
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageLoaderHelperTest {

    private val minimalGifBytes = byteArrayOf(
        0x47, 0x49, 0x46, 0x38, 0x39, 0x61, // GIF89a
        0x01, 0x00, 0x01, 0x00,             // 1x1
        0x80.toByte(), 0x00, 0x00,          // flags, bg, aspect
        0x00, 0x00, 0x00,                   // color 0: black
        0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), // color 1: white
        0x21, 0xF9.toByte(), 0x04, 0x00, 0x00, 0x00, 0x00, 0x00, // Graphic Control Extension
        0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, // Image Descriptor
        0x02, 0x02, 0x44, 0x01, 0x00,       // Image Data
        0x3B                                // Trailer
    )

    private fun naiveSampleOracle(sw: Int, sh: Int, dw: Int, dh: Int): Int {
        if (dw <= 0 || dh <= 0 || sw <= 0 || sh <= 0) return 1
        var best = 1
        var s = 1L
        while (s <= kotlin.math.max(sw, sh)) {
            if (s * dw <= sw && s * dh <= sh) {
                best = s.toInt()
            }
            s *= 2
        }
        return best
    }

    @Test
    fun testSampleAnchorVectorsParityWithZig() {
        assertEquals(4, ImageLoaderHelper.computeInSampleSize(1000, 500, 100, 100))
        assertEquals(2, ImageLoaderHelper.computeInSampleSize(1000, 500, 100, 200))
        assertEquals(8, ImageLoaderHelper.computeInSampleSize(4000, 3000, 200, 200))
        assertEquals(1, ImageLoaderHelper.computeInSampleSize(100, 100, 200, 200))
        assertEquals(4, ImageLoaderHelper.computeInSampleSize(1920, 1080, 256, 256))

        assertEquals(1, ImageLoaderHelper.computeInSampleSize(1000, 500, 0, 100))
        assertEquals(1, ImageLoaderHelper.computeInSampleSize(0, 0, 100, 100))
    }

    @Test
    fun testSampleDifferentialVsExhaustiveOracle5000Cases() {
        val random = Random(12345)
        for (i in 0 until 5000) {
            val sw = random.nextInt(8000) + 1
            val sh = random.nextInt(8000) + 1
            val dw = random.nextInt(2000)
            val dh = random.nextInt(2000)

            val expected = naiveSampleOracle(sw, sh, dw, dh)
            val actual = ImageLoaderHelper.computeInSampleSize(sw, sh, dw, dh)
            assertEquals("Mismatch for sw=$sw, sh=$sh, dw=$dw, dh=$dh", expected, actual)
        }
    }

    @Test
    fun testTargetDimensionsRespectMaxPixelCeiling() {
        val maxPixels = ImageLoaderHelper.MAX_PIXEL_COUNT.toLong()
        val maxBytes = maxPixels * 4L

        // Unbounded viewport (0, 0) for 12MP (4000x3000)
        val (rawW, rawH) = ImageLoaderHelper.calculateTargetDimensions(4000, 3000, 0, 0)
        val rawPixels = rawW.toLong() * rawH
        assertTrue("Raw 12MP pixels $rawPixels must be <= $maxPixels", rawPixels <= maxPixels)
        assertTrue("Raw 12MP bytes ${rawPixels * 4} must be <= $maxBytes", rawPixels * 4 <= maxBytes)

        // Viewport-constrained phone photo (4000x3000) in 1080x1920
        val (phoneW, phoneH) = ImageLoaderHelper.calculateTargetDimensions(4000, 3000, 1080, 1920)
        val phonePixels = phoneW.toLong() * phoneH
        assertTrue("Phone pixels $phonePixels must be <= $maxPixels", phonePixels <= maxPixels)
        assertTrue("Phone bytes ${phonePixels * 4} must be <= $maxBytes", phonePixels * 4 <= maxBytes)

        // Enormous 100MP image (10000x10000) in 1080x1920 viewport
        val (targetW, targetH) = ImageLoaderHelper.calculateTargetDimensions(10000, 10000, 1080, 1920)
        val pixelCount = targetW.toLong() * targetH
        assertTrue("100MP pixel count $pixelCount must not exceed MAX_PIXEL_COUNT", pixelCount <= maxPixels)
        assertEquals(targetW, targetH)

        // Panoramic image 12000x2000
        val (panoW, panoH) = ImageLoaderHelper.calculateTargetDimensions(12000, 2000, 1080, 1920)
        val panoPixels = panoW.toLong() * panoH
        assertTrue("Pano pixel count must not exceed 16MB ceiling", panoPixels <= maxPixels)
        assertTrue("Pano bytes must not exceed 16MB ceiling", panoPixels * 4 <= maxBytes)

        // Randomized oracle over 5,000 arbitrary dimensions asserting strict <= 16 MiB invariant
        val rng = Random(99999)
        for (i in 0 until 5000) {
            val sw = rng.nextInt(25000) + 1
            val sh = rng.nextInt(25000) + 1
            val vw = if (rng.nextBoolean()) 0 else rng.nextInt(2000) + 1
            val vh = if (rng.nextBoolean()) 0 else rng.nextInt(4000) + 1
            val (w, h) = ImageLoaderHelper.calculateTargetDimensions(sw, sh, vw, vh)
            val pCount = w.toLong() * h
            assertTrue("Oracle failed for sw=$sw sh=$sh vw=$vw vh=$vh: $pCount > $maxPixels", pCount <= maxPixels)
            assertTrue("Byte ceiling breached for sw=$sw sh=$sh: ${pCount * 4} > $maxBytes", pCount * 4 <= maxBytes)
            assertTrue("Dimension must be >= 1", w >= 1 && h >= 1)
        }
    }

    @Test
    fun testAlignToJpegScaleRoundsDownToDctScale() {
        // Fixture: 4000x3000 targeted at 2160x1620 must align to the clean 1/2 scale, never up.
        assertEquals(Pair(2000, 1500), ImageLoaderHelper.alignToJpegScale(4000, 3000, 2160, 1620))
        // Source already within target: scale 1/1.
        assertEquals(Pair(1000, 800), ImageLoaderHelper.alignToJpegScale(1000, 800, 2160, 1620))
        // Odd dimensions round up per libjpeg (1/2 of 4001x3001 is 2001x1501).
        assertEquals(Pair(2001, 1501), ImageLoaderHelper.alignToJpegScale(4001, 3001, 2160, 1620))
        // Beyond 1/8 nothing fits: input target is returned unchanged.
        assertEquals(Pair(100, 100), ImageLoaderHelper.alignToJpegScale(10000, 10000, 100, 100))

        val rng = Random(4242)
        for (i in 0 until 5000) {
            val sw = rng.nextInt(25000) + 1
            val sh = rng.nextInt(25000) + 1
            val (tw, th) = ImageLoaderHelper.calculateTargetDimensions(sw, sh, 1080, 1920)
            val (aw, ah) = ImageLoaderHelper.alignToJpegScale(sw, sh, tw, th)
            assertTrue("Never round up: sw=$sw sh=$sh -> ${aw}x$ah vs ${tw}x$th", aw <= tw && ah <= th)
            assertTrue("Dimension must be >= 1", aw >= 1 && ah >= 1)
            assertTrue("Pixel ceiling", aw.toLong() * ah <= ImageLoaderHelper.MAX_PIXEL_COUNT)
        }
    }

    @Test
    fun testImageFormatsDetection() {
        assertTrue(ImageFormats.isImageFilename("photo.jpg"))
        assertTrue(ImageFormats.isImageFilename("image.JPEG"))
        assertTrue(ImageFormats.isImageFilename("graphic.png"))
        assertTrue(ImageFormats.isImageFilename("sticker.webp"))
        assertTrue(ImageFormats.isImageFilename("animation.gif"))
        assertTrue(ImageFormats.isImageFilename("drawing.bmp"))

        assertFalse(ImageFormats.isImageFilename("archive.zip"))
        assertFalse(ImageFormats.isImageFilename("document.pdf"))
        assertFalse(ImageFormats.isImageFilename("script.sh"))
        assertFalse(ImageFormats.isImageFilename("no_extension"))

        assertEquals("image/jpeg", ImageFormats.mimeTypeFor("photo.jpg"))
        assertEquals("image/png", ImageFormats.mimeTypeFor("sample.png"))
        assertEquals("image/gif", ImageFormats.mimeTypeFor("animation.gif"))
        assertEquals("image/webp", ImageFormats.mimeTypeFor("badge.webp"))
    }

    @Test
    fun testGifDecodingModernReturnsAnimated() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File.createTempFile("test_anim", ".gif").apply {
            writeBytes(minimalGifBytes)
            deleteOnExit()
        }
        val result = ImageLoaderHelper.load(context, file.absolutePath, 1080, 1920)
        assertTrue("Expected animated result on API 28+, got $result", result is ImageLoadResult.Success.Animated)
    }

    @Test
    fun testGifDecodingLegacyReturnsStaticFrame() {
        val originalSdk = android.os.Build.VERSION.SDK_INT
        try {
            org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build.VERSION::class.java, "SDK_INT", 26)
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            val file = File.createTempFile("test_static", ".gif").apply {
                writeBytes(minimalGifBytes)
                deleteOnExit()
            }
            val result = ImageLoaderHelper.load(context, file.absolutePath, 1080, 1920)
            assertTrue("Expected still frame 0 on API 23-27, got $result", result is ImageLoadResult.Success.Still)
        } finally {
            org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build.VERSION::class.java, "SDK_INT", originalSdk)
        }
    }
}
