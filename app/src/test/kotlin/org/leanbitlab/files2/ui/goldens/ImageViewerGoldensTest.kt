package org.leanbitlab.files2.ui.goldens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.ExifSummary
import org.leanbitlab.files2.data.model.ImageFileItem
import org.leanbitlab.files2.data.model.ImageLoadResult
import org.leanbitlab.files2.data.model.ImageViewerState
import org.leanbitlab.files2.data.model.ZoomPanState
import org.leanbitlab.files2.ui.dialogs.ImageViewerDialog
import org.leanbitlab.files2.ui.state.ImageViewerController
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageViewerGoldensTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val testBitmap: Bitmap by lazy {
        Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            val paint = Paint().apply { color = android.graphics.Color.DKGRAY }
            canvas.drawRect(0f, 0f, 240f, 320f, paint)
            paint.color = android.graphics.Color.LTGRAY
            canvas.drawRect(20f, 20f, 220f, 300f, paint)
            paint.color = android.graphics.Color.WHITE
            canvas.drawCircle(120f, 160f, 60f, paint)
        }
    }

    private val sampleExif = ExifSummary(
        cameraModel = "Pixel 8 Pro",
        dimensions = "4032x3024",
        dateTime = "2026-11-20 12:34:56",
        exposureTime = "1/250s",
        fNumber = "f/1.68",
        iso = "125",
        focalLength = "6.9mm",
        gpsCoordinates = "37.7749, -122.4194",
    )

    private val testItem = ImageFileItem(1L, "IMG_20261120_001.jpg", "/storage/emulated/0/DCIM/IMG_20261120_001.jpg")
    private val testItems = listOf(
        testItem,
        ImageFileItem(2L, "IMG_20261120_002.png", "/storage/emulated/0/DCIM/IMG_20261120_002.png"),
        ImageFileItem(3L, "IMG_20261120_003.webp", "/storage/emulated/0/DCIM/IMG_20261120_003.webp"),
    )

    private fun renderViewer(
        fileName: String,
        state: ImageViewerState,
        isDark: Boolean = false,
        fontScale: Float = 1.0f,
        isRtl: Boolean = false,
    ) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = ImageViewerController(context, CoroutineScope(Dispatchers.Unconfined))

        composeTestRule.setContent {
            val density = Density(density = 2.0f, fontScale = fontScale)
            val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(
                LocalDensity provides density,
                LocalLayoutDirection provides layoutDirection,
            ) {
                PaperInkTheme(darkTheme = isDark) {
                    val colors = LocalPaperInkColors.current
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.bg),
                    ) {
                        ImageViewerDialog(
                            state = state,
                            controller = controller,
                            onDismiss = {},
                        )
                    }
                }
            }
        }

        composeTestRule.onRoot().captureRoboImage(
            filePath = "src/test/snapshots/$fileName.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(
                    changeThreshold = 0.0f,
                    imageComparator = SimpleImageComparator(maxDistance = 0.0f),
                ),
            ),
        )
    }

    @Test
    fun captureImageViewerLightFit() {
        val state = ImageViewerState(
            currentItem = testItem,
            items = testItems,
            currentIndex = 0,
            loadResult = ImageLoadResult.Success.Still(testBitmap, 240, 320, "image/jpeg"),
            zoomPan = ZoomPanState(1.0f, 0f, 0f),
            showChrome = true,
        )
        renderViewer("image_viewer_light_fit", state, isDark = false)
    }

    @Test
    fun captureImageViewerDarkFit() {
        val state = ImageViewerState(
            currentItem = testItem,
            items = testItems,
            currentIndex = 0,
            loadResult = ImageLoadResult.Success.Still(testBitmap, 240, 320, "image/jpeg"),
            zoomPan = ZoomPanState(1.0f, 0f, 0f),
            showChrome = true,
        )
        renderViewer("image_viewer_dark_fit", state, isDark = true)
    }

    @Test
    fun captureImageViewerDarkZoomed() {
        val state = ImageViewerState(
            currentItem = testItem,
            items = testItems,
            currentIndex = 0,
            loadResult = ImageLoadResult.Success.Still(testBitmap, 240, 320, "image/jpeg"),
            zoomPan = ZoomPanState(2.5f, 50f, -40f),
            showChrome = true,
        )
        renderViewer("image_viewer_dark_zoomed", state, isDark = true)
    }

    @Test
    fun captureImageViewerDarkExifOpen() {
        val state = ImageViewerState(
            currentItem = testItem,
            items = testItems,
            currentIndex = 0,
            loadResult = ImageLoadResult.Success.Still(testBitmap, 240, 320, "image/jpeg"),
            zoomPan = ZoomPanState(1.0f, 0f, 0f),
            showChrome = true,
            showExifDrawer = true,
            exif = sampleExif,
        )
        renderViewer("image_viewer_dark_exif_open", state, isDark = true)
    }

    @Test
    fun captureImageViewerLightExifOpen() {
        val state = ImageViewerState(
            currentItem = testItem,
            items = testItems,
            currentIndex = 0,
            loadResult = ImageLoadResult.Success.Still(testBitmap, 240, 320, "image/jpeg"),
            zoomPan = ZoomPanState(1.0f, 0f, 0f),
            showChrome = true,
            showExifDrawer = true,
            exif = sampleExif,
        )
        renderViewer("image_viewer_light_exif_open", state, isDark = false)
    }

    @Test
    fun captureImageViewerFont200Fit() {
        val state = ImageViewerState(
            currentItem = testItem,
            items = testItems,
            currentIndex = 0,
            loadResult = ImageLoadResult.Success.Still(testBitmap, 240, 320, "image/jpeg"),
            zoomPan = ZoomPanState(1.0f, 0f, 0f),
            showChrome = true,
        )
        renderViewer("image_viewer_font200_fit", state, isDark = false, fontScale = 2.0f)
    }

    @Test
    fun captureImageViewerRtlFit() {
        val state = ImageViewerState(
            currentItem = testItem,
            items = testItems,
            currentIndex = 1,
            loadResult = ImageLoadResult.Success.Still(testBitmap, 240, 320, "image/jpeg"),
            zoomPan = ZoomPanState(1.0f, 0f, 0f),
            showChrome = true,
        )
        renderViewer("image_viewer_rtl_fit", state, isDark = true, isRtl = true)
    }

    @Test
    fun captureImageViewerErrorState() {
        val state = ImageViewerState(
            currentItem = testItem,
            items = testItems,
            currentIndex = 0,
            loadResult = ImageLoadResult.Error("Premature end of JPEG file"),
            zoomPan = ZoomPanState(1.0f, 0f, 0f),
            showChrome = true,
        )
        renderViewer("image_viewer_error_state", state, isDark = true)
    }
}
