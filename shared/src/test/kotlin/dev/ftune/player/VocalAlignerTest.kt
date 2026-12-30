package dev.ftune.player

import org.junit.Assert.assertEquals
import org.junit.Test

class VocalAlignerTest {
    private val lines = listOf(2_000L to "a", 7_000L to "b", 15_000L to "c", 21_000L to "d", 30_000L to "e")

    private fun VocalAligner.sing(shift: Long, count: Int = lines.size, from: Long = 0) {
        val voice = lines.take(count).map { it.first + shift }
        for (t in from..50_000L step 20) listen(if (voice.any { t in it..it + 1500 }) 0.9f else 0f, t)
    }

    @Test fun findsIntroShift() {
        val a = VocalAligner()
        a.sing(7_000)
        assertEquals(7_000L, a.shift(lines))
    }

    @Test fun oneVocalIsNotEnough() {
        val a = VocalAligner()
        a.sing(-2_500, count = 1)
        assertEquals(0L, a.shift(lines))
    }

    @Test fun rewindKeepsShift() {
        val a = VocalAligner()
        a.sing(7_000)
        a.listen(0f, 0)
        assertEquals(7_000L, a.shift(lines))
    }

    @Test fun worksWhenStartWasNotHeard() {
        val a = VocalAligner()
        a.sing(1_000, from = 2_000)
        assertEquals(1_000L, a.shift(lines))
    }

    @Test fun evenBeatGivesNoShift() {
        val a = VocalAligner()
        for (t in 0L..50_000L step 20) a.listen(if (t % 1000 >= 500) 0.9f else 0f, t)
        assertEquals(0L, a.shift(lines))
    }
}
