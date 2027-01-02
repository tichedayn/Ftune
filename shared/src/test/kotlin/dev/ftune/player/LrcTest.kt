package dev.ftune.player

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcTest {
    @Test fun formatsTime() {
        assertEquals("01:05.43", lrcTime(65_432))
        assertEquals("00:00.00", lrcTime(-20))
        assertEquals("01:00.00", lrcTime(59_996))
    }

    @Test fun readsOffset() {
        assertEquals(-500L, lrcOffset("[ti:x]\n[offset: -500]\n[00:01.00]a"))
        assertEquals(0L, lrcOffset("[00:01.00]a"))
    }

    @Test fun plainLinesSkipTags() {
        assertEquals(listOf("one", "two"), lrcPlainLines("\uFEFF[ar:x]\none\n\n two "))
    }
}
