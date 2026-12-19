package dev.ftune.player

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Удары по резкому росту уровня баса. Сравниваем быстрое среднее (≈10 мс) с медленным (≈0,3 с):
 * разница — это «выброс» над текущим фоном, поэтому ровный гул и плавные нарастания ударов не дают,
 * а каждый кик, даже тихий, ловится. Порог адаптивный: среднее выбросов плюс их разброс за ≈1,5 с,
 * с нижней границей относительно верха шкалы (≈8 с, не зависит от громкости плеера).
 * После удара детектор «перезаряжается», когда выброс спадёт, и не срабатывает чаще чем раз в 110 мс.
 *
 * Старт трека / снятие с паузы: медленное среднее начинало с нуля, и первые ≈0,3 с любой звук выглядел
 * «резким ростом» — фон дёргался серией ложных вспышек (рябь). Теперь после тишины (и по [reset])
 * средние сразу выставляются на текущий уровень, а ~0,45 с удары не засчитываются, пока пороги прогреваются.
 */
/** Пульс фона под музыку: можно выключить в настройках — тогда спектр не снимается и ничего не считается. */
object Pulse {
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
        val threshold = max(mean + 1.3f * sqrt(variance), 0.12f * top)

        if (diff < 0.5f * threshold) armed = true
        if (warm <= 0f && armed && diff > threshold && diff >= prevDiff && nowNs - lastBeatNs > 110_000_000L) {
            armed = false
            lastBeatNs = nowNs
            envelope = max(envelope, (0.6f + 0.4f * (diff / (0.5f * top)).coerceAtMost(1f)))
        }
        prevDiff = diff

        envelope *= exp(-dt / 0.14f)
        val follow = (fast / top).coerceIn(0f, 1f).let { it * it * it * 0.2f }
        val target = max(envelope, follow)
        val tau = if (target > shown) 0.008f else 0.03f
        shown += (target - shown) * (1f - exp(-dt / tau))
        return shown.coerceIn(0f, 1f)
    }
}
