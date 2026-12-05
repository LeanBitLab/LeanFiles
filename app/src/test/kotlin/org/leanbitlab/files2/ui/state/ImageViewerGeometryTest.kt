package org.leanbitlab.files2.ui.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class ImageViewerGeometryTest {

    @Test
    fun testFitScaleOracle() {
        // Landscape content in portrait viewport
        assertEquals(1080f / 2000f, ImageViewerGeometry.calculateFitScale(1080f, 1920f, 2000f, 1000f), 0.0001f)
        // Portrait content in portrait viewport
        assertEquals(1920f / 3000f, ImageViewerGeometry.calculateFitScale(1080f, 1920f, 1000f, 3000f), 0.0001f)
        // Square content in portrait viewport
        assertEquals(1080f / 1500f, ImageViewerGeometry.calculateFitScale(1080f, 1920f, 1500f, 1500f), 0.0001f)
        // Content smaller than viewport
        assertEquals(1080f / 500f, ImageViewerGeometry.calculateFitScale(1080f, 1920f, 500f, 500f), 0.0001f)
        // Invalid zero/negative dimensions return fallback 1.0f
        assertEquals(1.0f, ImageViewerGeometry.calculateFitScale(0f, 1920f, 1000f, 1000f), 0.0001f)
        assertEquals(1.0f, ImageViewerGeometry.calculateFitScale(1080f, 0f, 1000f, 1000f), 0.0001f)
        assertEquals(1.0f, ImageViewerGeometry.calculateFitScale(1080f, 1920f, 0f, 1000f), 0.0001f)
    }

    @Test
    fun testPanClampingAsymmetricAspectRatios() {
        // Asymmetric image: 100x5000 in 1080x1920 viewport at scale 1.5
        // scaledW = 150 <= 1080 (must be centered, clampedX == 0)
        // scaledH = 7500 > 1920 (must be clamped, maxOffsetY = (7500 - 1920) / 2 = 2790)
        val offset = ImageViewerGeometry.clampPan(
            viewportW = 1080f,
            viewportH = 1920f,
            contentW = 100f,
            contentH = 5000f,
            scale = 1.5f,
            rawOffsetX = 200f,
            rawOffsetY = 5000f,
        )
        assertEquals(0.0f, offset.x, 0.0001f)
        assertEquals(2790.0f, offset.y, 0.0001f)

        // Inverse asymmetric image: 5000x100 in 1080x1920 viewport at scale 1.5
        // scaledW = 7500 > 1080 (maxOffsetX = (7500 - 1080) / 2 = 3210)
        // scaledH = 150 <= 1920 (clampedY == 0)
        val offset2 = ImageViewerGeometry.clampPan(
            viewportW = 1080f,
            viewportH = 1920f,
            contentW = 5000f,
            contentH = 100f,
            scale = 1.5f,
            rawOffsetX = -5000f,
            rawOffsetY = 500f,
        )
        assertEquals(-3210.0f, offset2.x, 0.0001f)
        assertEquals(0.0f, offset2.y, 0.0001f)
    }

    @Test
    fun testPanClampingPropertyOracle10000Cases() {
        val random = Random(42)
        for (i in 0 until 10000) {
            val vw = random.nextFloat() * 2000f + 100f // 100..2100
            val vh = random.nextFloat() * 3000f + 100f // 100..3100
            val cw = random.nextFloat() * 4000f + 10f  // 10..4010
            val ch = random.nextFloat() * 4000f + 10f  // 10..4010
            val scale = random.nextFloat() * 5.0f + 0.1f // 0.1..5.1
            val rawX = (random.nextFloat() - 0.5f) * 20000f // -10000..10000
            val rawY = (random.nextFloat() - 0.5f) * 20000f // -10000..10000

            val clamped = ImageViewerGeometry.clampPan(
                viewportW = vw,
                viewportH = vh,
                contentW = cw,
                contentH = ch,
                scale = scale,
                rawOffsetX = rawX,
                rawOffsetY = rawY,
            )

            val scaledW = cw * scale
            val scaledH = ch * scale

            // Horizontal axis assertion
            if (scaledW <= vw) {
                assertEquals("Axis X must be centered when scaledW <= vw", 0.0f, clamped.x, 0.0001f)
            } else {
                val maxOffsetX = (scaledW - vw) / 2.0f
                assertTrue("Clamped X magnitude exceeds max allowed offset", kotlin.math.abs(clamped.x) <= maxOffsetX + 0.001f)
                val bounds = ImageViewerGeometry.calculateContentBounds(vw, vh, cw, ch, scale, clamped)
                assertTrue("Left edge pulled inward past viewport (gap detected)", bounds.left <= 0.001f)
                assertTrue("Right edge pulled inward past viewport (gap detected)", bounds.right >= vw - 0.001f)
            }

            // Vertical axis assertion
            if (scaledH <= vh) {
                assertEquals("Axis Y must be centered when scaledH <= vh", 0.0f, clamped.y, 0.0001f)
            } else {
                val maxOffsetY = (scaledH - vh) / 2.0f
                assertTrue("Clamped Y magnitude exceeds max allowed offset", kotlin.math.abs(clamped.y) <= maxOffsetY + 0.001f)
                val bounds = ImageViewerGeometry.calculateContentBounds(vw, vh, cw, ch, scale, clamped)
                assertTrue("Top edge pulled inward past viewport (gap detected)", bounds.top <= 0.001f)
                assertTrue("Bottom edge pulled inward past viewport (gap detected)", bounds.bottom >= vh - 0.001f)
            }
        }
    }

    @Test
    fun testFocalZoomPanCentering() {
        // Centered focal zoom: centroid at center of 1080x1920
        val center = androidx.compose.ui.geometry.Offset(540f, 960f)
        val offset = ImageViewerGeometry.calculateFocalZoomPan(
            oldScale = 1.0f,
            newScale = 2.0f,
            pan = androidx.compose.ui.geometry.Offset.Zero,
            centroid = center,
            currentOffset = androidx.compose.ui.geometry.Offset.Zero,
            viewportW = 1080f,
            viewportH = 1920f,
            contentW = 1080f,
            contentH = 1920f,
            fitScale = 1.0f,
        )
        assertEquals(0.0f, offset.x, 0.001f)
        assertEquals(0.0f, offset.y, 0.001f)
    }

    @Test
    fun testDoubleTapOffsetCentering() {
        val tapCenter = androidx.compose.ui.geometry.Offset(540f, 960f)
        val offset = ImageViewerGeometry.calculateDoubleTapOffset(
            targetScale = 2.5f,
            tapOffset = tapCenter,
            viewportW = 1080f,
            viewportH = 1920f,
            contentW = 1080f,
            contentH = 1920f,
            fitScale = 1.0f,
        )
        assertEquals(0.0f, offset.x, 0.001f)
        assertEquals(0.0f, offset.y, 0.001f)

        // Off-center tap: tap rightwards at x = 800
        val tapRight = androidx.compose.ui.geometry.Offset(800f, 960f)
        val offsetRight = ImageViewerGeometry.calculateDoubleTapOffset(
            targetScale = 2.5f,
            tapOffset = tapRight,
            viewportW = 1080f,
            viewportH = 1920f,
            contentW = 1080f,
            contentH = 1920f,
            fitScale = 1.0f,
        )
        // Shifting content to the left (negative x)
        assertTrue(offsetRight.x < 0f)
    }

    @Test
    fun stepPinchZoomPanFreezesOffsetAtMaxZoomAndAllowsZoomOut() {
        val startOffset = androidx.compose.ui.geometry.Offset(-180f, 120f)
        val (scaleAtMax, offsetAtMax) = ImageViewerGeometry.stepPinchZoomPan(
            oldScale = 4.0f,
            zoomDelta = 1.25f,
            pan = androidx.compose.ui.geometry.Offset(45f, -35f),
            centroid = androidx.compose.ui.geometry.Offset(800f, 400f),
            currentOffset = startOffset,
            viewportW = 1080f,
            viewportH = 1920f,
            contentW = 1080f,
            contentH = 1920f,
            fitScale = 1.0f,
            maxScale = 4.0f,
        )
        assertEquals(4.0f, scaleAtMax, 0.001f)
        assertEquals(startOffset.x, offsetAtMax.x, 0.001f)
        assertEquals(startOffset.y, offsetAtMax.y, 0.001f)

        val (zoomedOutScale, zoomedOutOffset) = ImageViewerGeometry.stepPinchZoomPan(
            oldScale = 4.0f,
            zoomDelta = 0.75f,
            pan = androidx.compose.ui.geometry.Offset.Zero,
            centroid = androidx.compose.ui.geometry.Offset(540f, 960f),
            currentOffset = startOffset,
            viewportW = 1080f,
            viewportH = 1920f,
            contentW = 1080f,
            contentH = 1920f,
            fitScale = 1.0f,
            maxScale = 4.0f,
        )
        assertEquals(3.0f, zoomedOutScale, 0.001f)
        assertTrue(kotlin.math.abs(zoomedOutOffset.x) < kotlin.math.abs(startOffset.x))
    }
}
