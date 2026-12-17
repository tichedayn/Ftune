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

/** Что искать на YouTube: обычные видео или треки из YouTube Music. */
enum class SearchKind(private val key: String, val filter: String) {
    MUSIC("Музыка", YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
    VIDEOS("Видео", YoutubeSearchQueryHandlerFactory.VIDEOS);

    /** Подпись на текущем языке: переводится при показе, а не один раз при запуске. */
    val label: String get() = tr(key)
}

/** Одна страница результатов + токен следующей (null, если больше нет). */
data class SearchPage(val items: List<Found>, val next: Page?, val kind: SearchKind = SearchKind.MUSIC)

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
        .map { it.toFound() }
        .filter { it.url.isNotBlank() && it.title.isNotBlank() }
        .distinctBy { it.url }
    return SearchPage(items, next, kind)
}

/**
 * Если поиск по YouTube Music упал или ничего не вернул (YouTube время от времени меняет его выдачу),
 * первая страница добирается обычным поиском по видео. В SearchPage.kind лежит то, что реально искали,
 * чтобы подгрузка следующих страниц шла тем же способом.
 */
fun searchYouTube(query: String, kind: SearchKind = SearchKind.MUSIC, page: Page? = null): SearchPage {
    if (kind != SearchKind.MUSIC || page != null) return fetchPage(query, kind, page)
    val music = try {
        fetchPage(query, SearchKind.MUSIC, null)
    } catch (e: Exception) {
        null
    }
    if (music != null && music.items.isNotEmpty()) return music
    return fetchPage(query, SearchKind.VIDEOS, null)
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
