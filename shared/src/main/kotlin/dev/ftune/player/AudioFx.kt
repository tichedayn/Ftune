package dev.ftune.player

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/**
 * Настройки звука: 10-полосный эквалайзер и кроссфейд между треками.
 * Живут отдельно от интерфейса (как [Pulse]), чтобы движки читали их напрямую.
 * Любое изменение сообщается слушателям; с commit = true оно ещё и сохраняется на диск.
 */
object AudioFx {
    /** Центральные частоты полос, Гц. */
    val FREQS = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    const val MIN_DB = -12f
    const val MAX_DB = 12f
    const val MIN_FADE_SEC = 1
    const val MAX_FADE_SEC = 12
    const val DEFAULT_FADE_SEC = 4

    class Preset(val title: String, val gains: FloatArray)

    val PRESETS: List<Preset> = listOf(
        Preset("Плоский", floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        Preset("Бас", floatArrayOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f)),
        Preset("Высокие", floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f)),
        Preset("Голос", floatArrayOf(-2f, -2f, -1f, 1f, 3f, 4f, 3f, 1f, 0f, -1f)),
        Preset("Рок", floatArrayOf(5f, 4f, 2f, -1f, -2f, -1f, 2f, 4f, 5f, 5f)),
        Preset("Поп", floatArrayOf(-1f, 1f, 3f, 4f, 3f, 0f, -1f, -1f, 1f, 2f)),
        Preset("Электроника", floatArrayOf(5f, 4f, 1f, 0f, -2f, 2f, 1f, 2f, 4f, 5f)),
        Preset("Классика", floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, -2f, -2f, -2f, -4f)),
    )

    @Volatile var eqEnabled: Boolean = false
        private set
    /** Замещается целиком при изменении, поэтому читать можно из любого потока без блокировок. */
    @Volatile var gains: FloatArray = FloatArray(FREQS.size)
        private set
    @Volatile var crossfadeEnabled: Boolean = false
        private set
    @Volatile var crossfadeSec: Int = DEFAULT_FADE_SEC
        private set
    /** Нормализация громкости, см. [Loudness]. */
    @Volatile var normalize: Boolean = false
        private set
    /** Растёт при каждом изменении эквалайзера: DSP по нему узнаёт, что пора пересчитать фильтры. */
    @Volatile var eqVersion: Int = 0
        private set

    val listeners = CopyOnWriteArrayList<() -> Unit>()
    /** Сохранение на диск; задаётся при запуске. */
    @Volatile var persist: (() -> Unit)? = null

    fun crossfadeMs(): Long = if (crossfadeEnabled) crossfadeSec * 1000L else 0L

    fun isFlat(g: FloatArray = gains) = g.all { it == 0f }

    fun setEqEnabled(on: Boolean, commit: Boolean = true) {
        if (eqEnabled == on) return
        eqEnabled = on
        eqVersion++
        changed(commit)
    }

    fun setGains(g: FloatArray, commit: Boolean) {
        gains = FloatArray(FREQS.size) { g.getOrElse(it) { 0f }.coerceIn(MIN_DB, MAX_DB) }
        eqVersion++
        changed(commit)
    }

    fun setCrossfadeEnabled(on: Boolean) {
        if (crossfadeEnabled == on) return
        crossfadeEnabled = on
        changed(true)
    }

    fun setNormalize(on: Boolean) {
        if (normalize == on) return
        normalize = on
        changed(true)
    }

    fun setCrossfadeSec(sec: Int, commit: Boolean) {
        crossfadeSec = sec.coerceIn(MIN_FADE_SEC, MAX_FADE_SEC)
        changed(commit)
    }

    /** Подставить сохранённые значения (при запуске и после импорта копии) — без повторного сохранения. */
    fun restore(eq: Boolean, g: FloatArray, xfade: Boolean, xfadeSec: Int, normalizeOn: Boolean = false) {
        normalize = normalizeOn
        eqEnabled = eq
        gains = FloatArray(FREQS.size) { g.getOrElse(it) { 0f }.coerceIn(MIN_DB, MAX_DB) }
        crossfadeEnabled = xfade
        crossfadeSec = xfadeSec.coerceIn(MIN_FADE_SEC, MAX_FADE_SEC)
        eqVersion++
        changed(false)
    }

    private fun changed(commit: Boolean) {
        for (l in listeners) AppLog.logged("AudioFx.changed") { l() }
        if (commit) AppLog.logged("AudioFx.changed #2") { persist?.invoke() }
    }

    /** Усиление для произвольной частоты: интерполяция между полосами по логарифму частоты. */
    fun gainAt(freq: Double, g: FloatArray = gains): Float {
        if (freq <= FREQS.first()) return g.first()
        if (freq >= FREQS.last()) return g.last()
        for (i in 0 until FREQS.size - 1) {
            val a = FREQS[i].toDouble()
            val b = FREQS[i + 1].toDouble()
            if (freq in a..b) {
                val t = ((ln(freq) - ln(a)) / (ln(b) - ln(a))).toFloat()
                return g[i] + (g[i + 1] - g[i]) * t
            }
        }
        return 0f
    }

    fun encode(g: FloatArray): String = g.joinToString(",") { if (it == it.toInt().toFloat()) it.toInt().toString() else it.toString() }

    fun decode(s: String?): FloatArray {
        val out = FloatArray(FREQS.size)
        if (s.isNullOrBlank()) return out
        s.split(',').forEachIndexed { i, p -> if (i < out.size) out[i] = (p.trim().toFloatOrNull() ?: 0f).coerceIn(MIN_DB, MAX_DB) }
        return out
    }
}

/**
 * Программный эквалайзер для 16-битного little-endian PCM (движок JavaSound: flac, ogg):
 * 10 пиковых биквад-фильтров подряд. Коэффициенты пересчитываются, когда в [AudioFx] что-то поменялось.
 */
class BiquadEq(private val sampleRate: Float, private val channels: Int) {
    private val nb = AudioFx.FREQS.size
    private var ver = -1
    private var wasOn = false
    private val on = BooleanArray(nb)
    private val b0 = DoubleArray(nb)
    private val b1 = DoubleArray(nb)
    private val b2 = DoubleArray(nb)
    private val a1 = DoubleArray(nb)
    private val a2 = DoubleArray(nb)
    private val x1 = Array(nb) { DoubleArray(channels) }
    private val x2 = Array(nb) { DoubleArray(channels) }
    private val y1 = Array(nb) { DoubleArray(channels) }
    private val y2 = Array(nb) { DoubleArray(channels) }

    private fun recalc() {
        val g = AudioFx.gains
        for (i in 0 until nb) {
            val f = AudioFx.FREQS[i].toDouble()
            val gain = g[i].toDouble()
            if (kotlin.math.abs(gain) < 0.05 || f >= sampleRate * 0.45) { on[i] = false; continue }
            val a = 10.0.pow(gain / 40.0)
            val w0 = 2.0 * PI * f / sampleRate
            val alpha = sin(w0) / (2.0 * Q)
            val c = cos(w0)
            val a0 = 1.0 + alpha / a
            b0[i] = (1.0 + alpha * a) / a0
            b1[i] = (-2.0 * c) / a0
            b2[i] = (1.0 - alpha * a) / a0
            a1[i] = (-2.0 * c) / a0
            a2[i] = (1.0 - alpha / a) / a0
            on[i] = true
        }
    }

    private fun clearState() {
        for (i in 0 until nb) for (c in 0 until channels) { x1[i][c] = 0.0; x2[i][c] = 0.0; y1[i][c] = 0.0; y2[i][c] = 0.0 }
    }

    /** Обрабатывает первые [n] байт буфера на месте. */
    fun process(buf: ByteArray, n: Int) {
        if (!AudioFx.eqEnabled) { wasOn = false; return }
        val v = AudioFx.eqVersion
        if (v != ver) { ver = v; recalc() }
        if (!wasOn) { clearState(); wasOn = true }
        if (on.none { it }) return
        var i = 0
        var ch = 0
        while (i + 1 < n) {
            var s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toDouble()
            for (b in 0 until nb) {
                if (!on[b]) continue
                val y = b0[b] * s + b1[b] * x1[b][ch] + b2[b] * x2[b][ch] - a1[b] * y1[b][ch] - a2[b] * y2[b][ch]
                x2[b][ch] = x1[b][ch]; x1[b][ch] = s
                y2[b][ch] = y1[b][ch]; y1[b][ch] = y
                s = y
            }
            val o = s.toInt().coerceIn(-32768, 32767)
            buf[i] = o.toByte()
            buf[i + 1] = (o shr 8).toByte()
            i += 2
            ch = if (ch + 1 >= channels) 0 else ch + 1
        }
    }

    private companion object {
        const val Q = 1.41 // ширина ≈ октава: соседние полосы перекрываются без провалов
    }
}
