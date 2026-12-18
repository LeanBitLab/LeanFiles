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
import kotlin.math.abs
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
        var muteToggled = false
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
                    onToggleMute = { muteToggled = true },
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

        // Seven controls: Close, lock, Previous | Play | Next, fit, mute; Play in the exact middle with equal gaps.
        fun box(d: String) = composeTestRule.onNodeWithContentDescription(d).getUnclippedBoundsInRoot()
        val close = box("Close"); val lock = box("Lock rotation"); val prev = box("Previous video")
        val play = box("Play"); val next = box("Next video"); val fit = box("Fit to screen"); val mute = box("Mute")
        assertTrue("Order", close.right <= lock.left && lock.right <= prev.left && prev.right <= play.left &&
            play.right <= next.left && next.right <= fit.left && fit.right <= mute.left)
        val bar = composeTestRule.onNodeWithText("clip.mp4").getUnclippedBoundsInRoot()
        assertTrue("Play centred", abs(((play.left + play.right) / 2 - (bar.left + bar.right) / 2).value) <= 1f)
        val gaps = listOf(lock.left - close.right, prev.left - lock.right, play.left - prev.right,
            next.left - play.right, fit.left - next.right, mute.left - fit.right)
        assertTrue("Equal gaps", gaps.all { abs((it - gaps[0]).value) <= 1f })
        assertTrue("Buttons are at least 36dp", (close.bottom - close.top) >= 36.dp && (mute.bottom - mute.top) >= 36.dp)

        composeTestRule.onNodeWithContentDescription("Lock rotation").performClick()
        composeTestRule.onNodeWithContentDescription("Fit to screen").performClick()
        composeTestRule.onNodeWithContentDescription("Mute").performClick()
        composeTestRule.onNodeWithContentDescription("Close").performClick()
        assertTrue(muteToggled)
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

    @Test
    fun videoPlayerController_muteStaysAcrossVideosUntilToggledOffAndResetsOnClose() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = VideoPlayerController(context, CoroutineScope(Dispatchers.Unconfined))
        val items = listOf(VideoPlaylistItem("/nonexistent/a.mp4", "a.mp4"), VideoPlaylistItem("/nonexistent/b.mp4", "b.mp4"))
        controller.open("/nonexistent/a.mp4", "a.mp4", items)
        assertFalse(controller.state.value.isMuted)

        controller.toggleMute()
        controller.nextVideo()
        assertTrue("mute carries to the next video", controller.state.value.isMuted)
        controller.previousVideo()
        assertTrue(controller.state.value.isMuted)

        controller.adjustVolume(0.1f)
        assertFalse("a volume swipe unmutes", controller.state.value.isMuted)
        controller.nextVideo()
        assertFalse(controller.state.value.isMuted)

        controller.toggleMute()
        controller.release()
        assertFalse("closing the player clears mute", controller.state.value.isMuted)
    }

    @Test
    fun videoPlayerController_nextShowsNoLoadingChipButFirstOpenDoes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = VideoPlayerController(context, scope)
        val seen = mutableListOf<Boolean>()
        val job = scope.launch { controller.state.collect { seen += it.isBuffering } }
        val items = listOf(VideoPlaylistItem("/nonexistent/a.mp4", "a.mp4"), VideoPlaylistItem("/nonexistent/b.mp4", "b.mp4"))
        controller.open("/nonexistent/a.mp4", "a.mp4", items)
        assertTrue("first open shows Loading", seen.contains(true))
        seen.clear()
        controller.nextVideo()
        assertFalse("next must not show Loading", seen.contains(true))
        job.cancel()
        controller.release()
    }

    @Test
    fun viewerSystemBars_keepsIconsLightWhileOpenAndRestoresOnLeave() {
        var window: android.view.Window? = null
        var present by mutableStateOf(true)
        var hide by mutableStateOf(false)
        composeTestRule.setContent {
            val w = org.leanbitlab.files2.ui.state.findActivity(androidx.compose.ui.platform.LocalContext.current)!!.window
            window = w
            androidx.compose.runtime.remember {
                androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars = true
            }
            if (present) ViewerSystemBars(hideStatusBar = hide)
        }
        val w = window!!
        val controller = androidx.core.view.WindowCompat.getInsetsController(w, w.decorView)

        composeTestRule.waitForIdle()
        assertFalse("icons light while a viewer is open", controller.isAppearanceLightStatusBars)
        hide = true
        composeTestRule.waitForIdle()
        assertFalse("icons stay light while the bar is hidden", controller.isAppearanceLightStatusBars)
        present = false
        composeTestRule.waitForIdle()
        assertTrue("leaving the viewer restores the icon colour", controller.isAppearanceLightStatusBars)
    }
}
