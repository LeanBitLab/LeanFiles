package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineStart
import org.leanbitlab.files2.host.SafHost
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.leanbitlab.files2.data.model.PdfViewerState
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.host.FileBridge
import java.io.File
import java.util.UUID

private const val MAX_PAGE_DIM_PX = 2048

class PdfViewerController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val fileBridge: FileBridge? = null,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
) {
    private val _state = MutableStateFlow(PdfViewerState())
    val state: StateFlow<PdfViewerState> = _state.asStateFlow()

    private val mutex = Mutex()
    private var renderer: PdfRenderer? = null
    private var pfd: ParcelFileDescriptor? = null
    private var unlockedTempFile: File? = null
    private var loadJob: Job? = null

    fun open(path: String, displayName: String? = null) {
        loadJob?.cancel()
        val name = displayName?.ifBlank { null } ?: path.substringAfterLast('/').ifEmpty { "Document.pdf" }
        _state.value = PdfViewerState(path = path, name = name, loading = true)
        loadJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                mutex.withLock {
                    closeLocked()
                    // Unlocked copies stay behind when the app is killed while one is open.
                    File(context.cacheDir, "pdf_unlock").deleteRecursively()
                    openAndRenderLocked(path, 0, name, password = null)
                }
            }
            _state.value = result
        }
    }

    fun unlock(password: String) {
        val cur = _state.value
        if (!cur.isEncrypted || cur.unlocking) return
        loadJob?.cancel()
        _state.value = cur.copy(unlocking = true, passwordError = null)
        loadJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                mutex.withLock {
                    closeLocked()
                    if (sdkInt >= 35) {
                        openAndRenderLocked(cur.path, 0, cur.name, password = password)
                    } else {
                        unlockViaBridgeLocked(cur, password)
                    }
                }
            }
            _state.value = result
        }
    }

    fun nextPage() = goToPage(_state.value.pageIndex + 1)
    fun previousPage() = goToPage(_state.value.pageIndex - 1)

    fun goToPage(index: Int) {
        val cur = _state.value
        if (cur.loading || index < 0 || index >= cur.pageCount || index == cur.pageIndex) return
        _state.value = cur.copy(loading = true)
        loadJob?.cancel()
        loadJob = scope.launch {
            val rendered = withContext(Dispatchers.IO) { mutex.withLock { renderPageLocked(index) } }
            _state.value = if (rendered != null) {
                _state.value.copy(pageIndex = index, bitmap = rendered, loading = false, error = null, zoom = 1f, offsetX = 0f, offsetY = 0f)
            } else {
                _state.value.copy(loading = false, error = "Unable to render page ${index + 1}")
            }
        }
    }

    fun setZoom(zoom: Float) {
        _state.value = _state.value.copy(zoom = zoom.coerceIn(1f, MAX_ZOOM))
    }

    fun updateZoomPan(scale: Float, offset: Offset) {
        val clamped = scale.coerceIn(1f, MAX_ZOOM)
        _state.value = _state.value.copy(
            zoom = clamped,
            offsetX = if (clamped > 1f) offset.x else 0f,
            offsetY = if (clamped > 1f) offset.y else 0f,
        )
    }

    fun toggleDoubleTapZoom(
        tapOffset: Offset,
        viewportW: Float,
        viewportH: Float,
        contentW: Float,
        contentH: Float,
        fitScale: Float,
    ) {
        val cur = _state.value
        if (cur.zoom > 1.2f) {
            resetZoom()
        } else {
            val target = 2.2f
            val off = ImageViewerGeometry.calculateDoubleTapOffset(
                targetScale = target,
                tapOffset = tapOffset,
                viewportW = viewportW,
                viewportH = viewportH,
                contentW = contentW,
                contentH = contentH,
                fitScale = fitScale,
            )
            _state.value = cur.copy(zoom = target, offsetX = off.x, offsetY = off.y)
        }
    }

    fun resetZoom() {
        _state.value = _state.value.copy(zoom = 1f, offsetX = 0f, offsetY = 0f)
    }

    internal fun seedEncryptedStateForTest(path: String, name: String) {
        _state.value = PdfViewerState(path = path, name = name, isEncrypted = true)
    }

    fun close() {
        loadJob?.cancel()
        val prev = _state.value
        _state.value = PdfViewerState()
        // Queued before a later open(), and still runs when the screen's scope is cancelled right after.
        scope.launch(NonCancellable + Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            mutex.withLock {
                closeLocked()
                prev.bitmap?.recycle()
            }
        }
    }

    private suspend fun unlockViaBridgeLocked(cur: PdfViewerState, password: String): PdfViewerState {
        val bridge = fileBridge ?: return cur.copy(unlocking = false, passwordError = "Unlock unavailable")
        val dir = File(context.cacheDir, "pdf_unlock").apply { mkdirs() }
        var stagedIn: File? = null
        val outFile = File(dir, "out_${UUID.randomUUID()}.pdf")
        val pwBytes = password.toByteArray(Charsets.UTF_8)
        try {
            val srcPath = if (cur.path.startsWith("saf:") || cur.path.startsWith("content://")) {
                val uri = SafHost.documentUri(cur.path)
                val tmp = File(dir, "in_${UUID.randomUUID()}.pdf")
                val input = context.contentResolver.openInputStream(uri)
                    ?: return cur.copy(unlocking = false, passwordError = "Cannot open file")
                input.use { src -> tmp.outputStream().use { dst -> src.copyTo(dst) } }
                stagedIn = tmp
                tmp.absolutePath
            } else {
                cur.path
            }
            val (status, _) = bridge.decryptPdf(srcPath.encodeToByteArray(), outFile.absolutePath.encodeToByteArray(), pwBytes)
            if (status != Errors.OK) {
                outFile.delete()
                val msg = if (status == Errors.ERR_ACCES) "Incorrect password" else "Unsupported PDF encryption"
                return cur.copy(unlocking = false, isEncrypted = true, passwordError = msg)
            }
            unlockedTempFile = outFile
            return openAndRenderLocked(outFile.absolutePath, 0, cur.name, password = null)
        } catch (t: Throwable) {
            outFile.delete()
            return cur.copy(unlocking = false, isEncrypted = true, passwordError = t.message ?: "Unable to unlock PDF")
        } finally {
            pwBytes.fill(0)
            stagedIn?.delete()
        }
    }

    private fun openAndRenderLocked(path: String, pageIndex: Int, name: String, password: String?): PdfViewerState {
        return try {
            val fd = when {
                path.startsWith("saf:") -> context.contentResolver.openFileDescriptor(SafHost.documentUri(path), "r")
                path.startsWith("content://") -> context.contentResolver.openFileDescriptor(Uri.parse(path), "r")
                else -> ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
            } ?: return PdfViewerState(path = path, name = name, error = "Cannot open file")

            pfd = fd
            val r = if (password != null && sdkInt >= 35) createRendererWithPassword(fd, password) else PdfRenderer(fd)
            renderer = r
            val count = r.pageCount
            if (count <= 0) {
                closeLocked()
                return PdfViewerState(path = path, name = name, error = "Empty PDF document")
            }
            val bmp = renderPageLocked(pageIndex)
            PdfViewerState(path = path, name = name, pageIndex = pageIndex, pageCount = count, bitmap = bmp, loading = false)
        } catch (_: SecurityException) {
            closeLocked()
            PdfViewerState(
                path = path,
                name = name,
                isEncrypted = true,
                passwordError = if (password != null) "Incorrect password" else null,
            )
        } catch (t: Throwable) {
            closeLocked()
            PdfViewerState(path = path, name = name, error = t.message ?: "Unable to open PDF")
        }
    }

    @RequiresApi(35)
    private fun createRendererWithPassword(fd: ParcelFileDescriptor, password: String): PdfRenderer {
        return PdfRenderer(fd, LoadParams.Builder().setPassword(password).build())
    }

    private fun renderPageLocked(index: Int): Bitmap? {
        val r = renderer ?: return null
        if (index < 0 || index >= r.pageCount) return null
        return r.openPage(index).use { page ->
            val scale = computeBoundedScale(page.width, page.height, MAX_PAGE_DIM_PX)
            val w = (page.width * scale).toInt().coerceAtLeast(1)
            val h = (page.height * scale).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        }
    }

    private fun closeLocked() {
        try { renderer?.close() } catch (_: Exception) {}
        renderer = null
        try { pfd?.close() } catch (_: Exception) {}
        pfd = null
        unlockedTempFile?.delete()
        unlockedTempFile = null
    }

    companion object {
        const val MAX_ZOOM: Float = 4f

        fun computeBoundedScale(width: Int, height: Int, maxDim: Int = MAX_PAGE_DIM_PX): Float {
            if (width <= 0 || height <= 0) return 1f
            val longest = maxOf(width, height)
            val target = (longest * 2).coerceAtMost(maxDim)
            return target.toFloat() / longest.toFloat()
        }
    }
}
