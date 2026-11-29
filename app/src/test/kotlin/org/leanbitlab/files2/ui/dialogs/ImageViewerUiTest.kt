package org.leanbitlab.files2.ui.dialogs

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.ExifSummary
import org.leanbitlab.files2.data.model.ImageFileItem
import org.leanbitlab.files2.data.model.ImageLoadResult
import org.leanbitlab.files2.data.model.ImageViewerState
import org.leanbitlab.files2.ui.state.ImageViewerController
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class ImageViewerUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun smallBitmapFitsViewportAndExifDoesNotOverlapBottomBar() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = ImageViewerController(context, CoroutineScope(Dispatchers.Unconfined))
        val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
        val item = ImageFileItem(1L, "shot.png", "/tmp/shot.png")
        val state = ImageViewerState(
            currentItem = item,
            items = listOf(item),
            currentIndex = 0,
            loadResult = ImageLoadResult.Success.Still(bmp, 240, 320, "image/png"),
            showChrome = true,
            showExifDrawer = true,
            exif = ExifSummary(cameraModel = "Pixel", dimensions = "240x320"),
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2.0f)) {
                PaperInkTheme(darkTheme = true) {
                    Box(modifier = Modifier.size(360.dp, 800.dp)) {
                        ImageViewerDialog(state = state, controller = controller, onDismiss = {})
                    }
                }
            }
        }

        val imageBounds = composeTestRule.onNodeWithContentDescription("shot.png").getUnclippedBoundsInRoot()
        assertEquals(0f, imageBounds.left.value, 0.5f)
        assertEquals(360f, imageBounds.right.value, 0.5f)

        val exifBounds = composeTestRule.onNode(hasText("EXIF METADATA")).getUnclippedBoundsInRoot()
        val barActionBounds = composeTestRule.onNodeWithContentDescription("Reset zoom").getUnclippedBoundsInRoot()
        composeTestRule.onNode(hasText("EXIF METADATA")).assertIsDisplayed()
        assertTrue(
            "EXIF metadata (${exifBounds.bottom}) must stay above bottom bar (${barActionBounds.top})",
            exifBounds.bottom <= barActionBounds.top,
        )
    }

    @Test
    fun pinchOutFromZoomedStateScalesSmoothlyInsteadOfSnappingToFull() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = ImageViewerController(context, CoroutineScope(Dispatchers.Unconfined))
        val bmp = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
        val item = ImageFileItem(1L, "photo.jpg", "/tmp/photo.jpg")
        controller.open("/tmp/photo.jpg", listOf(item))
        controller.updateZoomPan(3.0f, Offset.Zero)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2.0f)) {
                PaperInkTheme {
                    val live by controller.state.collectAsState()
                    val rendered = live.copy(
                        loadResult = ImageLoadResult.Success.Still(bmp, 360, 640, "image/jpeg"),
                    )
                    Box(modifier = Modifier.size(360.dp, 800.dp)) {
                        ImageViewerDialog(state = rendered, controller = controller, onDismiss = {})
                    }
                }
            }
        }

        composeTestRule.onNodeWithContentDescription("photo.jpg").performTouchInput {
            pinch(
                start0 = Offset(100f, 400f),
                end0 = Offset(140f, 400f),
                start1 = Offset(400f, 400f),
                end1 = Offset(360f, 400f),
                durationMillis = 150L,
            )
        }

        val finalScale = controller.state.value.zoomPan.scale
        assertTrue("Expected gradual pinch-out below 3.0x and above 1.2x, got $finalScale", finalScale in 1.2f..2.9f)
    }
}
