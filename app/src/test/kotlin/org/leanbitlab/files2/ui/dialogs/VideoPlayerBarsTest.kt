package org.leanbitlab.files2.ui.dialogs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.leanbitlab.files2.data.model.AspectRatioMode
import org.leanbitlab.files2.data.model.VideoGestureFeedback
import org.leanbitlab.files2.data.model.VideoPlayerState

class VideoPlayerBarsTest {

    @Test
    fun formatVideoTime_formatsZeroAndSmallDurations() {
        assertEquals("00:00", formatVideoTime(0))
        assertEquals("00:00", formatVideoTime(-1000))
        assertEquals("00:05", formatVideoTime(5_000))
        assertEquals("00:59", formatVideoTime(59_000))
    }

    @Test
    fun formatVideoTime_formatsMinutesAndSeconds() {
        assertEquals("01:00", formatVideoTime(60_000))
        assertEquals("01:23", formatVideoTime(83_000))
        assertEquals("12:34", formatVideoTime((12 * 60 + 34) * 1000))
        assertEquals("59:59", formatVideoTime((59 * 60 + 59) * 1000))
    }

    @Test
    fun formatVideoTime_formatsHoursWhenExceedingOneHour() {
        assertEquals("01:00:00", formatVideoTime(3600 * 1000))
        assertEquals("01:02:03", formatVideoTime((3600 + 120 + 3) * 1000))
        assertEquals("10:15:30", formatVideoTime((10 * 3600 + 15 * 60 + 30) * 1000))
    }

    @Test
    fun videoPlayerState_defaultsToSafeValues() {
        val state = VideoPlayerState()
        assertEquals("", state.path)
        assertEquals("", state.title)
        assertFalse(state.isPlaying)
        assertFalse(state.isBuffering)
        assertFalse(state.isCompleted)
        assertNull(state.errorMessage)
        assertEquals(0, state.durationMs)
        assertEquals(0, state.positionMs)
        assertEquals(AspectRatioMode.FIT, state.aspectRatio)
        assertFalse(state.isOrientationLocked)
        assertEquals(true, state.showControls)
        assertNull(state.gestureFeedback)
    }

    @Test
    fun videoGestureFeedback_dataClassBehaviors() {
        val b = VideoGestureFeedback.Brightness(75)
        assertEquals(75, b.percent)

        val v = VideoGestureFeedback.Volume(80)
        assertEquals(80, v.percent)

        val s = VideoGestureFeedback.Seek(15_000, 10)
        assertEquals(15_000, s.targetMs)
        assertEquals(10, s.deltaSec)
    }
}
