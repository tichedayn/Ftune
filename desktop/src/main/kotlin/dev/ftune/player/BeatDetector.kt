package dev.ftune.player

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Пульс как у индикатора уровня в программах обработки звука. Уровень баса «скачет» вверх-вниз;
 * каждая вершина, которая дошла до верха шкалы, даёт удар — ровно в момент пика.
 *
 * Как это работает:
 *  — уровень чуть сглаживается (≈12 мс), чтобы не ловить шум между отсчётами спектра;
 *  — верх шкалы — недавний максимум (быстро растёт, ~8 с опускается), поэтому всё считается относительно
 *    самого трека и не зависит от громкости, выставленной у плеера (движки отдают уровень до регулятора громкости);
 *  — вершина — момент, когда уровень перестал расти и пошёл вниз; удар даётся, если вершина достигла
 *    верхней части шкалы и поднялась над предыдущей впадиной (иначе ровный гул считался бы за удары);
 *  — тишина (уровень 0) ударов не даёт.
 */
class BeatDetector {
    private var lastNs = 0L
    private var lastBeatNs = 0L
    private var top = 0.03f
    private var lv = 0f
    private var prevLv = 0f
    private var rising = false
    private var valley = 0f
    private var envelope = 0f
    private var shown = 0f

    fun update(level: Float, nowNs: Long): Float {
        val dt = if (lastNs == 0L) 0.016f else ((nowNs - lastNs) / 1e9f).coerceIn(0f, 0.1f)
        lastNs = nowNs

        lv += (level - lv) * (1f - exp(-dt / 0.012f))
        // верх шкалы; нижний предел, чтобы шум в тишине не считался ударом
        top = if (lv > top) top + (lv - top) * (1f - exp(-dt / 0.05f)) else top * exp(-dt / 8f)
        top = max(top, 0.03f)

        if (lv > prevLv) {
            rising = true
        } else if (lv < prevLv) {
            if (rising) {
                // prevLv — вершина
                rising = false
                val peak = prevLv
                if (peak >= 0.7f * top && peak - valley >= 0.15f * top && nowNs - lastBeatNs > 85_000_000L) {
                    lastBeatNs = nowNs
                    envelope = max(envelope, 0.55f + 0.45f * (peak / top).coerceAtMost(1f))
                }
                valley = lv
            }
            valley = min(valley, lv)
        }
        prevLv = lv

        envelope *= exp(-dt / 0.15f)
        // между ударами подсветка слегка следует за самим уровнем, как стрелка индикатора
        val follow = (lv / top).coerceIn(0f, 1f).let { it * it * it * 0.25f }
        shown += (max(envelope, follow) - shown) * (1f - exp(-dt / 0.02f))
        return shown.coerceIn(0f, 1f)
    }
}
