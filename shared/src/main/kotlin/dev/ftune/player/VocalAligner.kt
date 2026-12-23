package dev.ftune.player

import kotlin.math.abs

/** Насколько вокал может начаться раньше и позже первой строки, чтобы считаться её началом. */
private const val EARLY_MS = 2500L
private const val LATE_MS = 20_000L

/**
 * Подгонка текста под вокал ролика. Вступления голоса запоминаются с начала трека, даже пока текст
 * ещё ищется. Первое подходящее вступление жёстко привязывает к себе первую строку; дальше сдвиг
 * уточняется только после четырёх устойчивых совпадений с началом фраз.
 */
class VocalAligner {
    private val onsets = mutableListOf<Long>()
    private var startedAt = -1L
    private var heardTo = -1L
    private var quietSince = -1L
    private var rise = -1L

    /** [level] — огибающая голоса 0..1, [position] — время песни. */
    fun listen(level: Float, position: Long) {
        // первый вызов или вернулись раньше места, с которого слушали
        if (startedAt < 0 || position < startedAt - 500) {
            onsets.clear()
            startedAt = position
            heardTo = position
            quietSince = -1L
            rise = -1L
        }
        // уже прослушанное или прыжок вперёд: пропуск в записи вступлений не учитываем
        if (position < heardTo || position - heardTo > 1000) {
            quietSince = -1L
            rise = -1L
            return
        }
        heardTo = position
        if (rise >= 0) {
            // голос должен продержаться: одиночный удар затухает раньше
            if (level < 0.25f) rise = -1L
            else if (position - rise >= 300) {
                onsets.add(rise)
                rise = -1L
            }
        }
        if (level < 0.2f) {
            if (quietSince < 0) quietSince = position
        } else if (level > 0.45f) {
            if (quietSince >= 0 && position - quietSince >= 350) rise = position
            quietSince = -1L
        }
    }

    /** Сдвиг в мс: «+» — вокал позже текста. [lines] — время и текст строк. */
    fun shift(lines: List<Pair<Long, String>>): Long {
        fun sung(text: String) = text != "♪"
        val first = lines.firstOrNull { sung(it.second) }?.first ?: return 0
        // начало не слышали (плеер открыли посреди песни) — привязывать не к чему
        if (startedAt < 0 || startedAt > maxOf(first - EARLY_MS, 1500L)) return 0
        val index = onsets.indexOfFirst { it >= first - EARLY_MS && it <= first + LATE_MS }
        if (index < 0) return 0
        val anchor = onsets[index] - first
        // только начала фраз: перед строкой пауза в тексте или долгая предыдущая строка
        val starts = lines.filterIndexed { i, l ->
            l.first > first && sung(l.second) && (!sung(lines[i - 1].second) || l.first - lines[i - 1].first >= 3500)
        }.map { it.first }
        val gaps = onsets.drop(index + 1).mapNotNull { onset ->
            starts.map { onset - anchor - it }.minByOrNull { abs(it) }?.takeIf { abs(it) <= 2500 }
        }.takeLast(12)
        if (gaps.size < 4) return anchor
        val median = gaps.sorted()[gaps.size / 2]
        val steady = gaps.count { abs(it - median) <= 300 } >= gaps.size * 0.7
        return if (steady && abs(median) > 300) anchor + median else anchor
    }
}
