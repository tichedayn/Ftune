package dev.ftune.player

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL

/** Ручной сдвиг текста и вставки клипа (начало и конец по времени клипа), всё в миллисекундах. */
data class ClipSync(val offset: Long = 0, val cuts: List<Pair<Long, Long>> = emptyList())

/** Время клипа → время песни: вставки до этого момента вычитаются. */
fun songTime(clip: Long, cuts: List<Pair<Long, Long>>): Long =
    clip - cuts.sumOf { (from, to) -> (clip - from).coerceIn(0L, to - from) }

/** Время песни → время клипа (для перемотки по нажатию на строку). */
fun clipTime(song: Long, cuts: List<Pair<Long, Long>>): Long =
    cuts.fold(song) { time, (from, to) -> if (time >= from) time + to - from else time }

/** Немузыкальные части клипа из базы SponsorBlock. Пусто — разметки нет или сервис недоступен. */
fun skipSegments(videoId: String): List<Pair<Long, Long>> = runCatching {
    val c = URL("https://sponsor.ajay.app/api/skipSegments?videoID=$videoId&category=music_offtopic").openConnection()
    c.connectTimeout = 8000
    c.readTimeout = 8000
    val list = JSONArray(c.getInputStream().bufferedReader().use { it.readText() })
    val raw = (0 until list.length()).map {
        val s = list.getJSONObject(it).getJSONArray("segment")
        (s.getDouble(0) * 1000).toLong() to (s.getDouble(1) * 1000).toLong()
    }.sortedBy { it.first }
    // пересекающиеся отрезки объединяем
    raw.fold(emptyList<Pair<Long, Long>>()) { done, next ->
        val last = done.lastOrNull()
        if (last != null && next.first <= last.second) done.dropLast(1) + (last.first to maxOf(last.second, next.second))
        else done + next
    }
}.getOrDefault(emptyList())

fun loadClipSync(file: File): ClipSync = runCatching {
    val o = JSONObject(file.readText())
    val a = o.getJSONArray("cuts")
    ClipSync(o.getLong("offset"), (0 until a.length()).map { a.getJSONArray(it).getLong(0) to a.getJSONArray(it).getLong(1) })
}.getOrDefault(ClipSync())

fun saveClipSync(file: File, sync: ClipSync) {
    runCatching {
        val cuts = JSONArray()
        sync.cuts.forEach { cuts.put(JSONArray().put(it.first).put(it.second)) }
        file.parentFile?.mkdirs()
        file.writeText(JSONObject().put("offset", sync.offset).put("cuts", cuts).toString())
    }
}
