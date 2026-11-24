package org.leanbitlab.files2.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFormatsTest {

    @Test
    fun isVideoFilename_recognizesCommonVideoExtensions() {
        assertTrue(VideoFormats.isVideoFilename("sample.mp4"))
        assertTrue(VideoFormats.isVideoFilename("CLIP.M4V"))
        assertTrue(VideoFormats.isVideoFilename("movie.mkv"))
        assertTrue(VideoFormats.isVideoFilename("stream.webm"))
        assertTrue(VideoFormats.isVideoFilename("old_format.avi"))
        assertTrue(VideoFormats.isVideoFilename("recording.mov"))
        assertTrue(VideoFormats.isVideoFilename("phone.3gp"))
        assertTrue(VideoFormats.isVideoFilename("broadcast.ts"))
        assertTrue(VideoFormats.isVideoFilename("flash.flv"))
    }

    @Test
    fun isVideoFilename_rejectsNonVideoFiles() {
        assertFalse(VideoFormats.isVideoFilename("image.jpg"))
        assertFalse(VideoFormats.isVideoFilename("photo.png"))
        assertFalse(VideoFormats.isVideoFilename("audio.mp3"))
        assertFalse(VideoFormats.isVideoFilename("document.pdf"))
        assertFalse(VideoFormats.isVideoFilename("archive.zip"))
        assertFalse(VideoFormats.isVideoFilename("source.kt"))
        assertFalse(VideoFormats.isVideoFilename("no_extension"))
        assertFalse(VideoFormats.isVideoFilename(""))
        assertFalse(VideoFormats.isVideoFilename("folder.with.dot/"))
    }

    @Test
    fun mimeTypeFor_resolvesAccurateMimeTypes() {
        assertEquals("video/mp4", VideoFormats.mimeTypeFor("sample.mp4"))
        assertEquals("video/mp4", VideoFormats.mimeTypeFor("sample.M4V"))
        assertEquals("video/x-matroska", VideoFormats.mimeTypeFor("sample.mkv"))
        assertEquals("video/webm", VideoFormats.mimeTypeFor("sample.webm"))
        assertEquals("video/x-msvideo", VideoFormats.mimeTypeFor("sample.avi"))
        assertEquals("video/quicktime", VideoFormats.mimeTypeFor("sample.mov"))
        assertEquals("video/3gpp", VideoFormats.mimeTypeFor("sample.3gp"))
        assertEquals("video/mp2t", VideoFormats.mimeTypeFor("sample.ts"))
        assertEquals("video/x-flv", VideoFormats.mimeTypeFor("sample.flv"))
        assertEquals("video/*", VideoFormats.mimeTypeFor("sample.unknown"))
    }
}
