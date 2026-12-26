package org.leanbitlab.files2.ui.state

class TransferAccessibilityAnnouncer {

    private var currentJobId: Long = 0L
    private var lastAnnouncedQuartile: Int = 0
    private var lastWasPaused: Boolean = false

    fun evaluateAnnouncement(progress: ActiveTransferProgress): String? {
        if (!progress.isRunning && !progress.isPaused) {
            if (currentJobId != 0L) {
                currentJobId = 0L
                lastAnnouncedQuartile = 0
                lastWasPaused = false
                // Cancelling resets the progress to no job; a finished job keeps its id.
                return if (progress.jobId == 0L) null else "Transfer complete"
            }
            return null
        }

        // Job start
        if (progress.jobId != currentJobId && progress.jobId > 0L) {
            currentJobId = progress.jobId
            lastAnnouncedQuartile = 0
            lastWasPaused = progress.isPaused
            if (progress.isPaused) return "Transfer paused"
            val name = progress.currentFileName.ifEmpty { "file" }
            return "Transfer started: $name"
        }

        // Pause state transition
        if (progress.isPaused && !lastWasPaused) {
            lastWasPaused = true
            return "Transfer paused"
        }
        if (!progress.isPaused && lastWasPaused) {
            lastWasPaused = false
            return "Transfer resumed"
        }

        // Quartile milestone progress (25%, 50%, 75%, 100%)
        if (progress.totalBytes > 0L) {
            val percent = ((progress.transferredBytes * 100L) / progress.totalBytes).toInt()
            val targetQuartile = when {
                percent >= 100 -> 100
                percent >= 75 -> 75
                percent >= 50 -> 50
                percent >= 25 -> 25
                else -> 0
            }
            if (targetQuartile > lastAnnouncedQuartile) {
                lastAnnouncedQuartile = targetQuartile
                return "Transfer $targetQuartile% complete"
            }
        }

        return null
    }

    fun reset() {
        currentJobId = 0L
        lastAnnouncedQuartile = 0
        lastWasPaused = false
    }
}
