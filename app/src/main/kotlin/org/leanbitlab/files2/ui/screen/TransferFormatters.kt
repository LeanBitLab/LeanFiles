package org.leanbitlab.files2.ui.screen

import java.util.Locale

object TransferFormatters {

    fun formatSpeed(bytesPerSec: Long): String = when {
        bytesPerSec <= 0L -> "0 B/s"
        bytesPerSec < 1024L -> "$bytesPerSec B/s"
        bytesPerSec < 1024L * 1024L -> String.format(Locale.US, "%.1f KB/s", bytesPerSec / 1024.0)
        bytesPerSec < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB/s", bytesPerSec / (1024.0 * 1024.0 * 1024.0))
    }

    fun formatEta(etaSeconds: Long, isPaused: Boolean): String = when {
        isPaused -> "Paused"
        etaSeconds < 0L -> "Calculating..."
        etaSeconds == 0L -> "Complete"
        etaSeconds < 60L -> "${etaSeconds}s remaining"
        etaSeconds < 3600L -> "${etaSeconds / 60}m ${etaSeconds % 60}s remaining"
        else -> "${etaSeconds / 3600}h ${(etaSeconds % 3600) / 60}m remaining"
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 0L -> "0 B"
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
