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
    val thumb: String?
)

/**
 * Что искать на YouTube: обычные видео или треки из YouTube Music.
 * MUSIC_FALLBACK — служебное значение: YouTube Music не ответил, и страница добрана обычным поиском,
 * но с отбором «похожего на музыку». В переключателе его нет ([selectable] = false).
 */
enum class SearchKind(private val key: String, val filter: String, val selectable: Boolean = true) {
    MUSIC("Музыка", YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
    VIDEOS("Видео", YoutubeSearchQueryHandlerFactory.VIDEOS),
    MUSIC_FALLBACK("Музыка", YoutubeSearchQueryHandlerFactory.VIDEOS, selectable = false);

    /** Подпись на текущем языке: переводится при показе, а не один раз при запуске. */
    val label: String get() = tr(key)
}

/** Одна страница результатов + токен следующей (null, если больше нет). */
data class SearchPage(val items: List<Found>, val next: Page?, val kind: SearchKind = SearchKind.MUSIC) {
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
    val service = ServiceList.YouTube
    val handler = service.searchQHFactory.fromQuery(query, listOf(kind.filter), "")
    val (raw, next) = if (page == null) {
        val info = SearchInfo.getInfo(service, handler)
        info.relatedItems to info.nextPage
    } else {
        val more = SearchInfo.getMoreItems(service, handler, page)
        more.items to more.nextPage
    }
    val items = raw
        .filterIsInstance<StreamInfoItem>()
        .filter { it.duration > 0 }
        .let { if (kind == SearchKind.MUSIC_FALLBACK) biasToMusic(it) else it }
        .map { it.toFound() }
        .filter { it.url.isNotBlank() && it.title.isNotBlank() }
        .distinctBy { it.url }
    return SearchPage(items, next, kind)
}

/**
 * Если поиск по YouTube Music упал или ничего не вернул (YouTube время от времени меняет его выдачу),
 * первая страница добирается обычным поиском, но с отбором под музыку (длина трека, «Topic», «Official Audio»),
 * а в SearchPage.kind будет MUSIC_FALLBACK: по нему приложение скажет, что это не выдача YouTube Music,
 * и подгрузит следующие страницы тем же способом.
 */
fun searchYouTube(query: String, kind: SearchKind = SearchKind.MUSIC, page: Page? = null): SearchPage {
    if (kind != SearchKind.MUSIC || page != null) return fetchPage(query, kind, page)
    val music = try {
        fetchPage(query, SearchKind.MUSIC, null)
    } catch (e: Exception) {
        null
    }
    if (music != null && music.items.isNotEmpty()) return music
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
