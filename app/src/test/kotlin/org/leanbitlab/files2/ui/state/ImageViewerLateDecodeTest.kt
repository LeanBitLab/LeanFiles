package org.leanbitlab.files2.ui.state

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.ImageFileItem
import org.leanbitlab.files2.data.model.ImageLoadResult
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** AC-REL-03: a decode that finishes after the viewer closed, reopened or moved away. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImageViewerLateDecodeTest {

    /** Decodes at once, except [slowPath], which waits until [finishSlow]. */
    private class FakeDecoder(private val slowPath: String) {
        val results = ConcurrentHashMap<String, ImageLoadResult.Success.Still>()
        val slowStarted = CountDownLatch(1)
        private val gate = CountDownLatch(1)

        fun decode(path: String): ImageLoadResult {
            if (path == slowPath) {
                slowStarted.countDown()
                check(gate.await(WAIT_S, TimeUnit.SECONDS)) { "slow decode never released" }
            }
            val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
            return ImageLoadResult.Success.Still(bitmap, 4, 4, "image/jpeg").also { results[path] = it }
        }

        fun finishSlow() = gate.countDown()

        fun still(path: String): ImageLoadResult.Success.Still = checkNotNull(results[path]) { "not decoded: $path" }
    }

    private val job = SupervisorJob()

    private fun controller(decoder: FakeDecoder) = ImageViewerController(
        ApplicationProvider.getApplicationContext<Context>(),
        CoroutineScope(job),
        decoder::decode,
    )

    private fun items(folder: String) = (0..5).map { ImageFileItem(it.toLong(), "$it.jpg", "/$folder/$it.jpg") }

    /** Runs the main looper until [done] holds. */
    private fun await(what: String, done: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_S)
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return
            check(System.nanoTime() < deadline) { "timed out waiting for $what" }
            Thread.yield()
        }
    }

    private fun settle() = await("loads to finish") { job.children.none { !it.isCompleted } }

    @Test
    fun decodeFinishingAfterCloseIsNotKept() {
        val decoder = FakeDecoder("/a/0.jpg")
        val viewer = controller(decoder)
        viewer.open("/a/0.jpg", items("a"))
        await("slow decode to start") { decoder.slowStarted.count == 0L }
        viewer.close()
        decoder.finishSlow()
        settle()
        assertEquals("cached after close", 0, viewer.getCacheSize())
        assertNull(viewer.state.value.currentItem)
    }

    @Test
    fun decodeFinishingOutsideTheWindowIsNotKept() {
        val decoder = FakeDecoder("/a/0.jpg")
        val viewer = controller(decoder)
        viewer.open("/a/0.jpg", items("a"))
        await("slow decode to start") { decoder.slowStarted.count == 0L }
        repeat(3) { viewer.next() }
        await("window around image 3") { viewer.getCacheSize() >= 3 }
        decoder.finishSlow()
        settle()
        assertTrue("cache holds ${viewer.getCacheSize()} images", viewer.getCacheSize() <= 3)
        assertSame(decoder.results["/a/3.jpg"], viewer.state.value.loadResult)
    }

    @Test
    fun decodeFromTheClosedFolderDoesNotReplaceTheNewImage() {
        val decoder = FakeDecoder("/a/0.jpg")
        val viewer = controller(decoder)
        viewer.open("/a/0.jpg", items("a"))
        await("slow decode to start") { decoder.slowStarted.count == 0L }
        viewer.close()
        viewer.open("/b/0.jpg", items("b"))
        await("new image shown") {
            val shown = viewer.state.value.loadResult
            shown === decoder.results["/b/0.jpg"] && viewer.getCacheSize() >= 2
        }
        decoder.finishSlow()
        settle()
        viewer.next()
        settle()
        viewer.previous()
        settle()
        assertSame(decoder.results["/b/0.jpg"], viewer.state.value.loadResult)
    }

    @Test
    fun droppedImagesAreRecycledButNotWhileDrawn() {
        val decoder = FakeDecoder("/none")
        val viewer = controller(decoder)
        viewer.open("/a/0.jpg", items("a"))
        settle()
        val first = shownStill(viewer)
        viewer.onImageShown(first)
        // The UI has not caught up yet, so it still draws the first image.
        repeat(3) {
            viewer.next()
            settle()
        }
        assertFalse("recycled while drawn", first.bitmap.isRecycled)
        assertTrue("evicted and never drawn", decoder.still("/a/1.jpg").bitmap.isRecycled)
        viewer.onImageHidden(first)
        assertTrue("evicted and no longer drawn", first.bitmap.isRecycled)
        listOf(2, 3, 4).forEach { assertFalse("in the window: $it", decoder.still("/a/$it.jpg").bitmap.isRecycled) }

        val last = shownStill(viewer)
        viewer.onImageShown(last)
        viewer.close()
        assertFalse("recycled while drawn at close", last.bitmap.isRecycled)
        viewer.onImageHidden(last)
        assertTrue(decoder.results.values.all { it.bitmap.isRecycled })
    }

    @Test
    fun anImageDrawnTwiceIsKeptUntilBothLetGo() {
        val decoder = FakeDecoder("/none")
        val viewer = controller(decoder)
        viewer.open("/a/0.jpg", items("a"))
        settle()
        val shown = shownStill(viewer)
        viewer.onImageShown(shown)
        viewer.onImageShown(shown)
        viewer.close()
        viewer.onImageHidden(shown)
        assertFalse(shown.bitmap.isRecycled)
        viewer.onImageHidden(shown)
        assertTrue(shown.bitmap.isRecycled)
    }

    private fun shownStill(viewer: ImageViewerController): ImageLoadResult.Success.Still {
        val result = viewer.state.value.loadResult
        assertTrue("shown: $result", result is ImageLoadResult.Success.Still)
        return result as ImageLoadResult.Success.Still
    }

    private companion object {
        const val WAIT_S = 10L
    }
}
