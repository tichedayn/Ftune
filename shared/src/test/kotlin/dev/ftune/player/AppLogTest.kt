package dev.ftune.player

import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppLogTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun recordsExceptionsAndMakesThemAvailableForCopying() {
        AppLog.initialize(temporaryFolder.root)

        AppLog.error("download failed https://example.com/audio?token=secret", IllegalStateException("offline"))

        val output = AppLog.readAll()
        assertTrue(output.contains("download failed"))
        assertTrue(output.contains("offline"))
        assertTrue(output.contains("?<redacted>"))
        assertTrue(!output.contains("secret"))
    }
}
