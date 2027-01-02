@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.ftune.player

import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.Icons
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/** Строка текста; time < 0 — без тайминга. words: время слова и позиция его начала в строке. */
private data class LyricLine(val time: Long, val text: String, val words: List<Pair<Long, Int>> = emptyList())

private val noise = Regex("""[(\[][^)\]]*(official|video|audio|lyric|клип|премьера|текст)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

private fun norm(s: String) = s.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }

private fun get(url: String): String {
    val c = URL(url).openConnection()
    c.connectTimeout = 8000
    c.readTimeout = 8000
    c.setRequestProperty("User-Agent", "FTune/1.0.16")
    return c.getInputStream().bufferedReader().use { it.readText() }
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

private val stamp = Regex("""\[(\d+):(\d+(?:\.\d+)?)\]""")

private val wordStamp = Regex("""<(\d+):(\d+(?:\.\d+)?)>""")

private fun millis(m: MatchResult) = m.groupValues[1].toLong() * 60000 + (m.groupValues[2].toDouble() * 1000).toLong()

private fun parse(synced: String): List<LyricLine> = synced.lines().flatMap { row ->
    val body = row.replace(stamp, "").trim()
    val text = StringBuilder()
    val words = mutableListOf<Pair<Long, Int>>()
    var from = 0
    for (m in wordStamp.findAll(body)) {
        text.append(body, from, m.range.first)
        words.add(millis(m) to text.length)
        from = m.range.last + 1
    }
    text.append(body.substring(from))
    val clear = text.toString().ifBlank { "♪" }
    stamp.findAll(row).map { LyricLine(millis(it), clear, words) }.toList()
}.sortedBy { it.time }

private fun ownHit(text: String): LyricsHit? {
    val offset = lrcOffset(text)
    val timed = parse(text.removePrefix("\uFEFF")).map { l ->
        LyricLine((l.time - offset).coerceAtLeast(0), l.text, l.words.map { (it.first - offset).coerceAtLeast(0) to it.second })
    }
    val lines = timed.ifEmpty { lrcPlainLines(text).map { LyricLine(-1, it) } }
    return if (lines.isEmpty()) null else LyricsHit(lines, 0, source = "LRC")
}

/** [time] переводит время строки во время файла — с учётом сдвига и вставок клипа. */
private fun toLrc(hit: LyricsHit, time: (Long) -> Long): String = hit.lines.joinToString("\n") { line ->
    val text = if (line.text == "♪") "" else line.text
    if (!hit.timed) text
    else {
        val body = StringBuilder(text)
        // с конца, чтобы позиции предыдущих слов не смещались
        line.words.asReversed().forEach { (at, index) ->
            if (index <= body.length) body.insert(index, "<" + lrcTime(time(at)) + ">")
        }
        "[" + lrcTime(time(line.time)) + "]" + body
    }
}

/** Свои тексты лежат отдельно от кеша: его очистка и повторный поиск их не трогают. */
internal fun ownFile(cache: File) = File(File(cache.parentFile?.parentFile, "lyrics_user"), cache.nameWithoutExtension + ".lrc")

/** За сколько до начала пения идёт отсчёт. */
private const val COUNT_MS = 2000L

/** Ширина мягкого края пословной заливки, в символах. */
private const val SOFT = 4f

private class LyricsHit(
    val lines: List<LyricLine>, val diff: Long, val song: String = "", val author: String = "",
    val source: String = "", val title: String = "", val artist: String = "",
    val album: String = "",
    /** Сервис не вернул свои название и автора — это копия запроса, доверять ей нельзя. */
    val echo: Boolean = false
) {
    var score = 0
    /** Найден только по названию или только по исполнителю. */
    var guess = ""
    /** 3 — по словам, 2 — по строкам, 1 — только текст. */
    val level get() = if (timed && byWords) 3 else if (timed) 2 else 1
    val timed get() = lines.firstOrNull()?.let { it.time >= 0 } == true
    val byWords get() = lines.any { it.words.isNotEmpty() }
}

private fun ttml(xml: String): List<LyricLine> = Regex("""<p\b[^>]*?\bbegin="([^"]+)"[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
    .findAll(xml).map { m ->
        val seconds = m.groupValues[1].split(":").fold(0.0) { sum, p -> sum * 60 + p.removeSuffix("s").toDouble() }
        val words = m.groupValues[2].replace(Regex("<[^>]+>"), "").replace("&apos;", "'").replace("&#39;", "'")
            .replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        LyricLine((seconds * 1000).toLong(), words.trim().ifEmpty { "♪" })
    }.toList()

private fun lyprio(name: String, who: String, length: Long, id: String): List<LyricsHit> =
    lyprioSearch(name, who, length / 1000, id).mapNotNull { found ->
        val lines = when (found.format) {
            "ttml" -> ttmlWords(found.lyrics)
            "lrc" -> parse(found.lyrics)
            "plain" -> plainLines(found.lyrics)
            else -> return@mapNotNull null
        }
        // своих названия и автора сервис не возвращает, поэтому echo
        LyricsHit(lines, 1000, source = "Lyprio", title = name, artist = who, echo = true)
    }

private fun unison(name: String, who: String, length: Long): List<LyricsHit> {
    val url = "https://unison.betterlyrics.org/lyrics?song=" + enc(name) + "&artist=" + enc(who) + "&duration=" + length / 1000
    val answer = JSONObject(get(url))
    if (!answer.optBoolean("success")) return emptyList()
    val d = answer.getJSONObject("data")
    if (!similar(d.optString("song"), name) || !sameArtist(d.optString("artist"), who)) return emptyList()
    val body = text(d, "lyrics")
    val lines = when (d.optString("format")) {
        "ttml" -> ttml(body)
        "lrc" -> parse(body)
        else -> plainLines(body)
    }
    val by = d.optJSONObject("submitter")
    // автор и ссылка на Unison обязательны по правилам сервиса
    return listOf(LyricsHit(lines, 1000, d.optString("videoId"), by?.optString("displayName").orEmpty(), "Unison", d.optString("song"), d.optString("artist")))
}

private val credit = Regex("""^\s*(作词|作曲|编曲|制作|lyrics by|composed by)""", RegexOption.IGNORE_CASE)
private val feat = Regex("""[(\[]?\s*\b(feat|ft)\b\.?.*$""", RegexOption.IGNORE_CASE)

private fun clean(s: String) = norm(s.replace(noise, "").replace(feat, ""))

private val latin = "абвгдежзийклмнопрстуфхцчшщъыьэюя".toList().zip(
    "a,b,v,g,d,e,zh,z,i,y,k,l,m,n,o,p,r,s,t,u,f,h,ts,ch,sh,sch,,y,,e,yu,ya".split(",")).toMap()

private fun translit(s: String) = s.replace('ё', 'е').map { latin[it] ?: it.toString() }.joinToString("")

/** Доля совпадающих символов (расстояние Левенштейна). */
private fun ratio(a: String, b: String): Double {
    var row = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val next = IntArray(b.length + 1)
        next[0] = i
        for (j in 1..b.length) next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        row = next
    }
    return 1.0 - row[b.length].toDouble() / maxOf(a.length, b.length, 1)
}

/** Похожие названия: опечатки, транслит, другой порядок слов. */
private fun similar(found: String, wanted: String): Boolean {
    val a = translit(clean(found))
    val b = translit(clean(wanted))
    if (a.isEmpty() || b.isEmpty()) return false
    if (ratio(a, b) >= 0.8) return true
    fun words(s: String) = translit(s.lowercase().replace(noise, "").replace(feat, ""))
        .split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.sorted().joinToString("")
    return ratio(words(found), words(wanted)) >= 0.85
}

private val artistSplit = Regex("""\s*(?:[,&;/+]|\s(?:x|х|and|и|vs\.?|feat\.?|ft\.?)\s)\s*""", RegexOption.IGNORE_CASE)

/** Имена исполнителей по отдельности, без служебных приписок каналов. */
private fun artistNames(s: String) = s.replace(Regex("[()\\[\\]]"), ",").split(artistSplit).map {
    translit(norm(it)).removeSuffix("topic").removeSuffix("vevo").removeSuffix("official").removePrefix("the")
}.filter { it.isNotEmpty() }

/** Совпасть должно имя целиком: вхождение куска («Макс» в «Макс Корж») — это другой автор. */
private fun sameArtist(found: String, wanted: String): Boolean {
    val want = artistNames(wanted)
    if (want.isEmpty()) return true // исполнитель неизвестен — ищем по названию и длительности
    val have = artistNames(found)
    return have.any { f -> want.any { w -> f == w || (minOf(f.length, w.length) >= 5 && ratio(f, w) >= 0.8) } }
}

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

private fun text(o: JSONObject, key: String) = if (o.isNull(key)) "" else o.optString(key)

private fun plainLines(s: String) = if (s.isBlank()) emptyList() else s.trim().lines().map { LyricLine(-1, it.trim()) }

private fun lrclib(name: String, who: String, length: Long, album: String): List<LyricsHit> {
    val base = "https://lrclib.net/api/search?"
    // точный запрос по названию, исполнителю и длительности; остальные ссылки — запасные поиски
    val exact = "https://lrclib.net/api/get?track_name=" + enc(name) + "&artist_name=" + enc(who) + "&duration=" + length / 1000
    val searches = listOf(base + "track_name=" + enc(name) + "&artist_name=" + enc(who), base + "q=" + enc("$who $name".trim()), base + "track_name=" + enc(name))
    val exacts = listOfNotNull(if (album.isEmpty()) null else exact + "&album_name=" + enc(album), exact)
    val answers = exacts.map { url -> runCatching { listOf(JSONObject(get(url))) }.recoverCatching { if (it is java.io.FileNotFoundException) emptyList() else throw it } } +
        searches.map { url -> runCatching { JSONArray(get(url)).objects() } }
    // одна упавшая ссылка не должна лишать остальные результатов
    if (answers.all { it.isFailure }) throw answers.first().exceptionOrNull()!!
    return answers.flatMap { it.getOrDefault(emptyList()) }
        .filter { similar(text(it, "trackName"), name) && sameArtist(text(it, "artistName"), who) }
        .flatMap { o ->
            val diff = abs((o.optDouble("duration", 0.0) * 1000).toLong() - length)
            listOf(parse(text(o, "syncedLyrics")), plainLines(text(o, "plainLyrics")))
                .map { LyricsHit(it, diff, source = "LRCLIB", title = text(o, "trackName"), artist = text(o, "artistName"), album = text(o, "albumName")) }
        }
}

/** Только по названию: исполнитель может быть записан совсем иначе. */
private fun byTitle(name: String, length: Long, album: String): List<LyricsHit> =
    if (clean(name).isEmpty()) emptyList() else lrclib(name, "", length, album)

/** Только по исполнителю: название не проверить, поэтому длительность должна почти совпадать. */
private fun byArtist(who: String, length: Long): List<LyricsHit> {
    if (artistNames(who).isEmpty()) return emptyList()
    return JSONArray(get("https://lrclib.net/api/search?q=" + enc(who))).objects()
        .filter { sameArtist(text(it, "artistName"), who) }
        .flatMap { o ->
            val diff = abs((o.optDouble("duration", 0.0) * 1000).toLong() - length)
            if (diff > 2000) emptyList()
            else listOf(parse(text(o, "syncedLyrics")), plainLines(text(o, "plainLyrics")))
                .map { LyricsHit(it, diff, source = "LRCLIB", title = text(o, "trackName"), artist = text(o, "artistName"), album = text(o, "albumName")) }
        }
}

private fun netease(name: String, who: String, length: Long, loose: Boolean): List<LyricsHit> {
    val api = "https://music.163.com/api/"
    val songs = JSONObject(get(api + "search/get?type=1&limit=15&s=" + enc("$who $name")))
        .optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
    return songs.objects().filter { o ->
        similar(o.optString("name"), name) &&
            o.optJSONArray("artists")?.objects().orEmpty().any { sameArtist(it.optString("name"), who) } &&
            abs(o.optLong("duration") - length) <= tolerance(loose)
    }.take(3).map { o ->
        val lrc = JSONObject(get(api + "song/lyric?lv=1&id=" + o.getLong("id"))).optJSONObject("lrc")?.optString("lyric").orEmpty()
        LyricsHit(parse(lrc).filterNot { credit.containsMatchIn(it.text) }, abs(o.optLong("duration") - length), source = "NetEase", album = o.optJSONObject("album")?.optString("name").orEmpty(),
            title = o.optString("name"), artist = o.getJSONArray("artists").objects().joinToString { it.optString("name") })
    }
}

/** Допуск по длительности: обычный и расширенный (второй круг, когда точных совпадений нет). */
private fun tolerance(loose: Boolean) = if (loose) 9000L else 3000L

private fun lyricsOvh(name: String, who: String): List<LyricsHit> {
    fun path(s: String) = enc(s).replace("+", "%20")
    val o = JSONObject(get("https://api.lyrics.ovh/v1/" + path(who) + "/" + path(name)))
    return listOf(LyricsHit(plainLines(text(o, "lyrics")), 0, source = "lyrics.ovh", title = name, artist = who, echo = true))
}

private fun karalyr(name: String, who: String, length: Long): List<LyricsHit> {
    val o = try {
        JSONObject(get("https://www.karalyr.com/api/get?artist_name=" + enc(who) + "&track_name=" + enc(name) + "&duration=" + length / 1000))
    } catch (e: java.io.FileNotFoundException) {
        return emptyList() // 404: этого трека у них нет
    }
    val diff = abs((o.optDouble("duration", length / 1000.0) * 1000).toLong() - length)
    return listOf(LyricsHit(parse(text(o, "syncedLyrics")), diff, source = "Karalyr", title = text(o, "trackName"), artist = text(o, "artistName")))
}

private val span = Regex("""<span\b[^>]*?\bbegin="([\d:.]+)s?"[^>]*>([^<]*)</span>(\s*)""")

private fun seconds(s: String) = s.split(":").fold(0.0) { sum, p -> sum * 60 + p.removeSuffix("s").toDouble() }

private fun unescape(s: String) = s.replace("&apos;", "'").replace("&#39;", "'").replace("&quot;", "\"")
    .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

/** TTML: строки из <p>, пословное время из <span>. */
private fun ttmlWords(xml: String): List<LyricLine> = Regex("""<p\b[^>]*?\bbegin="([^"]+)"[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
    .findAll(xml).map { p ->
        val text = StringBuilder()
        val words = mutableListOf<Pair<Long, Int>>()
        for (w in span.findAll(p.groupValues[2])) {
            words.add((seconds(w.groupValues[1]) * 1000).toLong() to text.length)
            text.append(unescape(w.groupValues[2]))
            if (w.groupValues[3].isNotEmpty()) text.append(' ')
        }
        if (words.isEmpty()) text.append(unescape(p.groupValues[2].replace(Regex("<[^>]+>"), "")))
        LyricLine((seconds(p.groupValues[1]) * 1000).toLong(), text.toString().trim().ifEmpty { "♪" }, words)
    }.toList()

private fun betterLyrics(name: String, who: String, length: Long, album: String, id: String): List<LyricsHit> {
    val extra = (if (album.isEmpty()) "" else "&al=" + enc(album)) + (if (id.isEmpty()) "" else "&videoId=" + enc(id))
    val body = try {
        get("https://lyrics-api.boidu.dev/getLyrics?a=" + enc(who) + "&s=" + enc(name) + "&d=" + length / 1000 + extra)
    } catch (e: java.io.IOException) {
        return emptyList() // без ключа отдаёт только уже сохранённые у них треки
    }
    return listOf(LyricsHit(ttmlWords(text(JSONObject(body), "ttml")), 1000, source = "Better Lyrics", title = name, artist = who, echo = true))
}

private fun kugou(name: String, who: String): List<LyricsHit> {
    val body = try {
        get("https://lyrics-api.boidu.dev/kugou/getLyrics?a=" + enc(who) + "&s=" + enc(name))
    } catch (e: java.io.IOException) {
        return emptyList()
    }
    return listOf(LyricsHit(parse(text(JSONObject(body), "lyrics")).filterNot { credit.containsMatchIn(it.text) }, 1500, source = "Kugou", title = name, artist = who, echo = true))
}

/** BiniLyrics: тексты с lrc.red в TTML. */
private fun lrcRed(name: String, who: String, length: Long, loose: Boolean): List<LyricsHit> {
    val results = JSONObject(get("https://lyrics-api.binimum.org/?track=" + enc(name) + "&artist=" + enc(who)))
        .optJSONArray("results")?.objects().orEmpty()
    val o = results.firstOrNull {
        similar(it.optString("track_name"), name) && sameArtist(it.optString("artist_name"), who) &&
            abs((it.optDouble("duration", 0.0) * 1000).toLong() - length) <= tolerance(loose)
    } ?: return emptyList()
    val link = o.optString("lyricsUrl")
    if (!link.startsWith("https://lrc.red/")) return emptyList()
    return listOf(LyricsHit(ttmlWords(get(link)), abs((o.optDouble("duration", 0.0) * 1000).toLong() - length),
        source = "lrc.red", title = o.optString("track_name"), artist = o.optString("artist_name")))
}

private var mxmToken = ""

private fun mxm(action: String, query: String): JSONObject? {
    val c = URL("https://apic-desktop.musixmatch.com/ws/1.1/$action?app_id=web-desktop-app-v1.0&t=" + System.currentTimeMillis() +
        (if (mxmToken.isEmpty()) "" else "&usertoken=$mxmToken") + query).openConnection()
    c.connectTimeout = 8000
    c.readTimeout = 8000
    c.setRequestProperty("Cookie", "x-mxm-token-guid=")
    val message = JSONObject(c.getInputStream().bufferedReader().use { it.readText() }).getJSONObject("message")
    // при ошибке body приходит пустым массивом
    val body = message.optJSONObject("body")
    if (body == null) mxmToken = ""
    return body
}

private fun musixmatch(name: String, who: String, length: Long, loose: Boolean): List<LyricsHit> {
    if (mxmToken.isEmpty()) mxmToken = mxm("token.get", "&user_language=en")?.optString("user_token").orEmpty()
    if (mxmToken.isEmpty()) return emptyList()
    val found = mxm("track.search", "&page_size=5&page=1&q_track=" + enc(name) + "&q_artist=" + enc(who))
        ?.optJSONArray("track_list")?.objects().orEmpty().map { it.getJSONObject("track") }
    val track = found.firstOrNull {
        similar(it.optString("track_name"), name) && sameArtist(it.optString("artist_name"), who) &&
            abs(it.optLong("track_length") * 1000 - length) <= tolerance(loose)
    } ?: return emptyList()
    val id = "&track_id=" + track.getLong("track_id")
    fun hit(lines: List<LyricLine>) = LyricsHit(lines, abs(track.optLong("track_length") * 1000 - length),
        source = "Musixmatch", title = track.optString("track_name"), artist = track.optString("artist_name"), album = track.optString("album_name"))
    val rich = mxm("track.richsync.get", id)?.optJSONObject("richsync")?.optString("richsync_body").orEmpty()
    if (rich.isNotEmpty()) {
        val rows = JSONArray(rich).objects().map { row ->
            val start = row.optDouble("ts", 0.0)
            val text = StringBuilder()
            val words = mutableListOf<Pair<Long, Int>>()
            row.getJSONArray("l").objects().forEach {
                val part = it.optString("c")
                if (part.isNotBlank()) words.add(((start + it.optDouble("o", 0.0)) * 1000).toLong() to text.length)
                text.append(part)
            }
            LyricLine((start * 1000).toLong(), text.toString(), words)
        }
        return listOf(hit(rows))
    }
    return listOf(hit(parse(mxm("track.subtitle.get", "&subtitle_format=lrc$id")?.optJSONObject("subtitle")?.optString("subtitle_body").orEmpty())))
}

/** Одинаковые строки двух вариантов расходятся по времени не больше чем на 0,6 с. */
private fun agrees(a: LyricsHit, b: LyricsHit): Boolean {
    val times = b.lines.groupBy { norm(it.text) }
    val gaps = a.lines.filter { norm(it.text).length > 3 }
        .mapNotNull { line -> times[norm(line.text)]?.minOf { abs(it.time - line.time) } }.sorted()
    return gaps.size >= 4 && gaps[gaps.size / 2] <= 600
}

/** Сколько ДРУГИХ сервисов подтверждают тайминг: копии внутри одного сервиса не считаются. */
private fun support(a: LyricsHit, all: List<LyricsHit>) =
    all.filter { it.timed && a.timed && it.source != a.source && agrees(a, it) }.map { it.source }.distinct().size

private fun score(h: LyricsHit, meta: TrackMeta): Int {
    if (meta.videoId.isNotEmpty() && h.song == meta.videoId) return 100 // та же запись
    val want = translit(clean(meta.title))
    return lyricsScore(
        if (h.echo || h.title.isEmpty()) null else ratio(translit(clean(h.title)), want),
        if (h.echo || h.artist.isEmpty() || meta.artist.isEmpty()) null else sameArtist(h.artist, meta.artist),
        if (h.echo) null else h.diff,
        if (h.album.isEmpty() || meta.album.isEmpty()) null else similar(h.album, meta.album),
        !h.echo && versionClash(meta, h.title)
    )
}


private val PRIORITY = listOf("Unison", "Lyprio", "LRCLIB", "Karalyr", "Better Lyrics", "Musixmatch", "lrc.red", "Kugou", "NetEase", "lyrics.ovh")

private fun rank(all: List<LyricsHit>, length: Long, loose: Boolean, meta: TrackMeta, preferWordSynced: Boolean): List<LyricsHit> {
    // в расширенном круге последняя строка может быть раньше и позже: версии ролика бывают с вступлением и концовкой
    val from = if (loose) length * 3 / 10 else length / 2
    val to = length + if (loose) 12000 else 3000
    val fit = all.filter { it.lines.size > 3 && (!it.timed || (it.diff <= tolerance(loose) && it.lines.last().time in from..to)) }
    fun size(f: LyricsHit) = f.lines.sumOf { norm(it.text).length }
    fit.forEach { it.score = score(it, meta) }
    // длинный обычный текст от другой песни не должен отсеивать синхронные
    val full = fit.filter { !it.timed && it.score >= GOOD_MATCH }.maxOfOrNull(::size) ?: 0
    // копия запроса не называет свой трек: если её тайминг совпал с проверенным вариантом, это та же запись
    fit.filter { it.echo && it.timed }.forEach { h ->
        fit.filter { !it.echo && it.timed && it.source != h.source && agrees(h, it) }
            .maxOfOrNull { it.score }?.let { h.score = maxOf(h.score, it - 3) }
    }
    val agreed = fit.associateWith { if (it.score >= 60) support(it, fit) else 0 }
    // группы: подходящий синхронный (по словам и по строкам вместе), уверенный обычный, всё остальное
    fun tier(h: LyricsHit) = when {
        h.timed && h.score >= 50 && (h.echo || h.diff <= 5000) -> 0
        h.score >= GOOD_MATCH -> 1
        else -> 2
    }
    // процент говорит, та ли это песня, но не точен ли тайминг: сначала варианты, чьё время подтверждают
    // другие сервисы, затем процент, затем тип синхронизации
    return fit.sortedWith(
        compareBy<LyricsHit> { if (it.timed && size(it) < full * 0.5) 1 else 0 }
            .thenBy { tier(it) }
            .thenByDescending { agreed[it] }
            .thenByDescending { it.score }
            .thenByDescending { if (preferWordSynced) it.level else 0 }
            .thenBy { it.diff }
            .thenBy { PRIORITY.indexOf(it.source) }
            .thenByDescending { it.lines.size }
    ).distinctBy { it.source to it.lines.map { l -> l.time to l.text } }.take(12)
}

/** Результат по треку: варианты (первый — выбранный), теги и признак проверки. */
private class LyricsSet(val hits: List<LyricsHit>, val artist: String, val title: String, val verified: Boolean)

/** Своя база: кеш на диске, заполняется при первом открытии текста. */
private fun save(file: File, f: LyricsSet) = runCatching {
    val hits = JSONArray()
    f.hits.forEach { h ->
        val lines = JSONArray()
        h.lines.forEach { l ->
            lines.put(JSONArray().put(l.time).put(l.text).put(l.words.joinToString(";") { "${it.first},${it.second}" }))
        }
        hits.put(JSONObject().put("lines", lines).put("diff", h.diff).put("song", h.song).put("author", h.author)
            .put("source", h.source).put("title", h.title).put("artist", h.artist)
            .put("album", h.album).put("score", h.score).put("guess", h.guess))
    }
    file.parentFile?.mkdirs()
    file.writeText(JSONObject().put("artist", f.artist).put("title", f.title).put("verified", f.verified).put("v", 5).put("hits", hits).toString())
}

private fun load(file: File): LyricsSet? = runCatching {
    val o = JSONObject(file.readText())
    require(o.optInt("v") == 5) // старый кеш выбран по прежним правилам — ищем заново
    val hits = o.getJSONArray("hits").objects().map { h ->
        val rows = h.getJSONArray("lines")
        val lines = (0 until rows.length()).map { i ->
            val r = rows.getJSONArray(i)
            val words = r.getString(2).split(";").filter { it.isNotEmpty() }.map { it.substringBefore(',').toLong() to it.substringAfter(',').toInt() }
            LyricLine(r.getLong(0), r.getString(1), words)
        }
        LyricsHit(lines, h.getLong("diff"), h.optString("song"), h.optString("author"), h.optString("source"), h.optString("title"), h.optString("artist"), h.optString("album"))
            .also { it.score = h.optInt("score"); it.guess = h.optString("guess") }
    }
    LyricsSet(hits, o.getString("artist"), o.getString("title"), o.getBoolean("verified"))
}.getOrNull()

/** Теги из названия ролика: «Артист - Название (official video)». */
private fun tags(title: String, artist: String): Pair<String, String> {
    // если исполнитель известен, «X - Y» делится только когда одна из частей совпадает с ним
    val p = cleanTrackName(title, artist, knownArtist = cleanArtistName(artist))
    return p.artist to p.title
}

/** Аудиоверсия песни в YouTube Music: у неё верные имена и длительность без вставок из клипа. */
private fun findSong(who: String, name: String, length: Long): Found? = runCatching {
    searchMusicDirect("$who $name".trim()).items.firstOrNull {
        it.durationSec > 0 && it.durationSec * 1000 <= length + 3000 &&
            similar(it.title, name) && sameArtist(it.artist, who)
    }
}.getOrNull()

/** null — ни один сервис не ответил. */
/** Unison по ID видео: это та же самая запись, названия сравнивать не нужно. */
private fun unisonById(id: String): List<LyricsHit> {
    if (id.isEmpty()) return emptyList()
    val d = try {
        JSONObject(get("https://unison.betterlyrics.org/lyrics?v=$id")).optJSONObject("data")
    } catch (e: java.io.IOException) {
        null
    } ?: return emptyList()
    val body = text(d, "lyrics")
    val lines = when (d.optString("format")) {
        "ttml" -> ttmlWords(body)
        "lrc" -> parse(body)
        else -> plainLines(body)
    }
    val by = d.optJSONObject("submitter")?.optString("displayName").orEmpty()
    return listOf(LyricsHit(lines, 0, id, by, "Unison", d.optString("song"), d.optString("artist")))
}

/** Пусто или только неточные совпадения — стоит попробовать другой запрос. */
private fun weak(set: LyricsSet?) = set?.hits.orEmpty().all { it.guess.isNotEmpty() }

private fun resultOf(hits: List<LyricsHit>, who: String, name: String, sure: Boolean): LyricsSet {
    val best = hits.firstOrNull()?.takeIf { it.guess.isEmpty() }
    return LyricsSet(hits, best?.artist?.ifBlank { null } ?: who, best?.title?.ifBlank { null } ?: name,
        sure && best != null && (best.score >= 90 || support(best, hits) > 0))
}

/** Последовательно опрашивает сервисы в заданном порядке. false — ни один не ответил. */
private suspend fun searchOnce(
    who: String, name: String, length: Long, id: String, loose: Boolean, album: String,
    onHits: suspend (List<LyricsHit>) -> Unit
): Boolean = coroutineScope {
    if (clean(name).isEmpty() || length <= 0) return@coroutineScope true
    val sources = listOf<() -> List<LyricsHit>>(
        { unisonById(id) },
        // основные
        { lyprio(name, who, length, id) },
        { lrclib(name, who, length, album) },
        { karalyr(name, who, length) },
        // резервные
        { betterLyrics(name, who, length, album, id) },
        { musixmatch(name, who, length, loose) },
        { lrcRed(name, who, length, loose) },
        { kugou(name, who) },
        { netease(name, who, length, loose) },
        { unison(name, who, length) },
        { lyricsOvh(name, who) }
    )
    // четыре основных опрашиваются одновременно, резервные — по очереди. Ошибка сети не равна отсутствию текста.
    var answered = false
    val turn = Mutex()
    suspend fun ask(source: () -> List<LyricsHit>) {
        val response = withContext(Dispatchers.IO) { runCatching { source() } }
        response.onSuccess { hits ->
            answered = true
            if (hits.isNotEmpty()) turn.withLock { onHits(hits) }
        }.onFailure { error ->
            AppLog.error("Lyrics.provider", error)
        }
    }
    sources.take(4).map { launch { ask(it) } }.joinAll()
    for (source in sources.drop(4)) ask(source)
    answered
}

/**
 * Ищет по нескольким вариантам запроса, пока не найдётся верный синхронный текст; находки копятся.
 * Если синхронного нет — второй круг с допуском до 9 секунд. [onBetter] получает промежуточный лучший вариант.
 * null — ни один сервис не ответил.
 */
private suspend fun search(meta: TrackMeta, length: Long, preferWordSynced: Boolean, onBetter: (LyricsSet) -> Unit): LyricsSet? {
    val who = meta.artist
    val name = meta.title
    // сервисы по-разному относятся к «ё»: пробуем запрос как есть и сразу следом с «е»
    fun plainE(s: String) = s.replace('ё', 'е').replace('Ё', 'Е')
    val variants = lyricsQueryVariants(who, name)
        .flatMap { listOf(it, plainE(it.first) to plainE(it.second)) }
        .distinct()
    val pool = mutableListOf<LyricsHit>()
    var best = emptyList<LyricsHit>()
    var answered = false
    var sure = true
    fun synced() = best.firstOrNull()?.let { it.level >= (if (preferWordSynced) 3 else 2) && it.score >= GOOD_MATCH } == true
    suspend fun round(w: String, n: String, id: String, loose: Boolean) {
        val ok = searchOnce(w, n, length, id, loose, meta.album) { hits ->
            pool.addAll(hits)
            best = withContext(Dispatchers.Default) { rank(pool.toList(), length, loose, meta, preferWordSynced) }
            if (best.isNotEmpty()) onBetter(resultOf(best, who, name, false))
        }
        answered = answered || ok
    }
    for ((i, v) in variants.take(6).withIndex()) {
        round(v.first, v.second, if (i == 0) meta.videoId else "", false)
        if (synced()) break
    }
    if (best.none { it.timed }) {
        sure = best.isNotEmpty()
        for ((w, n) in variants.take(2)) {
            round(w, n, "", true)
            if (synced()) break
        }
    }
    // крайний случай: по всем параметрам пусто — только по названию, затем только по исполнителю
    if (best.isEmpty() && length > 0) {
        for ((mode, find) in listOf("title" to { byTitle(name, length, meta.album) }, "artist" to { byArtist(who, length) })) {
            val hits = withContext(Dispatchers.IO) {
                runCatching { find() }.onFailure { AppLog.error("Lyrics.fallback", it) }
            }.onSuccess { answered = true }.getOrDefault(emptyList())
            hits.forEach { it.guess = mode }
            best = withContext(Dispatchers.Default) { rank(hits, length, true, meta, preferWordSynced) }
            if (best.isNotEmpty()) {
                sure = false
                break
            }
        }
    }
    return if (answered) resultOf(best, who, name, sure) else null
}

/** Переживает закрытие плеера: найденные тексты и идущие сейчас поиски. */
private object LyricsMemory {
    val found = java.util.concurrent.ConcurrentHashMap<String, LyricsSet>()
    val running = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<Unit>>()
    /** Промежуточные находки идущего поиска. */
    val latest = java.util.concurrent.ConcurrentHashMap<String, LyricsSet>()
    /** Треки, где вариант выбран вручную: фоновый поиск его не перезаписывает. */
    val chosen: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
}

/** Кеш очищен на диске — забываем и то, что держим в памяти. */
internal fun clearLyricsMemory() {
    LyricsMemory.found.clear()
    LyricsMemory.latest.clear()
    LyricsMemory.chosen.clear()
}

internal fun lyricsFile(dir: File, artist: String?, title: String?) = File(dir, "$artist|$title".hashCode().toString() + ".json")

/** Трек переименовали: сохранённый текст и сдвиг переезжают вместе с ним. */
internal fun moveLyrics(dir: File, artist: String, title: String, newArtist: String, newTitle: String) {
    val from = lyricsFile(dir, artist, title)
    val to = lyricsFile(dir, newArtist, newTitle)
    if (from == to) return
    val mine = ownFile(from)
    if (mine.exists()) {
        ownFile(to).delete()
        mine.renameTo(ownFile(to))
    }
    for ((old, new) in listOf(from to to, File(from.path + ".sync") to File(to.path + ".sync"))) {
        if (old.exists()) {
            new.delete()
            old.renameTo(new)
        }
    }
    LyricsMemory.found.remove(from.path)?.let { LyricsMemory.found[to.path] = it }
}

@Composable
internal fun LyricsPanel(
    title: String?,
    artist: String?,
    duration: () -> Long,
    position: () -> Long,
    onSeek: (Long) -> Unit,
    vocals: VocalShift,
    modifier: Modifier,
    track: File? = null,
    tools: Boolean = false,
    onTools: (Boolean) -> Unit = {},
    beat: () -> Float = { 0f },
    /** Без интерфейса: только найти и сохранить текст. */
    background: Boolean = false
) {
    var state by remember(title, artist) { mutableStateOf<LyricsSet?>(null) }
    var loading by remember(title, artist) { mutableStateOf(true) }
    var query by remember(title, artist) { mutableStateOf(tags(title.orEmpty(), artist.orEmpty())) }
    var reload by remember(title, artist) { mutableStateOf(0) }
    var now by remember { mutableStateOf(0L) }
    val preferWordSynced = lyricsPreferWordSynced()
    val autoSync = lyricsAutoSync()
    val youtubeVideo = videoId(track?.let(::sourceInfo)?.optString("url").orEmpty()).isNotEmpty()
    val dir = lyricsDir()
    val file = lyricsFile(dir, artist, title)
    // сдвиг, заданный вручную, и вставки клипа — отдельно для каждого трека
    val syncFile = File(file.path + ".sync")
    var manual by remember(title, artist) { mutableStateOf(0L) }
    var cuts by remember(title, artist) { mutableStateOf(emptyList<Pair<Long, Long>>()) }
    // загруженный пользователем .lrc важнее найденного
    var own by remember(title, artist) { mutableStateOf<LyricsHit?>(null) }
    var lrcFailed by remember(title, artist) { mutableStateOf(false) }
    LaunchedEffect(title, artist) {
        own = withContext(Dispatchers.IO) { runCatching { ownHit(ownFile(file).readText()) }.getOrNull() }
    }
    fun shownHit(): LyricsHit? = own ?: state?.hits?.firstOrNull()
    // свой файл записан по времени аудиофайла: вставки клипа к нему не применяются
    fun activeCuts(): List<Pair<Long, Long>> = if (own != null) emptyList() else cuts
    val lrcFiles = rememberLrcFiles { text ->
        val hit = ownHit(text)
        lrcFailed = hit == null
        if (hit != null) {
            ownFile(file).apply { parentFile?.mkdirs() }.writeText(text)
            own = hit
            manual = 0L
            saveClipSync(syncFile, ClipSync(0L, cuts))
        }
    }
    fun dropOwn() {
        ownFile(file).delete()
        own = null
        manual = 0L
        saveClipSync(syncFile, ClipSync(0L, cuts))
    }
    LaunchedEffect(title, artist, reload) {
        loading = true
        withContext(Dispatchers.IO) { loadClipSync(syncFile) }.let { manual = it.offset; cuts = it.cuts }
        // поиск этого трека уже идёт (плеер свернули и открыли снова) — ждём его, а не начинаем второй
        // пропущенные сразу треки не ищем
        if (background) delay(1500)
        if (reload > 0) LyricsMemory.chosen.remove(file.path)
        // поиск уже идёт: показываем его промежуточные находки и ждём конца
        var taken: LyricsSet? = null
        while (reload == 0 && LyricsMemory.running[file.path]?.isCompleted == false) {
            val set = LyricsMemory.latest[file.path]
            if (set != null && state === taken) {
                state = set
                taken = set
                loading = false
            }
            delay(200)
        }
        val saved = if (reload == 0) LyricsMemory.found[file.path] ?: withContext(Dispatchers.IO) { load(file) } else null
        if (saved != null) state = saved
        // NonCancellable: свернули плеер — поиск всё равно доходит до конца и сохраняется
        else withContext(kotlinx.coroutines.NonCancellable) {
            val done = kotlinx.coroutines.CompletableDeferred<Unit>()
            LyricsMemory.running[file.path] = done
            try {
            delay(700) // ждём, пока плеер узнает длительность нового трека
            var tries = 0
            while (duration() <= 0 && tries++ < 25) delay(200)
            val info = track?.let(::sourceInfo)
            val id = videoId(info?.optString("url").orEmpty())
            val uploader = info?.optString("uploader").orEmpty()
            val source = info?.optString("title").orEmpty()
            val topic = uploader.endsWith(" - Topic")
            val length = duration()
            var wanted = query
            // трек из «Песен» YouTube Music: канал и название уже точные (если трек не переименовали вручную)
            if (reload == 0 && topic && norm(source).contains(norm(title.orEmpty()))) wanted = cleanArtistName(uploader) to source
            var result: LyricsSet? = null
            var found = emptyList<Pair<Long, Long>>()
            var album = info?.optString("album").orEmpty()
            // промежуточный текст показываем сразу; итоговый выбор зависит от настройки приоритета синхронизации
            var shown = 0
            val picked = state.takeIf { reload == 0 }
            var last = picked
            fun preview(set: LyricsSet) {
                val level = if (preferWordSynced) set.hits.firstOrNull()?.level ?: 0 else if (set.hits.isNotEmpty()) 1 else 0
                // выбор пользователя из списка не перебиваем
                if (level > shown && state === last && file.path !in LyricsMemory.chosen) {
                    LyricsMemory.latest[file.path] = set
                    shown = level
                    last = set
                    state = set
                    loading = false
                    // верный синхронный текст сохраняем сразу, не дожидаясь опроса остальных сервисов
                    val best = set.hits.first()
                    if (best.timed && best.score >= GOOD_MATCH) {
                        LyricsMemory.found[file.path] = set
                        save(file, set)
                    }
                }
            }
            if (reload > 0) last = state
            suspend fun find(w: Pair<String, String>, len: Long, video: String) =
                search(TrackMeta(w.second, w.first, album, video, source), len, preferWordSynced, ::preview)
            // клип или обычное видео: ищем текст по аудиоверсии песни, а лишнее в клипе пропускаем
            // аудиоверсия в YouTube Music даёт альбом, точные имена и ID записи
            if (length > 0) {
                val song = withContext(Dispatchers.IO) { findSong(wanted.first, wanted.second, length) }
                if (song != null && album.isEmpty()) album = song.album
                if (song != null && !topic && id.isNotEmpty()) {
                    if (reload == 0) wanted = song.artist to song.title
                    val songLength = song.durationSec * 1000
                    if (abs(songLength - length) > 2000) {
                        found = withContext(Dispatchers.IO) { skipSegments(id) }
                        cuts = found
                        withContext(Dispatchers.IO) { saveClipSync(syncFile, ClipSync(manual, found)) }
                        result = find(wanted, songLength, videoId(song.url))
                        if (weak(result)) {
                            found = emptyList()
                            cuts = found
                            withContext(Dispatchers.IO) { saveClipSync(syncFile, ClipSync(manual, found)) }
                        }
                    }
                }
            }
            if (weak(result)) result = find(wanted, length, id)?.takeUnless { it.hits.isEmpty() } ?: result
            // ничего не нашлось — пробуем название и автора из источника скачивания
            if (info != null && weak(result)) {
                val original = tags(source, uploader)
                if (original != wanted) result = find(original, length, id)?.takeUnless { it.hits.isEmpty() } ?: result
            }
            cuts = found
            if (result != null && result.hits.isNotEmpty()) withContext(Dispatchers.IO) { saveClipSync(syncFile, ClipSync(manual, found)) }
            if (state === last) {
                state = result
                if (result != null && result.hits.isNotEmpty() && file.path !in LyricsMemory.chosen) withContext(Dispatchers.IO) { save(file, result) }
            }
            // «не найдено» тоже помним до перезапуска: повторить можно кнопкой поиска.
            // Без длительности поиска не было (трек уже сменился) — такой ответ не запоминаем
            result?.let { if (length > 0 && file.path !in LyricsMemory.chosen) LyricsMemory.found[file.path] = it }
            } finally {
                LyricsMemory.latest.remove(file.path)
                LyricsMemory.running.remove(file.path, done)
                done.complete(Unit)
            }
        }
        loading = false
    }
    if (background) return
    var shift by remember(title, artist) { mutableStateOf(0L) }
    fun choose(hit: LyricsHit) {
        val old = state ?: return
        if (own != null) dropOwn()
        // ручной сдвиг подбирался под прежний вариант, к новому он не подходит
        if (hit !== old.hits.firstOrNull() && manual != 0L) {
            manual = 0L
            saveClipSync(syncFile, ClipSync(0L, cuts))
        }
        val next = LyricsSet(listOf(hit) + old.hits.filter { it !== hit }, hit.artist.ifBlank { old.artist }, hit.title.ifBlank { old.title }, true)
        state = next
        LyricsMemory.chosen.add(file.path)
        LyricsMemory.found[file.path] = next
        save(file, next)
        onTools(false)
    }
    LaunchedEffect(title, artist, vocals, autoSync, youtubeVideo) {
        var smooth = -1.0
        var fitted: LyricsHit? = null
        var fittedAt = 0L
        var seen = -1L
        var seenAt = 0L
        while (true) {
            // плеер может обновлять позицию реже кадров: между отсчётами достраиваем по часам (не больше 0,1 с)
            val raw = position()
            val clock = System.nanoTime()
            if (raw != seen) {
                seen = raw
                seenAt = clock
            }
            val real = songTime(raw + ((clock - seenAt) / 1_000_000).coerceAtMost(100), activeCuts()) - manual
            val timed = shownHit()?.takeIf { it.timed }
            // вступления вокала запомнены по времени ролика, поэтому и строки переводим в него
            val tick = System.nanoTime()
            if (timed !== fitted) {
                fitted = timed
                fittedAt = 0L
                shift = 0L
            }
            // найденный сдвиг больше не меняем: иначе строки прыгают посреди песни
            // ручной сдвиг важнее подгонки под вокал
            if (manual != 0L) shift = 0L
            if (own != null) shift = 0L
            if (own == null && manual == 0L && shift == 0L && tick - fittedAt > 500_000_000L) {
                fittedAt = tick
                // длительность текста совпала с файлом и вырезов нет — тайминги и так от этой записи
                val exact = timed != null && !timed.echo && timed.diff <= 1000 && cuts.isEmpty()
                shift = if (autoSync && youtubeVideo && !exact) vocals.shift(timed?.lines.orEmpty().map { clipTime(it.time, cuts) + manual to it.text }) else 0L
            }
            // позиция движка приходит ступеньками — сглаживаем; перемотка применяется сразу
            val target = (real - shift).toDouble()
            // мелкий откат позиции — это дрожание плеера, а не перемотка: назад не дёргаемся
            smooth = if (abs(target - smooth) > 500) target else smooth + (target - smooth).coerceAtLeast(0.0) * 0.35
            now = smooth.toLong()
            delay(16)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        val best = shownHit()
        val found = best?.lines
        if (loading && own == null) CircularProgressIndicator()
        else if (found.isNullOrEmpty()) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr(if (state == null) "Не удалось загрузить текст" else "Текст не найден"))
            TextButton(onClick = { onTools(true) }) { Text(tr("Поиск текста")) }
        }
        else {
            val current by remember(found) { derivedStateOf { found.indexOfLast { it.time >= 0 && it.time <= now + 150 } } }
            val list = rememberLazyListState()
            // пока пользователь листает сам, автопрокрутка не дёргает список; 4 с без касаний — снова следим за песней
            var browsing by remember(found) { mutableStateOf(false) }
            var touches by remember(found) { mutableStateOf(0) }
            LaunchedEffect(found, touches) {
                if (browsing) {
                    delay(4000)
                    browsing = false
                }
            }
            LaunchedEffect(current, browsing) {
                if (browsing) return@LaunchedEffect
                // перемотали в начало или трек пошёл заново — возвращаемся к первой строке
                if (current < 0) list.animateScrollToItem(0)
                else {
                    val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == current + 1 }
                    if (item != null) list.animateScrollBy(item.offset.toFloat(), tween(450))
                    else list.animateScrollToItem(current + 1)
                }
            }
            val timed = found.first().time >= 0
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().edgeFade(list).pointerInput(found) {
                    if (!timed) return@pointerInput
                    awaitPointerEventScope {
                        var startY = 0f
                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.first()
                            if (event.type == PointerEventType.Press) {
                                startY = change.position.y
                                moved = false
                            }
                            // обычный тап по строке (перемотка) прокруткой не считается
                            if (change.pressed && abs(change.position.y - startY) > viewConfiguration.touchSlop) moved = true
                            val wheel = event.type == PointerEventType.Scroll && change.scrollDelta.y != 0f
                            if (wheel || (moved && change.pressed)) {
                                browsing = true
                                touches++
                            } else if (browsing && (event.type == PointerEventType.Press || event.type == PointerEventType.Release)) touches++
                        }
                    }
                },
                contentPadding = PaddingValues(vertical = if (timed) maxHeight * 0.4f else 0.dp)
            ) {
                item(key = "credit") {
                    val source = best
                    if (source != null && source.guess.isNotEmpty()) Text(
                        tr(if (source.guess == "title") "Найдено только по названию" else "Найдено только по исполнителю — это может быть другая песня") +
                            ": " + source.artist + " — " + source.title,
                        Modifier.padding(horizontal = 12.dp), fontSize = 12.sp, textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (source != null && source.song.isNotEmpty()) {
                        // в самом начале списка бегущий текст её прокручивает, но она всегда доступна сверху
                        val links = androidx.compose.ui.platform.LocalUriHandler.current
                        TextButton(onClick = { links.openUri("https://unison.betterlyrics.org/song/" + source.song) }) {
                            Text("Lyrics from Unison · " + source.author)
                        }
                    }
                }
                itemsIndexed(found) { i, line ->
                    val active = i == current
                    // 0 — обычная строка, 1 — текущая: цвет и размер меняются плавно
                    val glow by animateFloatAsState(if (active) 1f else 0f, tween(350))
                    // чем дальше строка от играющей, тем она прозрачнее
                    val alpha by animateFloatAsState(
                        if (!timed) 1f else when (abs(i - current)) { 0 -> 0.6f; 1 -> 0.38f; 2 -> 0.28f; else -> 0.2f },
                        tween(350)
                    )
                    val gray = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
                    val primary = MaterialTheme.colorScheme.primary
                    val accent = lerp(gray, primary, glow)
                    val words = active && line.words.isNotEmpty()
                    // подсветка под курсором / пальцем — только вокруг самого текста
                    val touch = remember { MutableInteractionSource() }
                    val hovered by touch.collectIsHoveredAsState()
                    val pressed by touch.collectIsPressedAsState()
                    val shade by animateFloatAsState(if (!timed) 0f else if (pressed) 0.09f else if (hovered) 0.05f else 0f, tween(180))
                    val shadeColor = MaterialTheme.colorScheme.onSurface
                    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
                    Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                    Text(
                        buildAnnotatedString {
                            if (!words) append(line.text)
                            else {
                                // заливка плавно бежит по буквам, с мягким краем в несколько символов
                                val w = line.words.indexOfLast { it.first <= now }
                                var edge = 0f
                                if (w >= 0) {
                                    val start = line.words[w].second.coerceIn(0, line.text.length)
                                    val next = line.words.getOrNull(w + 1)
                                    val end = (next?.second ?: line.text.length).coerceIn(start, line.text.length)
                                    val from = line.words[w].first
                                    val until = next?.first ?: found.getOrNull(i + 1)?.time?.coerceAtMost(from + 900) ?: (from + 900)
                                    val part = ((now - from).toFloat() / (until - from).coerceIn(150L, 2000L)).coerceIn(0f, 1f)
                                    // после последнего слова край уходит за конец строки
                                    edge = start + (end - start + if (next == null) SOFT else 0f) * part
                                }
                                val solid = (edge - SOFT).toInt().coerceIn(0, line.text.length)
                                withStyle(SpanStyle(color = primary)) { append(line.text.substring(0, solid)) }
                                var k = solid
                                while (k < line.text.length && k < edge) {
                                    withStyle(SpanStyle(color = lerp(gray, primary, ((edge - k) / SOFT).coerceIn(0f, 1f)))) { append(line.text[k]) }
                                    k++
                                }
                                append(line.text.substring(k))
                            }
                        },
                        Modifier
                            .graphicsLayer {
                                val scale = if (timed) 0.86f + 0.14f * glow else 1f
                                scaleX = scale
                                scaleY = scale
                            }
                            .combinedClickable(
                                interactionSource = touch,
                                indication = null,
                                enabled = timed,
                                // долгое нажатие: «эта строка звучит сейчас»; 0,25 с — на реакцию
                                onLongClick = {
                                    browsing = false
                                    shift = 0L
                                    manual = songTime(position(), activeCuts()) - 250 - line.time
                                    saveClipSync(syncFile, ClipSync(manual, cuts))
                                }
                            ) {
                                browsing = false
                                // на 0,15 с раньше метки, чтобы не срезать начало первого слова
                                onSeek(clipTime((line.time + shift + manual - 150).coerceAtLeast(0), activeCuts()))
                            }
                            .drawBehind {
                                val text = layout
                                if (shade > 0f && text != null) {
                                    val left = (0 until text.lineCount).minOf { text.getLineLeft(it) }
                                    val right = (0 until text.lineCount).maxOf { text.getLineRight(it) }
                                    drawRoundRect(
                                        shadeColor.copy(alpha = shade),
                                        topLeft = Offset(left, 0f),
                                        size = Size(right - left + 24.dp.toPx(), size.height),
                                        cornerRadius = CornerRadius(14.dp.toPx())
                                    )
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        onTextLayout = { layout = it },
                        color = if (words) gray else accent,
                        // размер шрифта не меняется, поэтому строки не переносятся заново и не прыгают
                        fontSize = if (timed) 26.sp else 21.sp,
                        lineHeight = if (timed) 33.sp else 28.sp,
                        fontWeight = if (timed) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    }
                }
            }
            // отсчёт 1-2-3 за 2 секунды до первой строки
            val startAt = remember(found) { found.firstOrNull { it.time >= 0 && it.text != "♪" }?.time ?: -1L }
            val count by remember(found) {
                derivedStateOf {
                    val left = startAt - now
                    if (startAt < 1000 || left <= 0 || left > COUNT_MS) 0 else (((COUNT_MS - left) * 3 / COUNT_MS).toInt() + 1).coerceAtMost(3)
                }
            }
            if (count > 0 && !browsing) Text(
                count.toString(),
                Modifier.align(Alignment.TopCenter).padding(top = maxHeight * 0.16f).graphicsLayer {
                    // доля внутри текущей цифры: быстрый удар и спад, к «3» крупнее
                    val part = ((COUNT_MS - (startAt - now)) * 3 % COUNT_MS).toFloat() / COUNT_MS
                    val hit = if (part < 0.2f) part / 0.2f else 1f - (part - 0.2f) / 0.8f
                    val k = 0.8f + 0.15f * count + 0.45f * hit + 0.25f * beat().coerceIn(0f, 1f)
                    scaleX = k
                    scaleY = k
                    alpha = 0.4f + 0.6f * hit
                },
                color = MaterialTheme.colorScheme.primary,
                fontSize = 40.sp,
                fontWeight = FontWeight.Black
            )
            androidx.compose.animation.AnimatedVisibility(
                browsing,
                Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp),
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 }
            ) {
                FilledTonalButton(onClick = { browsing = false }) { Text(tr("Вернуться к строке")) }
            }
        }
    }
    val result = state
    fun move(by: Long) {
        manual = if (by == 0L) 0L else manual + by
        saveClipSync(syncFile, ClipSync(manual, cuts))
    }
    if (tools) AlertDialog(
        onDismissRequest = { onTools(false) },
        title = { DialogTitle(Icons.Rounded.Lyrics, tr("Тексты песен")) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item {
                    val shown = shownHit()
                    if (shown?.timed == true) {
                        Text(tr("Сдвиг текста"), fontWeight = FontWeight.SemiBold)
                        Text(tr("Удерживайте строку в момент, когда она звучит"), fontSize = 12.sp)
                        // «+» — текст появляется позже, «−» — раньше
                        Row(Modifier.fillMaxWidth()) {
                            listOf(-5000L to "−5", -1000L to "−1", -500L to "−0.5", 500L to "+0.5", 1000L to "+1", 5000L to "+5").forEach { (by, label) ->
                                TextButton(onClick = { move(by) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) {
                                    Text(label, fontSize = 13.sp, maxLines = 1)
                                }
                            }
                        }
                        TextButton(onClick = { move(0L) }) { Text((manual / 1000.0).toString() + " s · " + tr("Сбросить")) }
                        // играющая строка — чтобы подгонять сдвиг, не закрывая окно
                        Text(
                            shown.lines.lastOrNull { it.time >= 0 && it.time <= now + 150 }?.text ?: "…",
                            maxLines = 2, color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                    Text(tr("Файл .lrc"), fontWeight = FontWeight.SemiBold)
                    Row {
                        TextButton(onClick = { lrcFiles.open() }) { Text(tr("Загрузить")) }
                        if (shown != null) TextButton(onClick = {
                            // сохраняем так, как слышно сейчас: со сдвигом и вставками клипа
                            val text = toLrc(shown) { clipTime((it + shift + manual).coerceAtLeast(0), activeCuts()) }
                            val name = listOfNotNull(artist, title).filter { it.isNotBlank() }.joinToString(" - ")
                            lrcFiles.save(name.replace(Regex("""[\\/:*?"<>|]"""), "_") + ".lrc", text)
                        }) { Text(tr("Сохранить")) }
                        if (own != null) TextButton(onClick = { dropOwn() }) { Text(tr("Убрать свой")) }
                    }
                    if (own != null) Text(tr("Показан текст из вашего файла"), fontSize = 12.sp)
                    if (lrcFailed) Text(tr("В файле нет текста"), fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(16.dp))
                    Text(tr("Источник"), fontWeight = FontWeight.SemiBold)
                    val chosen = result?.hits?.firstOrNull()
                    if (result != null && chosen != null) Text(
                        (if (result.verified) "✓ " else "? ") + result.artist + " — " + result.title + " · " + chosen.source,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(query.first, { query = it to query.second }, label = { Text(tr("Исполнитель")) }, singleLine = true, modifier = Modifier.trackTextFocus())
                    OutlinedTextField(query.second, { query = query.first to it }, label = { Text(tr("Название")) }, singleLine = true, modifier = Modifier.trackTextFocus())
                    TextButton(onClick = { reload++; onTools(false) }) { Text(tr("Найти заново")) }
                }
                itemsIndexed(result?.hits.orEmpty()) { i, hit ->
                    val kind = if (hit.byWords) "по словам" else if (hit.timed) "по строкам" else "без тайминга"
                    TextButton(onClick = { choose(hit) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Text((if (i == 0) "● " else "") + hit.source + " · " + tr(kind) + " · " + hit.score + "% · Δ " + hit.diff / 1000 + " s")
                            Text(hit.lines.take(2).joinToString(" / ") { it.text }, maxLines = 1, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onTools(false) }) { Text(tr("Закрыть")) } }
    )
    }
}
