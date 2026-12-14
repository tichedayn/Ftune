package dev.ftune.player

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdaterTest {
    @Test
    fun comparesVersionsByNumber() {
        assertEquals(true, Updater.isNewer("v1.0.10", "1.0.9"))
        assertEquals(false, Updater.isNewer("1.0.1", "1.0.1"))
        assertEquals(false, Updater.isNewer("1.0", "1.0.1"))
    }
}
