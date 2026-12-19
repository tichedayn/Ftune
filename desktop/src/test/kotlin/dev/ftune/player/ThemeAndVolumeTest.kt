package dev.ftune.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ThemeAndVolumeTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun firstLaunchVolumeIs25() {
        val store = LibraryStore(File(temporaryFolder.root, "fresh-store.json"))
        assertEquals(25, store.volume)
        assertEquals(25, store.preMuteVolume)
    }

    @Test
    fun savedVolumeSurvivesRestart() {
        val file = File(temporaryFolder.root, "store.json")
        LibraryStore(file).volume = 70
        assertEquals(70, LibraryStore(file).volume)
    }

    @Test
    fun themeTravelsThroughExportAndImport() {
        val source = LibraryStore(File(temporaryFolder.root, "source.json")).apply {
            theme = "ocean"
            dynamicThemes = true
        }
        val destination = LibraryStore(File(temporaryFolder.root, "destination.json"))
        assertEquals("classic", destination.theme)

        destination.importState(source.exportState())

        assertEquals("ocean", destination.theme)
        assertTrue(destination.dynamicThemes)
    }

    @Test
    fun unknownThemeFallsBackToClassic() {
        val destination = LibraryStore(File(temporaryFolder.root, "destination.json"))
        val state = org.json.JSONObject().put("settings", org.json.JSONObject().put("theme", "from-the-future"))
        destination.importState(state)
        assertEquals("classic", destination.theme)
    }
}
