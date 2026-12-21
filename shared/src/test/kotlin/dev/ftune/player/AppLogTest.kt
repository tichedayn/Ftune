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

    @Test
    fun putsNewestEntriesFirst() {
        AppLog.initialize(temporaryFolder.newFolder("order"))

        AppLog.error("first failure", IllegalStateException("one"))
        AppLog.error("second failure", IllegalStateException("two"))
        AppLog.error("third failure", IllegalStateException("three"))

        val output = AppLog.readAll()
        val third = output.indexOf("third failure")
        val second = output.indexOf("second failure")
        val first = output.indexOf("first failure")
        assertTrue(third in 0 until second)
        assertTrue(second < first)
        // стек записи остаётся под своим заголовком
        assertTrue(output.indexOf("IllegalStateException: three") in third until second)
    }
}
