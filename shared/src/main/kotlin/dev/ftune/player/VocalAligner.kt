package dev.ftune.player

import kotlin.math.abs

/** В каких пределах ищется сдвиг: раньше текста и позже него. */
private const val EARLY_MS = 3000L
private const val LATE_MS = 20_000L

/** Насколько вступление голоса может разойтись с началом фразы, чтобы считаться совпадением. */
private const val NEAR_MS = 300L

/** Сдвиг текста по услышанному вокалу. */
interface VocalShift {
    fun shift(lines: List<Pair<Long, String>>): Long
}

/**
 * Подгонка текста под вокал ролика. Сдвиг не берётся по одному вступлению (это мог быть удар или
 * выкрик): он должен объяснять начала не меньше четырёх фраз и заметно лучше любого другого.
 * Если уверенности нет, текст остаётся как есть.
 */
class VocalAligner : VocalShift {
    private val onsets = java.util.TreeSet<Long>()
    private var from = Long.MAX_VALUE
    private var to = -1L
    private var last = -1L
    private var quietSince = -1L
    private var rise = -1L

    /** [level] — огибающая голоса 0..1, [position] — время песни. */
    fun listen(level: Float, position: Long) {
        // перемотка: незаконченное вступление бросаем, но уже услышанные не забываем
        if (last < 0 || position < last || position - last > 1000) {
            quietSince = -1L
            rise = -1L
        }
        last = position
        from = minOf(from, position)
        to = maxOf(to, position)
        if (rise >= 0) {
            // голос должен продержаться: одиночный удар затухает раньше
            if (level < 0.25f) rise = -1L
            else if (position - rise >= 300) {
                // повторное прослушивание не должно добавлять то же вступление второй раз
                if (distance(rise) > 500) onsets.add(rise)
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

    /** Ближайшее вступление минус [time]; null — вступлений нет. */
    private fun gap(time: Long): Long? =
        listOfNotNull(onsets.floor(time), onsets.ceiling(time)).map { it - time }.minByOrNull { abs(it) }

    private fun distance(time: Long) = gap(time)?.let { abs(it) } ?: Long.MAX_VALUE

    /** Сдвиг в мс: «+» — вокал позже текста. [lines] — время и текст строк. */
    override fun shift(lines: List<Pair<Long, String>>): Long {
        fun sung(text: String) = text != "♪"
        // только начала фраз: первая строка, после паузы в тексте или после долгой предыдущей строки
        val starts = lines.filterIndexed { i, l ->
            sung(l.second) && (i == 0 || !sung(lines[i - 1].second) || l.first - lines[i - 1].first >= 3500)
        }.map { it.first }
        if (starts.size < 4 || onsets.size < 4) return 0
        val offsets = (-EARLY_MS..LATE_MS step 100).toList()
        val hits = offsets.map { offset -> starts.count { distance(it + offset) <= NEAR_MS } }
        val best = hits.maxOrNull() ?: return 0
        // из равных берём самый близкий к нулю
        val offset = offsets.filterIndexed { i, _ -> hits[i] == best }.minByOrNull { abs(it) } ?: return 0
        val heard = starts.count { it + offset in from..to }
        if (best < 4 || best * 2 < heard) return 0
        // ровный ритм даёт несколько одинаково хороших сдвигов — тогда не угадываем
        val rival = offsets.indices.filter { abs(offsets[it] - offset) > 1000 }.maxOfOrNull { hits[it] } ?: 0
        if (best - rival < 2) return 0
        val gaps = starts.mapNotNull { gap(it + offset) }.filter { abs(it) <= NEAR_MS }.sorted()
        val result = offset + gaps[gaps.size / 2]
        return if (abs(result) > 300) result else 0
    }
}
