package org.leanbitlab.files2.ui.state

import android.content.Context
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
) {
    private val _state = MutableStateFlow(ImageViewerState())
    val state: StateFlow<ImageViewerState> = _state.asStateFlow()

    // Strict 3-slot decoded cache: [current-1, current, current+1]
    private val cache = mutableMapOf<Int, ImageLoadResult.Success>()
    private var loadJob: Job? = null

    fun open(initialPath: String, items: List<ImageFileItem>) {
        val imageItems = items.filter { it.path == initialPath || ImageFormats.isImageFilename(it.name) }
        val idx = imageItems.indexOfFirst { it.path == initialPath }.coerceAtLeast(0)
        android.util.Log.i("LFViewer", "open initialPath=$initialPath idx=$idx total=${imageItems.size}")
        cache.clear()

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

        loadWindow(idx)
    }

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
                _state.update { it.copy(exif = summary) }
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
        cache.clear()
        _state.value = ImageViewerState()
    }

    private fun loadWindow(centerIdx: Int) {
        loadJob?.cancel()

        // Evict items outside the 3-slot window [center-1, center, center+1]
        // Note (W2): Drop reference rather than calling .recycle() directly on active frames
        val activeWindow = setOf(centerIdx - 1, centerIdx, centerIdx + 1)
        val toRemove = cache.keys.filter { it !in activeWindow }
        for (k in toRemove) {
            cache.remove(k)
        }

        loadJob = scope.launch(Dispatchers.IO) {
            val s = _state.value
            val currentItem = s.items.getOrNull(centerIdx)

            // 1. Load active center item first
            if (currentItem != null) {
                val cached = cache[centerIdx]
                if (cached != null) {
                    withContext(Dispatchers.Main) {
                        _state.update { it.copy(loadResult = cached) }
                    }
                } else {
                    val result = ImageLoaderHelper.load(context, currentItem.path, 1080, 1920)
                    if (result is ImageLoadResult.Success) {
                        cache[centerIdx] = result
                    }
                    withContext(Dispatchers.Main) {
                        if (_state.value.currentIndex == centerIdx) {
                            _state.update { it.copy(loadResult = result) }
                        }
                    }
                }
            }

            // 2. Pre-fetch neighbor slots [center-1, center+1] in background
            val neighbors = listOf(centerIdx - 1, centerIdx + 1)
            for (nIdx in neighbors) {
                if (nIdx in s.items.indices && !cache.containsKey(nIdx)) {
                    val nItem = s.items[nIdx]
                    val nRes = ImageLoaderHelper.load(context, nItem.path, 1080, 1920)
                    if (nRes is ImageLoadResult.Success) {
                        cache[nIdx] = nRes
                    }
                }
            }
        }
    }

    // Diagnostic method for memory test W1/W5
    fun getCacheSize(): Int = cache.size
}
