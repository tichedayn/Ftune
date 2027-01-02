package dev.ftune.player

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/** Пульс фона под музыку (ПК и Android). По умолчанию выключен: тогда звук не анализируется. */
object Pulse {
    /** Сила вспышки и прыжка: 1 — обычная. */
    var strength by mutableFloatStateOf(1f)
    /** Чувствительность детектора: больше — ловит более слабые удары; 1 — обычная. */
    var sensitivity by mutableFloatStateOf(1f)
    /** Мягкое свечение в такт голосу поверх басового пульса. */
    var vocal by mutableStateOf(true)
    /** Подпрыгивает ли обложка в бит. */
    var bounce by mutableStateOf(true)
    private var on by mutableStateOf(false)
    var enabled: Boolean
        get() = on
        set(value) {
            if (on == value) return
            on = value
            listeners.forEach { try { it() } catch (e: Throwable) { AppLog.error("Pulse listener failed", e) } }
        }
    val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    /** Сохраняет настройки; назначается платформой. */
    var persist: () -> Unit = {}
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

/** Настройки пульса в разделе «Звук» — одинаковые на ПК и Android. */
@Composable
fun PulseSection(switch: @Composable (checked: Boolean, onChange: (Boolean) -> Unit) -> Unit) {
    ListItem(
        headlineContent = { Text(tr("Пульс фона под музыку")) },
        supportingContent = { Text(tr("Фон большого плеера бьётся в такт басу. Выключите, если мешает или нагружает систему")) },
        trailingContent = { switch(Pulse.enabled) { Pulse.enabled = it; Pulse.persist() } }
    )
    if (!Pulse.enabled) return
    ListItem(
        headlineContent = { Text(tr("Сила пульса: {0}%", (Pulse.strength * 100).toInt())) },
        supportingContent = { MiniSlider(Pulse.strength, { Pulse.strength = it }, 0.25f..2f, onValueChangeFinished = { Pulse.persist() }) }
    )
    ListItem(
        headlineContent = { Text(tr("Чувствительность: {0}%", Math.round(Pulse.sensitivity * 100))) },
        supportingContent = {
            // шкала степенная: середина — 100%, края — 50% и 200%
            MiniSlider(
                kotlin.math.log2(Pulse.sensitivity),
                { Pulse.sensitivity = Math.pow(2.0, it.toDouble()).toFloat() },
                -1f..1f,
                onValueChangeFinished = { Pulse.persist() }
            )
        }
    )
    ListItem(
        headlineContent = { Text(tr("Реагировать на вокал")) },
        trailingContent = { switch(Pulse.vocal) { Pulse.vocal = it; Pulse.persist() } }
    )
    ListItem(
        headlineContent = { Text(tr("Обложка подпрыгивает в бит")) },
        trailingContent = { switch(Pulse.bounce) { Pulse.bounce = it; Pulse.persist() } }
    )
}
