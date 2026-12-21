package org.leanbitlab.files2.ui.state

import android.content.Context
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.leanbitlab.files2.data.model.ImageFileItem
import org.leanbitlab.files2.data.model.ImageFormats
import org.leanbitlab.files2.data.model.ImageLoadResult
import org.leanbitlab.files2.data.model.ImageViewerState
import org.leanbitlab.files2.data.model.ZoomPanState
import org.leanbitlab.files2.data.repo.ImageLoaderHelper

class ImageViewerController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val decode: (String) -> ImageLoadResult = { ImageLoaderHelper.load(context, it, 1080, 1920) },
) {
    private val _state = MutableStateFlow(ImageViewerState())
    val state: StateFlow<ImageViewerState> = _state.asStateFlow()

    // Strict 3-slot decoded cache: [current-1, current, current+1]. Main thread only.
    private val cache = mutableMapOf<Int, ImageLoadResult.Success>()
    private var loadJob: Job? = null

    // Changes on open and close, so a decode started before then is never accepted.
    private var session = 0
    private val releaser = ImageReleaser { image ->
        _state.value.loadResult === image || cache.values.any { it === image }
    }

    fun open(initialPath: String, items: List<ImageFileItem>) {
        val imageItems = items.filter { it.path == initialPath || ImageFormats.isImageFilename(it.name) }
        val idx = imageItems.indexOfFirst { it.path == initialPath }.coerceAtLeast(0)
        android.util.Log.i("LFViewer", "open initialPath=$initialPath idx=$idx total=${imageItems.size}")
        session++
        dropAll()

        _state.value = ImageViewerState(
            currentItem = imageItems.getOrNull(idx),
            items = imageItems,
            currentIndex = idx,
            loadResult = ImageLoadResult.Loading,
            zoomPan = ZoomPanState(),
            showChrome = true,
            showExifDrawer = false,
            exif = null,
        )

        releaser.sweep()
        loadWindow(idx)
    }

    /** The viewer UI reports what it draws, so that a dropped image is not freed while on screen. */
    fun onImageShown(image: ImageLoadResult.Success.Still) = releaser.hold(image)

    fun onImageHidden(image: ImageLoadResult.Success.Still) = releaser.letGo(image)

    fun next() {
        val s = _state.value
        android.util.Log.i("LFViewer", "next requested: curIdx=${s.currentIndex} total=${s.items.size}")
        if (s.currentIndex < s.items.size - 1) {
            val nextIdx = s.currentIndex + 1
            _state.update {
                it.copy(
                    currentIndex = nextIdx,
                    currentItem = it.items.getOrNull(nextIdx),
                    loadResult = cache[nextIdx] ?: ImageLoadResult.Loading,
                    zoomPan = ZoomPanState(),
                    exif = null,
                )
            }
            loadWindow(nextIdx)
        }
    }

    fun previous() {
        val s = _state.value
        if (s.currentIndex > 0) {
            val prevIdx = s.currentIndex - 1
            _state.update {
                it.copy(
                    currentIndex = prevIdx,
                    currentItem = it.items.getOrNull(prevIdx),
                    loadResult = cache[prevIdx] ?: ImageLoadResult.Loading,
                    zoomPan = ZoomPanState(),
                    exif = null,
                )
            }
            loadWindow(prevIdx)
        }
    }

    fun toggleChrome() {
        _state.update { it.copy(showChrome = !it.showChrome) }
    }

    fun toggleExif() {
        val s = _state.value
        val nextShow = !s.showExifDrawer
        _state.update { it.copy(showExifDrawer = nextShow) }

        if (nextShow && s.exif == null && s.currentItem != null) {
            scope.launch(Dispatchers.IO) {
                val summary = ImageLoaderHelper.readExifSummary(context, s.currentItem.path)
                // The user may have moved to another image while this was read.
                _state.update { if (it.currentItem?.path == s.currentItem.path) it.copy(exif = summary) else it }
            }
        }
    }

    fun updateZoomPan(scale: Float, offset: Offset) {
        _state.update {
            it.copy(zoomPan = ZoomPanState(scale = scale, offsetX = offset.x, offsetY = offset.y))
        }
    }

    fun toggleDoubleTapZoom(
        tapOffset: Offset,
        viewportW: Float = 0f,
        viewportH: Float = 0f,
        contentW: Float = 0f,
        contentH: Float = 0f,
        fitScale: Float = 1.0f,
    ) {
        val currentScale = _state.value.zoomPan.scale
        if (currentScale > 1.05f) {
            resetZoom()
        } else {
            val targetScale = 2.5f
            val targetOffset = if (viewportW > 0f && viewportH > 0f && contentW > 0f && contentH > 0f) {
                ImageViewerGeometry.calculateDoubleTapOffset(
                    targetScale = targetScale,
                    tapOffset = tapOffset,
                    viewportW = viewportW,
                    viewportH = viewportH,
                    contentW = contentW,
                    contentH = contentH,
                    fitScale = fitScale,
                )
            } else {
                Offset(-tapOffset.x * 0.5f, -tapOffset.y * 0.5f)
            }
            _state.update {
                it.copy(zoomPan = ZoomPanState(scale = targetScale, offsetX = targetOffset.x, offsetY = targetOffset.y))
            }
        }
    }

    fun resetZoom() {
        _state.update { it.copy(zoomPan = ZoomPanState(scale = 1.0f, offsetX = 0f, offsetY = 0f)) }
    }

    fun close() {
        loadJob?.cancel()
        session++
        dropAll()
        _state.value = ImageViewerState()
        releaser.sweep()
    }

    private fun dropAll() {
        cache.values.forEach(releaser::drop)
        cache.clear()
    }

    private fun loadWindow(centerIdx: Int) {
        loadJob?.cancel()

        // Evict items outside the 3-slot window [center-1, center, center+1].
        // The releaser recycles them once nothing draws them (W2: never recycle an active frame).
        val toRemove = cache.keys.filter { it !in windowOf(centerIdx) }
        for (k in toRemove) {
            cache.remove(k)?.let(releaser::drop)
        }
        releaser.sweep()

        val items = _state.value.items
        val startedIn = session
        loadJob = scope.launch(Dispatchers.Main) {
            // The centre item first, then pre-fetch its neighbours.
            for (idx in listOf(centerIdx, centerIdx - 1, centerIdx + 1)) {
                ensureActive()
                val item = items.getOrNull(idx) ?: continue
                val cached = cache[idx]
                if (cached != null) {
                    if (idx == centerIdx) _state.update { it.copy(loadResult = cached) }
                    continue
                }
                // NonCancellable: a finished decode must reach accept(), which keeps or frees it.
                withContext(NonCancellable) {
                    val result = withContext(Dispatchers.IO) { decode(item.path) }
                    accept(startedIn, idx, result)
                }
            }
        }
    }

    private fun windowOf(centerIdx: Int) = setOf(centerIdx - 1, centerIdx, centerIdx + 1)

    private fun accept(startedIn: Int, idx: Int, result: ImageLoadResult) {
        val center = _state.value.currentIndex
        val wanted = startedIn == session && idx in windowOf(center)
        if (result is ImageLoadResult.Success) {
            if (!wanted || cache.containsKey(idx)) {
                releaser.drop(result)
                releaser.sweep()
                return
            }
            cache[idx] = result
        }
        if (wanted && idx == center) _state.update { it.copy(loadResult = result) }
    }

    // Diagnostic method for memory test W1/W5
    fun getCacheSize(): Int = cache.size
}
