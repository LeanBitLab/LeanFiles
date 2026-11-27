package org.leanbitlab.files2.data.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFormatsTest {
    @Test
    fun detectsSupportedAudioExtensions() {
        assertTrue(AudioFormats.isAudioFilename("track.mp3"))
        assertTrue(AudioFormats.isAudioFilename("album.FLAC"))
        assertTrue(AudioFormats.isAudioFilename("voice.ogg"))
        assertTrue(AudioFormats.isAudioFilename("podcast.opus"))
        assertTrue(AudioFormats.isAudioFilename("sample.wav"))
        assertTrue(AudioFormats.isAudioFilename("song.m4a"))
        assertFalse(AudioFormats.isAudioFilename("movie.mp4"))
        assertFalse(AudioFormats.isAudioFilename("document.pdf"))
    }
}
