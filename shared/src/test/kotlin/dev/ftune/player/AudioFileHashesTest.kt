package dev.ftune.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AudioFileHashesTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun sha256UsesFileContents() {
        val file = temporaryFolder.newFile("audio.mp3").apply { writeText("abc") }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256(file))
    }

    @Test
    fun existingAudioHashesDeduplicateMatchingContents() {
        val library = temporaryFolder.newFolder("library")
        val first = File(library, "first.mp3").apply { writeText("same audio bytes") }
        File(library, "renamed.m4a").writeText("same audio bytes")

        assertEquals(setOf(sha256(first)), existingAudioHashes(library, setOf("mp3", "m4a")))
    }
}
