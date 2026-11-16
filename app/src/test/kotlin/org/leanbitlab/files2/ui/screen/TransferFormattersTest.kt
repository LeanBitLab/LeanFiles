package org.leanbitlab.files2.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferFormattersTest {

    @Test
    fun formatSpeed_convertsUnitsCorrectly() {
        assertEquals("0 B/s", TransferFormatters.formatSpeed(0L))
        assertEquals("500 B/s", TransferFormatters.formatSpeed(500L))
        assertEquals("1.5 KB/s", TransferFormatters.formatSpeed(1536L))
        assertEquals("14.2 MB/s", TransferFormatters.formatSpeed(14889779L))
        assertEquals("1.25 GB/s", TransferFormatters.formatSpeed(1342177280L))
    }

    @Test
    fun formatEta_formatsAllRanges() {
        assertEquals("Paused", TransferFormatters.formatEta(30L, isPaused = true))
        assertEquals("Calculating...", TransferFormatters.formatEta(-1L, isPaused = false))
        assertEquals("Complete", TransferFormatters.formatEta(0L, isPaused = false))
        assertEquals("42s remaining", TransferFormatters.formatEta(42L, isPaused = false))
        assertEquals("2m 15s remaining", TransferFormatters.formatEta(135L, isPaused = false))
        assertEquals("1h 10m remaining", TransferFormatters.formatEta(4200L, isPaused = false))
    }

    @Test
    fun formatBytes_convertsUnits() {
        assertEquals("0 B", TransferFormatters.formatBytes(-5L))
        assertEquals("100 B", TransferFormatters.formatBytes(100L))
        assertEquals("4.0 KB", TransferFormatters.formatBytes(4096L))
        assertEquals("2.5 MB", TransferFormatters.formatBytes(2621440L))
        assertEquals("1.50 GB", TransferFormatters.formatBytes(1610612736L))
    }
}
