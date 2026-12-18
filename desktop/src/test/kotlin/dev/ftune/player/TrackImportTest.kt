package dev.ftune.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TrackImportTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun importingSameAudioWithDifferentNameAddsOnlyOneCopy() {
        val incoming = temporaryFolder.newFolder("incoming")
        val first = File(incoming, "first.mp3").apply { writeText("same audio bytes") }
        val second = File(incoming, "renamed.mp3").apply { writeText("same audio bytes") }
        val library = temporaryFolder.newFolder("library")

        val result = importAudioFiles(listOf(first, second), library)

        assertEquals(1, result.bases.size)
        assertEquals(1, result.duplicates)
        assertEquals(1, library.listFiles()!!.count { it.extension == "mp3" })
    }
}
