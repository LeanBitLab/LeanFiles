package org.leanbitlab.files2.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.ui.state.PdfViewerController

class PdfFormatsTest {
    @Test
    fun detectsPdfExtensionCaseInsensitively() {
        assertTrue(PdfFormats.isPdfFilename("report.pdf"))
        assertTrue(PdfFormats.isPdfFilename("INVOICE.PDF"))
        assertTrue(PdfFormats.isPdfFilename("archive.tar.Pdf"))
        assertFalse(PdfFormats.isPdfFilename("notes.txt"))
        assertFalse(PdfFormats.isPdfFilename("pdf_notes.md"))
    }

    @Test
    fun boundedScaleRespectsMaxDimension() {
        val small = PdfViewerController.computeBoundedScale(600, 800, 2048)
        assertEquals(2.0f, small, 0.001f)

        val large = PdfViewerController.computeBoundedScale(3000, 4000, 2048)
        assertEquals(2048f / 4000f, large, 0.001f)
    }
}
