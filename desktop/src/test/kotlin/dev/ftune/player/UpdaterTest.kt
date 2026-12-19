package dev.ftune.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdaterTest {
    @Test
    fun comparesVersionsByNumber() {
        assertEquals(true, Updater.isNewer("v1.0.10", "1.0.9"))
        assertEquals(false, Updater.isNewer("1.0.1", "1.0.1"))
        assertEquals(false, Updater.isNewer("1.0", "1.0.1"))
    }

    @Test
    fun picksPortableZipForUpdateWithoutInstaller() {
        val urls = listOf(
            "https://github.com/x/releases/download/v1.0.8/Ftune-Setup-1.0.8.exe",
            "https://github.com/x/releases/download/v1.0.8/Ftune-1.0.8.msi",
            "https://github.com/x/releases/download/v1.0.8/Ftune-1.0.8-win-portable.zip"
        )
        assertEquals(urls[2], Updater.findPortableZip(urls))
        assertEquals(null, Updater.findPortableZip(urls.take(2)))
    }

    @Test
    fun rejectsArchivePathsOutsideTarget() {
        val root = File("build/update-test")
        assertEquals(true, Updater.isInside(root, File(root, "app/Ftune.jar")))
        assertEquals(false, Updater.isInside(root, File(root, "../evil.dll")))
    }
}
