package org.leanbitlab.files2.ui.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransferAccessibilityAnnouncerTest {

    private val announcer = TransferAccessibilityAnnouncer()

    @Test
    fun jobStart_announcesFileName() {
        val progress = ActiveTransferProgress(
            jobId = 1L,
            currentFileName = "video.mp4",
            transferredBytes = 0L,
            totalBytes = 1000L,
            isRunning = true,
        )
        val msg = announcer.evaluateAnnouncement(progress)
        assertEquals("Transfer started: video.mp4", msg)
    }

    @Test
    fun quartileMilestones_announceOnlyOncePerQuartile() {
        val base = ActiveTransferProgress(
            jobId = 1L,
            currentFileName = "archive.tar",
            totalBytes = 1000L,
            isRunning = true,
        )

        // Start
        announcer.evaluateAnnouncement(base)

        // 10% -> below 25%, no announcement
        assertNull(announcer.evaluateAnnouncement(base.copy(transferredBytes = 100L)))

        // 25% -> triggers 25% announcement
        assertEquals("Transfer 25% complete", announcer.evaluateAnnouncement(base.copy(transferredBytes = 250L)))

        // 35% -> still in first quartile, throttled
        assertNull(announcer.evaluateAnnouncement(base.copy(transferredBytes = 350L)))

        // 50% -> triggers 50% announcement
        assertEquals("Transfer 50% complete", announcer.evaluateAnnouncement(base.copy(transferredBytes = 500L)))

        // 60% -> still in second quartile, throttled
        assertNull(announcer.evaluateAnnouncement(base.copy(transferredBytes = 600L)))

        // 75% -> triggers 75% announcement
        assertEquals("Transfer 75% complete", announcer.evaluateAnnouncement(base.copy(transferredBytes = 750L)))

        // 90% -> throttled
        assertNull(announcer.evaluateAnnouncement(base.copy(transferredBytes = 900L)))

        // 100% -> triggers 100% announcement
        assertEquals("Transfer 100% complete", announcer.evaluateAnnouncement(base.copy(transferredBytes = 1000L)))
    }

    @Test
    fun pauseAndResume_announcesStateTransitions() {
        val running = ActiveTransferProgress(jobId = 1L, isRunning = true, totalBytes = 100L)
        announcer.evaluateAnnouncement(running)

        val paused = running.copy(isPaused = true, isRunning = false)
        assertEquals("Transfer paused", announcer.evaluateAnnouncement(paused))

        // Duplicate paused calls do not re-announce
        assertNull(announcer.evaluateAnnouncement(paused))

        val resumed = running.copy(isPaused = false, isRunning = true)
        assertEquals("Transfer resumed", announcer.evaluateAnnouncement(resumed))
    }

    @Test
    fun completion_announcesWhenJobStops() {
        val running = ActiveTransferProgress(jobId = 1L, isRunning = true, totalBytes = 100L)
        announcer.evaluateAnnouncement(running)

        val completed = running.copy(isRunning = false)
        assertEquals("Transfer complete", announcer.evaluateAnnouncement(completed))

        // Subsequent idle reports return null
        assertNull(announcer.evaluateAnnouncement(completed))
    }

    @Test
    fun cancel_isSilentAndAPausedJobIsNotSpokenAsStarted() {
        announcer.evaluateAnnouncement(ActiveTransferProgress(jobId = 1L, isRunning = true, totalBytes = 100L))
        assertNull(announcer.evaluateAnnouncement(ActiveTransferProgress()))
        assertEquals("Transfer paused", announcer.evaluateAnnouncement(ActiveTransferProgress(jobId = 2L, isPaused = true)))
    }
}
