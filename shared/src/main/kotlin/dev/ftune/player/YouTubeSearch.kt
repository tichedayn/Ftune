package dev.ftune.player

import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfoItem

data class Found(
    val title: String,
    val artist: String,
    val url: String,
    val durationSec: Long,
    val thumb: String?,
    val album: String = ""
)

/**
 * Что искать на YouTube: обычные видео или треки из YouTube Music.
 * MUSIC_FALLBACK — служебное значение: YouTube Music не ответил, и страница добрана обычным поиском,
 * но с отбором «похожего на музыку». В переключателе его нет ([selectable] = false).
 */
enum class SearchKind(private val key: String, val filter: String, val selectable: Boolean = true) {
    MUSIC("Музыка", YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
    VIDEOS("Видео", YoutubeSearchQueryHandlerFactory.VIDEOS),
    SOUNDCLOUD("SoundCloud", "tracks"),
    MUSIC_FALLBACK("Музыка", YoutubeSearchQueryHandlerFactory.VIDEOS, selectable = false),
    /** Клипы из YouTube Music: пробуем, когда среди «песен» ничего нет. Тоже служебное значение. */
    MUSIC_VIDEOS("Музыка", YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS, selectable = false);

    /** Выдача идёт из YouTube Music (длина в карточках там может не разобраться, и это нормально). */
    val ytMusic: Boolean get() = this == MUSIC || this == MUSIC_VIDEOS

    /** Подпись на текущем языке: переводится при показе, а не один раз при запуске. */
    val label: String get() = tr(key)
}

/** Одна страница результатов + токен следующей (null, если больше нет). */
data class SearchPage(
    val items: List<Found>,
    val next: Page?,
    val kind: SearchKind = SearchKind.MUSIC,
    /** Исправление запроса, которое предложил сам YouTube («Вы имели в виду…»); пусто, если не предлагал. */
    val suggestion: String = "",
    /** При разборе выдачи были ошибки отдельных карточек: пустой ответ тогда может быть случайным. */
    val itemErrors: Boolean = false,
    /** Результаты получены по этому исправленному запросу, а не по введённому. */
    val correctedTo: String? = null
) {
    /** YouTube Music не дал результатов, показаны обычные результаты YouTube, отобранные под музыку. */
    val fellBack: Boolean get() = kind == SearchKind.MUSIC_FALLBACK
}

/** Дольше этого — уже не трек, а сборник, микс или концерт целиком. */
private const val MAX_TRACK_SEC = 15 * 60L
private const val MIN_TRACK_SEC = 30L

private val NOT_MUSIC = Regex(
    "live|concert|reaction|react|trailer|interview|podcast|full album|mix|compilation|" +
        "реакция|трейлер|тизер|интервью|подкаст|концерт|сборник|нарезка|обзор",
    RegexOption.IGNORE_CASE
)

/** Чем выше балл, тем больше результат похож на трек: «Topic»-каналы и «Official Audio» впереди, концерты и обзоры в конце. */
private fun musicScore(item: StreamInfoItem): Int {
    val name = item.name.orEmpty()
    val uploader = item.uploaderName.orEmpty()
    var score = 0
    if (uploader.endsWith(" - Topic")) score += 3
    if (uploader.endsWith("VEVO", ignoreCase = true)) score += 2
    if (name.contains("official audio", ignoreCase = true) || name.contains("audio", ignoreCase = true)) score += 2
    if (NOT_MUSIC.containsMatchIn(name)) score -= 3
    return score
}

/** Оставляет то, что по длине похоже на трек, и ставит «музыкальное» вперёд. Если отбор опустошил список — берём всё как есть. */
private fun biasToMusic(items: List<StreamInfoItem>): List<StreamInfoItem> {
    val tracks = items.filter { it.duration in MIN_TRACK_SEC..MAX_TRACK_SEC }
    return (tracks.ifEmpty { items }).sortedByDescending { musicScore(it) }
}

private fun StreamInfoItem.toFound() = Found(
    title = name.orEmpty().trim(),
    artist = (uploaderName ?: "").removeSuffix(" - Topic").trim(),
    url = url,
    durationSec = duration,
    thumb = thumbnails.maxByOrNull { img -> img.height }?.url
)

/**
 * Поиск на YouTube с постраничной подгрузкой.
 * page = null — первая страница, иначе — токен из предыдущего SearchPage.next.
 * Прямые трансляции (duration <= 0) отбрасываются: скачать их всё равно нельзя.
 */
private fun fetchPage(query: String, kind: SearchKind, page: Page?): SearchPage {
    val service = if (kind == SearchKind.SOUNDCLOUD) ServiceList.SoundCloud else ServiceList.YouTube
    val handler = service.searchQHFactory.fromQuery(query, listOf(kind.filter), "")
    var suggestion = ""
    var itemErrors = false
    val (raw, next) = if (page == null) {
        val info = SearchInfo.getInfo(service, handler)
        suggestion = runCatching { info.searchSuggestion.orEmpty() }.getOrDefault("")
        itemErrors = info.errors.isNotEmpty()
        // Ошибки разбора отдельных карточек раньше терялись молча: выдача могла опустеть, а приложение тихо
        // переключалось на обычный YouTube. Теперь причина видна в журнале.
        if (info.errors.isNotEmpty()) {
            AppLog.error(
                "Search \"$query\" (${kind.filter}): ${info.errors.size} item errors, ${info.relatedItems.size} items",
                info.errors.first()
            )
        }
        info.relatedItems to info.nextPage
    } else {
        val more = SearchInfo.getMoreItems(service, handler, page)
        more.items to more.nextPage
    }
    val items = raw
        .filterIsInstance<StreamInfoItem>()
        // Трансляции (duration <= 0) отбрасываем только в обычном поиске. В выдаче YouTube Music трансляций нет,
        // а длина там берётся из подписи карточки и может не разобраться (-1): раньше из-за этого отсекалась
        // ВСЯ выдача YouTube Music, и поиск тихо уходил на обычный YouTube.
        .filter { kind.ytMusic || it.duration > 0 }
        .let { if (kind == SearchKind.MUSIC_FALLBACK) biasToMusic(it) else it }
        .map { it.toFound() }
        .filter { it.url.isNotBlank() && it.title.isNotBlank() }
        .distinctBy { it.url }
    return SearchPage(items, next, kind, suggestion, itemErrors)
}

/**
 * Поиск в YouTube Music с запасными шагами, пока не найдётся хоть что-то:
 *  1. «песни» (до двух попыток, но только если ответ пришёл с ошибками: честно пустой ответ не повторяем);
 *  2. тот же запрос «песен» с собственным разбором ответа (searchMusicDirect), затем «песни» по исправленному запросу, если YouTube сам предложил исправление (SearchPage.correctedTo);
 *  3. клипы YouTube Music;
 *  4. обычный поиск по видео с отбором под музыку (SearchPage.kind = MUSIC_FALLBACK: приложение скажет об этом).
 * Страницы после первой подгружаются тем же способом, которым получена первая.
 */
fun searchYouTube(query: String, kind: SearchKind = SearchKind.MUSIC, page: Page? = null): SearchPage {
    if (kind != SearchKind.MUSIC || page != null) return fetchPage(query, kind, page)
    var suggestion = ""
    var emptyWithErrors = false
    for (attempt in 1..2) {
        var retry = true
        try {
            val music = fetchPage(query, SearchKind.MUSIC, null)
            if (music.items.isNotEmpty()) return music
            suggestion = music.suggestion
            // Ответ пришёл и разобран без ошибок, но пуст: такого трека в YouTube Music нет, повтор ничего не изменит
            retry = music.itemErrors
            if (retry) emptyWithErrors = true
        } catch (e: Exception) {
            AppLog.error("YouTube Music search failed for \"$query\" (attempt $attempt)", e)
        }
        if (!retry) break
    }
    // Библиотека не нашла ни одной карточки: читаем тот же ответ YouTube Music своим, более терпимым разбором
    var direct: DirectMusicResult? = null
    try {
        direct = searchMusicDirect(query)
        if (direct.items.isNotEmpty()) return SearchPage(direct.items, null, SearchKind.MUSIC)
    } catch (e: Exception) {
        AppLog.error("Direct YouTube Music search failed for \"$query\"", e)
    }
    if (emptyWithErrors) {
        AppLog.error(
            "YouTube Music returned no items for \"$query\" (${direct?.summary ?: "no response"})",
            Exception("empty YouTube Music result")
        )
    }
    if (suggestion.isNotBlank() && !suggestion.equals(query, ignoreCase = true)) {
        runCatching { fetchPage(suggestion, SearchKind.MUSIC, null) }.getOrNull()
            ?.takeIf { it.items.isNotEmpty() }
            ?.let { return it.copy(correctedTo = suggestion) }
    }
    runCatching { fetchPage(query, SearchKind.MUSIC_VIDEOS, null) }.getOrNull()
        ?.takeIf { it.items.isNotEmpty() }
        ?.let { return it }
    return fetchPage(query, SearchKind.MUSIC_FALLBACK, null)
}

/** Подсказки поиска (как в строке поиска YouTube). Ошибки не пробрасываем. */
fun youtubeSuggestions(query: String): List<String> =
    try {
        ServiceList.YouTube.suggestionExtractor.suggestionList(query).take(8)
    } catch (e: Exception) {
        emptyList()
    }

/** Первая страница обычного поиска по видео (используется импортом и подбором аудио). */
fun searchVideos(query: String): List<Found> =
    searchYouTube(query, SearchKind.VIDEOS).items

/**
 * Подбор аудио под трек из плейлиста: сначала YouTube Music (там точнее),
 * если мало результатов — добираем обычными видео.
 */
fun searchBestMatches(query: String, limit: Int = 5): List<Found> {
    val songs = try {
        searchYouTube(query, SearchKind.MUSIC).items
    } catch (e: Exception) {
        emptyList()
    }
    if (songs.size >= limit) return songs.take(limit)
    val videos = try {
        searchYouTube(query, SearchKind.VIDEOS).items
    } catch (e: Exception) {
        if (songs.isEmpty()) throw e else emptyList()
    }
    return (songs + videos).distinctBy { it.url }.take(limit)
}
