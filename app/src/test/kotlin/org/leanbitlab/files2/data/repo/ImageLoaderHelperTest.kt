package org.leanbitlab.files2.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.data.model.ImageFormats
import java.util.Random

class ImageLoaderHelperTest {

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
        // Exact 5 anchor vectors from core/src/algo/sample.zig
        assertEquals(4, ImageLoaderHelper.computeInSampleSize(1000, 500, 100, 100))
        assertEquals(2, ImageLoaderHelper.computeInSampleSize(1000, 500, 100, 200))
        assertEquals(8, ImageLoaderHelper.computeInSampleSize(4000, 3000, 200, 200))
        assertEquals(1, ImageLoaderHelper.computeInSampleSize(100, 100, 200, 200))
        assertEquals(4, ImageLoaderHelper.computeInSampleSize(1920, 1080, 256, 256))

        // Edge case handling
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
        // Enormous 100MP image (10000x10000) in 1080x1920 viewport
        val (targetW, targetH) = ImageLoaderHelper.calculateTargetDimensions(10000, 10000, 1080, 1920)
        val pixelCount = targetW.toLong() * targetH
        assertTrue("Pixel count $pixelCount must not exceed MAX_PIXEL_COUNT", pixelCount <= ImageLoaderHelper.MAX_PIXEL_COUNT)
        // Aspect ratio preserved
        assertEquals(targetW, targetH)

        // Panoramic image 12000x2000
        val (panoW, panoH) = ImageLoaderHelper.calculateTargetDimensions(12000, 2000, 1080, 1920)
        assertTrue("Pano pixel count must not exceed 16MB ceiling", panoW.toLong() * panoH <= ImageLoaderHelper.MAX_PIXEL_COUNT)
        assertEquals(6.0, panoW.toDouble() / panoH.toDouble(), 0.1)

        // Normal phone photo (4000x3000) in 1080x1920 viewport
        val (phoneW, phoneH) = ImageLoaderHelper.calculateTargetDimensions(4000, 3000, 1080, 1920)
        assertTrue("Phone photo pixel count must be <= 16MB ceiling", phoneW.toLong() * phoneH <= ImageLoaderHelper.MAX_PIXEL_COUNT)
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
}
