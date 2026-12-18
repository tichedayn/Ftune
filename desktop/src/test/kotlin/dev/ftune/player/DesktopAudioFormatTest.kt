package dev.ftune.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.MediaFormat

class DesktopAudioFormatTest {
    @Test
    fun downloadedAudioUsesFormatsSupportedWithoutVlc() {
        assertTrue(isDesktopBuiltInAudioFormat(MediaFormat.M4A))
        assertTrue(isDesktopBuiltInAudioFormat(MediaFormat.MP3))
        assertFalse(isDesktopBuiltInAudioFormat(null))
    }
}
