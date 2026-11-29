package org.leanbitlab.files2.host

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalUriResolverTest {

    @Test
    fun classifiesSupportedExternalMimeTypesAndExtensions() {
        assertEquals(ExternalViewKind.PDF, ExternalUriResolver.classify("42", "application/pdf"))
        assertEquals(
            ExternalViewKind.DOCX,
            ExternalUriResolver.classify("report", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        )
        assertEquals(ExternalViewKind.DOCX, ExternalUriResolver.classify("notes.docx", "application/octet-stream"))
        assertEquals(ExternalViewKind.TEXT, ExternalUriResolver.classify("README.md", "text/markdown"))
        assertEquals(ExternalViewKind.TEXT, ExternalUriResolver.classify("README.md", "application/octet-stream"))
        assertEquals(ExternalViewKind.HTML, ExternalUriResolver.classify("page.html", "text/html"))
        assertEquals(ExternalViewKind.IMAGE, ExternalUriResolver.classify("42", "image/webp"))
        assertEquals(ExternalViewKind.VIDEO, ExternalUriResolver.classify("clip.mp4", "video/mp4"))
        assertEquals(ExternalViewKind.AUDIO, ExternalUriResolver.classify("track.flac", "audio/flac"))
        assertEquals(ExternalViewKind.UNSUPPORTED, ExternalUriResolver.classify("app.apk", "application/vnd.android.package-archive"))
        assertEquals(ExternalViewKind.UNSUPPORTED, ExternalUriResolver.classify("1234", "application/octet-stream"))
    }

    @Test
    fun resolvesFileAndContentActionViewIntents() {
        val pdfIntent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("file:///sdcard/Download/spec.pdf"), "application/pdf")
        val resolvedPdf = ExternalUriResolver.resolveViewTarget(pdfIntent, null)
        assertNotNull(resolvedPdf)
        assertEquals(ExternalViewKind.PDF, resolvedPdf?.kind)
        assertEquals("/sdcard/Download/spec.pdf", resolvedPdf?.path)
        assertEquals("spec.pdf", resolvedPdf?.displayName)

        val mdIntent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://com.example.docs/file/README.md"), "text/markdown")
        val resolvedMd = ExternalUriResolver.resolveViewTarget(mdIntent, null)
        assertEquals(ExternalViewKind.TEXT, resolvedMd?.kind)
        assertEquals("content://com.example.docs/file/README.md", resolvedMd?.path)
        assertEquals("README.md", resolvedMd?.displayName)

        assertNull(ExternalUriResolver.resolveViewTarget(Intent(Intent.ACTION_MAIN), null))
    }
}
