package dev.ftune.player

import org.junit.Assert.assertEquals
import org.junit.Test

class VocalAlignerTest {
    private val lines = listOf(2_000L to "a", 6_000L to "b")

    private fun VocalAligner.play(from: Long, to: Long, voice: LongRange) {
        for (t in from..to step 20) listen(if (t in voice) 0.9f else 0f, t)
    }

    @Test fun firstLineFollowsFirstVocal() {
        val a = VocalAligner()
        a.play(0, 12_000, 9_000L..11_000L)
        assertEquals(7_000L, a.shift(lines))
    }

    @Test fun shortHitIsNotVocal() {
        val a = VocalAligner()
        a.play(0, 12_000, 9_000L..9_100L)
        assertEquals(0L, a.shift(lines))
    }

    @Test fun noShiftWhenStartWasNotHeard() {
        val a = VocalAligner()
        a.play(8_000, 12_000, 9_000L..11_000L)
        assertEquals(0L, a.shift(lines))
    }
}
