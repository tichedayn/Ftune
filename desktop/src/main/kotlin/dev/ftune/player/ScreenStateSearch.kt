@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package dev.ftune.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.key
import dev.ftune.player.importer.PlaylistExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.ExperimentalComposeUiApi
import java.io.File

internal abstract class ScreenStateSearch(
    d: File, st: LibraryStore, pl: Player, sc: kotlinx.coroutines.CoroutineScope
) : ScreenStateDownloads(d, st, pl, sc) {
    // Все запросы поиска (поиск, «ещё», импорт плейлиста, подбор аудио) живут здесь:
    // закрыли поиск — всё, что ещё идёт, отменяется, а не доделывается в фоне.
    private val searchJobs = mutableSetOf<Job>()
    private var mainSearchJob: Job? = null

    private fun launchSearch(main: Boolean = false, block: suspend CoroutineScope.() -> Unit): Job {
        if (main) mainSearchJob?.cancel()
        val job = scope.launch(block = block)
        searchJobs += job
        if (main) mainSearchJob = job
        job.invokeOnCompletion { searchJobs -= job }
        return job
    }

    /** Прервать всё, что идёт в поиске; поздние ответы отбрасываются, индикаторы гаснут. */
    val cancelSearch: () -> Unit = {
        mainSearchJob = null
        searchJobs.toList().forEach { it.cancel() }
        searchJobs.clear()
        searching = false
        loadingMore = false
    }

    /** Ввод в строке поиска: стёрли весь текст — убираются и результаты. */
    val typeQuery: (String) -> Unit = { value ->
        val erased = value.isBlank() && url.isNotBlank()
        url = value
        showSuggestions = true
        if (erased) {
            searchGen++
            cancelSearch()
            closeImportResult()
            selected = selected - results.map { it.url }.toSet()
            results = emptyList()
            nextPage = null
            searchedQuery = ""
            suggestions = emptyList()
            error = null
            info = null
        }
    }

    val runSearch: (String, SearchKind) -> Unit = { q, k ->
        val gen = searchGen
        launchSearch(main = true) {
            searching = true
            error = null
            info = null
            showSuggestions = false
            if (!q.startsWith("http")) {
                store.addSearchHistory(q)
                searchHistory = store.searchHistory()
            }
            try {
                val page = withContext(Dispatchers.IO) { searchYouTube(q, k) }
                if (gen != searchGen) { searching = false; return@launchSearch }
                results = page.items
                nextPage = page.next
                searchedQuery = q
                searchedKind = page.kind
                if (page.fellBack) info = tr("YouTube Music не ответил, показаны обычные результаты YouTube")
                page.correctedTo?.let { info = tr("Ничего не найдено по «{0}», показаны результаты по «{1}»", q, it) }
                importedPlaylist = emptyList()
                importKeys = emptySet()
                importTarget = null
                if (results.isEmpty()) error = tr("Ничего не найдено")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.error("Search failed for \"$q\"", e)
                error = e.message ?: e.toString()
            }
            searching = false
        }
    }


    // Из окна загрузок: «найти этот трек в поиске»
    val findInSearch: (DlEntry) -> Unit = { e ->
        val q = e.searchQuery
        if (q.isNotBlank()) {
            url = q
            kind = SearchKind.MUSIC
            dlOpen = false
            openSearch()
            runSearch(q, SearchKind.MUSIC)
        }
    }


    val doSearch: () -> Unit = {
        val q = url.trim()
        if (q.isNotEmpty()) runSearch(q, kind)
    }


    val loadMore: () -> Unit = {
        val page = nextPage
        if (page != null && !loadingMore && !searching && searchedQuery.isNotEmpty()) {
            val gen = searchGen
            launchSearch {
                loadingMore = true
                try {
                    val more = withContext(Dispatchers.IO) {
                        searchYouTube(searchedQuery, searchedKind, page)
                    }
                    if (gen == searchGen) {
                        results = (results + more.items).distinctBy { it.url }
                        nextPage = more.next
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.error("Loading more search results failed for \"$searchedQuery\"", e)
                    error = e.message ?: e.toString()
                }
                loadingMore = false
            }
        }
    }


    val importPlaylistRun: (String?) -> Unit = { target ->
        val playlistUrl = url.trim()

        launchSearch(main = true) {
            searching = true
            error = null

            try {
                val imported = withContext(Dispatchers.IO) {
                    playlistManager.importPlaylist(playlistUrl)
                }

                // Ушли с вкладки «Поиск», пока шла загрузка: результат уже никому не нужен
                if (tab == 2 || searchSheet) {
                    importedPlaylist = imported
                    playlistMatches = emptyMap()
                    importTarget = target
                    importKeys = imported.map { it.sourceUrl }.toSet()

                    if (imported.isEmpty()) {
                        error = tr("Плейлист пуст")
                    } else {
                        url = ""
                    }
                }

            } catch (e: CancellationException) {

                throw e

            } catch (e: Exception) {
                error = e.message ?: tr("Ошибка импорта")
            }

            searching = false
        }
    }

    val importPlaylist: () -> Unit = {
        destCallback = { target -> importPlaylistRun(target) }
    }


    val findPlaylistAudio: (Int) -> Unit = { index ->
        val track = importedPlaylist.getOrNull(index)

        if (track != null) {
            launchSearch {
                searching = true
                error = null

                try {
                    val found = withContext(Dispatchers.IO) {
                        playlistManager.findAudio(track)
                    }

                    playlistMatches = playlistMatches + (index to found)

                    if (found.isEmpty()) {
                        error = tr("Аудио не найдено")
                    }

                } catch (e: CancellationException) {

                    throw e

                } catch (e: Exception) {
                    error = e.message ?: tr("Ошибка поиска")
                }

                searching = false
            }
        }
    }


    // Пакетная загрузка выбранных треков: всё уходит в общую очередь загрузок.
    val startBatch: () -> Unit = {
        val sel = selected
        val items = buildList {
            results.filter { it.url in sel && it.url !in downloaded }
                .forEach { add(BatchItem(it.url, it.title, it.artist, it, null, playlistFor(it.url))) }
            importedPlaylist.filter { it.sourceUrl in sel && it.sourceUrl !in downloaded }
                .forEach { add(BatchItem(it.sourceUrl, it.title, it.artist, null, it, playlistFor(it.sourceUrl))) }
        }.distinctBy { it.key }
        if (items.isNotEmpty()) {
            selected = selected - items.map { it.key }.toSet()
            enqueue(items)
        }
    }


    val action: () -> Unit = {
        val u = url.trim()
        when {
            PlaylistExtractor.supports(u) -> importPlaylist()
            isLink -> {
                enqueue(listOf(BatchItem(u, u, "", Found(u, "", u, 0L, null), null, null)))
                url = ""
            }
            else -> doSearch()
        }
    }


    val nearEnd by derivedStateOf {
        val li = listState.layoutInfo
        val last = li.visibleItemsInfo.lastOrNull()?.index ?: 0
        li.totalItemsCount > 0 && last >= li.totalItemsCount - 3
    }

    val activeEntry by derivedStateOf { dl.firstOrNull { it.status == DlStatus.ACTIVE } }
    val queuedCount by derivedStateOf { dl.count { it.status == DlStatus.QUEUED } }
}
