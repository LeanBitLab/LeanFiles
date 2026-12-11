package org.leanbitlab.files2.ui.dialogs

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.VideoPlayerState
import org.leanbitlab.files2.data.model.VideoPlaylistItem
import org.leanbitlab.files2.ui.state.VideoPlayerController
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class VideoPlayerControlsUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun videoBottomBar_hasTransportAndOneThinProgressRow() {
        var closed = false
        var aspectToggled = false
        var lockToggled = false
        composeTestRule.setContent {
            PaperInkTheme(darkTheme = true) {
                VideoBottomBar(
                    state = VideoPlayerState(path = "/tmp/clip.mp4", title = "clip.mp4", durationMs = 90_000, positionMs = 15_000),
                    onSeek = {},
                    onPrev = {},
                    onTogglePlay = {},
                    onNext = {},
                    onToggleOrientationLock = { lockToggled = true },
                    onToggleAspect = { aspectToggled = true },
                    onDismiss = { closed = true },
                )
            }
        }
        composeTestRule.onNodeWithText("clip.mp4").assertIsDisplayed()
        composeTestRule.onNodeWithText("00:15").assertIsDisplayed()
        composeTestRule.onNodeWithText("01:30").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Play").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Previous video").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Next video").assertIsDisplayed()

        // Close and rotation lock sit left of the step buttons, fit or fill right of them.
        val close = composeTestRule.onNodeWithContentDescription("Close").getUnclippedBoundsInRoot()
        val lock = composeTestRule.onNodeWithContentDescription("Lock rotation").getUnclippedBoundsInRoot()
        val prev = composeTestRule.onNodeWithContentDescription("Previous video").getUnclippedBoundsInRoot()
        val next = composeTestRule.onNodeWithContentDescription("Next video").getUnclippedBoundsInRoot()
        val fit = composeTestRule.onNodeWithContentDescription("Fit to screen").getUnclippedBoundsInRoot()
        assertTrue("Close left of rotation lock", close.right <= lock.left)
        assertTrue("Rotation lock left of previous", lock.right <= prev.left)
        assertTrue("Fit right of next", next.right <= fit.left)
        assertTrue("Side buttons are at least 40dp", (close.bottom - close.top) >= 40.dp && (fit.bottom - fit.top) >= 40.dp)

        composeTestRule.onNodeWithContentDescription("Lock rotation").performClick()
        composeTestRule.onNodeWithContentDescription("Fit to screen").performClick()
        composeTestRule.onNodeWithContentDescription("Close").performClick()
        assertTrue(lockToggled)
        assertTrue(aspectToggled)
        assertTrue(closed)
    }

    @Test
    fun videoCenterControls_handlesPlayPauseAndPrevNextNavigation() {
        var playing by mutableStateOf(false)
        var prevClicks = 0
        var nextClicks = 0
        composeTestRule.setContent {
            PaperInkTheme(darkTheme = true) {
                Box(modifier = Modifier.size(360.dp, 240.dp)) {
                    VideoCenterControls(
                        isPlaying = playing,
                        hasPrev = true,
                        hasNext = false,
                        onPrev = { prevClicks++ },
                        onTogglePlay = { playing = !playing },
                        onNext = { nextClicks++ },
                    )
                }
            }
        }
        composeTestRule.onNodeWithContentDescription("Previous video").assertIsEnabled().performClick()
        composeTestRule.onNodeWithContentDescription("Next video").assertIsNotEnabled()
        composeTestRule.onNodeWithContentDescription("Play").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Pause").assertIsDisplayed()
        assertEquals(1, prevClicks)
        assertEquals(0, nextClicks)
    }

    @Test
    fun videoPlayerController_playlistNavigationStepsAcrossItems() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = VideoPlayerController(context, CoroutineScope(Dispatchers.Unconfined))
        val items = listOf(
            VideoPlaylistItem("/nonexistent/a.mp4", "a.mp4"),
            VideoPlaylistItem("/nonexistent/b.mkv", "b.mkv"),
            VideoPlaylistItem("/nonexistent/c.webm", "c.webm"),
        )
        controller.open("/nonexistent/b.mkv", "b.mkv", items)
        assertEquals("/nonexistent/b.mkv", controller.state.value.path)
        assertEquals(1, controller.state.value.trackIndex)
        assertEquals(3, controller.state.value.trackCount)
        assertTrue(controller.state.value.hasPrev)
        assertTrue(controller.state.value.hasNext)

        controller.previousVideo()
        assertEquals("/nonexistent/a.mp4", controller.state.value.path)
        assertEquals(0, controller.state.value.trackIndex)
        assertFalse(controller.state.value.hasPrev)
        assertTrue(controller.state.value.hasNext)

        controller.nextVideo()
        controller.nextVideo()
        assertEquals("/nonexistent/c.webm", controller.state.value.path)
        assertEquals(2, controller.state.value.trackIndex)
        assertTrue(controller.state.value.hasPrev)
        assertFalse(controller.state.value.hasNext)

        controller.nextVideo()
        assertEquals("/nonexistent/c.webm", controller.state.value.path)
        controller.release()
    }
}
