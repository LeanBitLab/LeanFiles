package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.data.model.ImageLoadResult

/**
 * Frees decoded images the viewer has dropped (MEM-VIEWER-002). Their pixels live outside the Java
 * heap, so waiting for garbage collection kept them allocated long after eviction and close.
 *
 * An image is recycled only when the controller no longer keeps it and no composition is drawing it.
 * Main thread only: that is what stops a recycle from landing between composing and drawing.
 */
internal class ImageReleaser(private val isKept: (ImageLoadResult.Success.Still) -> Boolean) {
    private val dropped = mutableListOf<ImageLoadResult.Success.Still>()

    // One entry per composition drawing an image, so the same image can be held twice.
    private val onScreen = mutableListOf<ImageLoadResult.Success.Still>()

    /** Animated images are left to garbage collection: there is no bitmap to recycle. */
    fun drop(image: ImageLoadResult.Success) {
        if (image is ImageLoadResult.Success.Still && dropped.none { it === image }) dropped.add(image)
    }

    fun hold(image: ImageLoadResult.Success.Still) {
        onScreen.add(image)
    }

    fun letGo(image: ImageLoadResult.Success.Still) {
        val i = onScreen.indexOfFirst { it === image }
        if (i >= 0) onScreen.removeAt(i)
        sweep()
    }

    fun sweep() {
        val free = dropped.filter { d -> !isKept(d) && onScreen.none { it === d } }
        for (image in free) {
            image.bitmap.recycle()
            dropped.removeAll { it === image }
        }
    }
}
