package dev.ftune.player

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class AudioFxTest {
    @After
    fun reset() = AudioFx.restore(false, FloatArray(AudioFx.FREQS.size), false, AudioFx.DEFAULT_FADE_SEC)

    private fun tone(freq: Double, sr: Float, seconds: Double): ByteArray {
        val frames = (sr * seconds).toInt()
        val out = ByteArray(frames * 2)
        for (f in 0 until frames) {
            val v = (sin(2 * PI * freq * f / sr) * 8000).toInt()
            out[f * 2] = v.toByte()
            out[f * 2 + 1] = (v shr 8).toByte()
        }
        return out
    }

    private fun rmsOfSecondHalf(b: ByteArray): Double {
        var s = 0.0
        var n = 0
        var i = b.size / 2
        while (i + 1 < b.size) {
            val v = ((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xFF)).toShort().toDouble()
            s += v * v
            n++
            i += 2
        }
        return sqrt(s / n)
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val g = floatArrayOf(0f, 1.5f, -3f, 12f, 0f, 0f, 0f, 0f, 0f, -12f)
        assertArrayEquals(g, AudioFx.decode(AudioFx.encode(g)), 0f)
        assertEquals(AudioFx.FREQS.size, AudioFx.decode("").size)
        assertEquals(12f, AudioFx.decode("99")[0], 0f) // за пределами диапазона обрезается
    }

    @Test
    fun gainInterpolatesBetweenBands() {
        val g = FloatArray(AudioFx.FREQS.size)
        g[5] = 12f // 1 кГц
        assertEquals(12f, AudioFx.gainAt(1000.0, g), 0.001f)
        assertEquals(0f, AudioFx.gainAt(20.0, g), 0.001f)
        assertTrue(AudioFx.gainAt(1414.0, g) in 5f..7f)
    }

    @Test
    fun crossfadeLengthFollowsToggle() {
        AudioFx.setCrossfadeSec(6, commit = false)
        assertEquals(0L, AudioFx.crossfadeMs())
        AudioFx.setCrossfadeEnabled(true)
        assertEquals(6000L, AudioFx.crossfadeMs())
    }

    @Test
    fun equalizerBoostsOnlyTheChosenBand() {
        val sr = 44100f
        val g = FloatArray(AudioFx.FREQS.size)
        g[5] = 12f
        AudioFx.setEqEnabled(true, commit = false)
        AudioFx.setGains(g, commit = false)

        fun gainDb(freq: Double): Double {
            val src = tone(freq, sr, 1.0)
            val out = src.copyOf()
            BiquadEq(sr, 1).process(out, out.size)
            return 20 * kotlin.math.log10(rmsOfSecondHalf(out) / rmsOfSecondHalf(src))
        }
        assertEquals(12.0, gainDb(1000.0), 0.3)
        assertTrue(gainDb(125.0) < 0.5)
        assertTrue(gainDb(8000.0) < 0.5)
    }

    @Test
    fun disabledEqualizerLeavesSoundUntouched() {
        val src = tone(1000.0, 44100f, 0.5)
        val out = src.copyOf()
        AudioFx.setGains(FloatArray(AudioFx.FREQS.size) { 6f }, commit = false)
        BiquadEq(44100f, 1).process(out, out.size) // эквалайзер выключен
        assertArrayEquals(src, out)
    }
}
