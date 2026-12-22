package dev.ftune.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Удары по резкому росту уровня баса. Сравниваем быстрое среднее (≈10 мс) с медленным (≈0,3 с):
 * разница — это «выброс» над текущим фоном, поэтому ровный гул и плавные нарастания ударов не дают,
 * а каждый кик, даже тихий, ловится. Порог адаптивный: среднее выбросов плюс их разброс за ≈1,5 с,
 * с нижней границей относительно верха шкалы (≈8 с, не зависит от громкости плеера).
 * После удара детектор «перезаряжается», когда выброс спадёт, и не срабатывает чаще чем раз в 90 мс.
 *
 * Старт трека / снятие с паузы: медленное среднее начинало с нуля, и первые ≈0,3 с любой звук выглядел
 * «резким ростом» — фон дёргался серией ложных вспышек (рябь). Теперь после тишины (и по [reset])
 * средние сразу выставляются на текущий уровень, а ~0,45 с удары не засчитываются, пока пороги прогреваются.
 */
/** Пульс фона под музыку: можно выключить в настройках — тогда спектр не снимается и ничего не считается. */
object Pulse {
    /** Сила вспышки и прыжка: 1 — обычная. */
    var strength by mutableFloatStateOf(1f)
    /** Чувствительность детектора: больше — ловит более слабые удары; 1 — обычная. */
    var sensitivity by mutableFloatStateOf(1f)
    /** Мягкое свечение в такт голосу поверх басового пульса. */
    var vocal by mutableStateOf(true)
    /** Подпрыгивает ли обложка в бит. */
    var bounce by mutableStateOf(true)
    @Volatile var enabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            listeners.forEach { try { it() } catch (loggedError: Throwable) { AppLog.error("Caught exception in BeatDetector.Pulse.<init>", loggedError) } }
        }
    val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
}

class BeatDetector {
    private var lastNs = 0L
    private var lastBeatNs = 0L
    private var fast = 0f
    private var slow = 0f
    private var top = 0.03f
    private var mean = 0f
    private var variance = 0f
    private var prevDiff = 0f
    private var armed = true
    private var envelope = 0f
    private var shown = 0f
    private var quietS = 0f
    private var warm = 0f
    private var needSeed = true

    /** Новый трек или возобновление: забыть накопленное, заново прогреть пороги. */
    fun reset() {
        lastNs = 0L
        lastBeatNs = 0L
        fast = 0f; slow = 0f; mean = 0f; variance = 0f; prevDiff = 0f
        armed = true
        envelope = 0f
        shown = 0f
        quietS = 0f
        warm = 0f
        needSeed = true
    }

    fun update(level: Float, nowNs: Long): Float {
        val dt = if (lastNs == 0L) 0.016f else ((nowNs - lastNs) / 1e9f).coerceIn(0.001f, 0.1f)
        lastNs = nowNs

        // тишина дольше 0,15 с — следующий звук считается новым стартом
        if (level < 0.002f) {
            quietS += dt
            if (quietS > 0.15f) needSeed = true
        } else {
            quietS = 0f
            if (needSeed) {
                needSeed = false
                fast = level
                slow = level
                mean = 0f
                variance = 0f
                prevDiff = 0f
                armed = false // не стрелять по самому первому отсчёту
                warm = 0.45f
            }
        }
        if (warm > 0f) warm = max(0f, warm - dt)

        fast += (level - fast) * (1f - exp(-dt / 0.010f))
        // пока идёт прогрев, медленное среднее подтягивается быстро, чтобы порог не «ехал» от нуля
        slow += (level - slow) * (1f - exp(-dt / (if (warm > 0f) 0.08f else 0.30f)))
        top = if (fast > top) top + (fast - top) * (1f - exp(-dt / 0.05f)) else top * exp(-dt / 8f)
        top = max(top, 0.03f)

        val diff = max(0f, fast - slow)
        val k = 1f - exp(-dt / 1.5f)
        val dev = diff - mean
        mean += dev * k
        variance += (dev * dev - variance) * k
        val threshold = max(mean + 1.0f * sqrt(variance), 0.09f * top) / Pulse.sensitivity

        if (diff < 0.5f * threshold) armed = true
        if (warm <= 0f && armed && diff > threshold && diff >= prevDiff && nowNs - lastBeatNs > 90_000_000L) {
            armed = false
            lastBeatNs = nowNs
            envelope = max(envelope, (0.7f + 0.3f * (diff / (0.5f * top)).coerceAtMost(1f)))
        }
        prevDiff = diff

        envelope *= exp(-dt / 0.18f)
        val follow = (fast / top).coerceIn(0f, 1f).let { it * it * 0.25f }
        val target = max(envelope, follow)
        val tau = if (target > shown) 0.008f else 0.03f
        shown += (target - shown) * (1f - exp(-dt / tau))
        return shown.coerceIn(0f, 1f)
    }
}

/**
 * Огибающая средних частот для «пульса по вокалу»: не удары, а плавное дыхание по фразам и слогам.
 * Ровный фон инструментов уходит в нижнюю границу, поэтому светится в основном то, что выделяется над ним.
 */
class VoiceFollower {
    private var lastNs = 0L
    private var smooth = 0f
    private var floor = Float.MAX_VALUE
    private var top = 0f
    private var shown = 0f

    fun reset() {
        lastNs = 0L
        smooth = 0f; top = 0f; shown = 0f
        floor = Float.MAX_VALUE
    }

    fun update(level: Float, nowNs: Long): Float {
        val dt = if (lastNs == 0L) 0.016f else ((nowNs - lastNs) / 1e9f).coerceIn(0.001f, 0.1f)
        lastNs = nowNs
        fun follow(tau: Float) = 1f - exp(-dt / tau)
        smooth += (level - smooth) * follow(if (level > smooth) 0.02f else 0.06f)
        floor = if (smooth < floor) smooth else floor + (smooth - floor) * follow(2.5f)
        top = max(smooth, top * exp(-dt / 6f))
        val range = max(top - floor, max(top * 0.35f, 0.006f))
        val x = ((smooth - floor) / range).coerceIn(0f, 1f)
        val target = x * x
        shown += (target - shown) * follow(if (target > shown) 0.025f else 0.11f)
        return (shown * Pulse.sensitivity).coerceIn(0f, 1f)
    }
}
