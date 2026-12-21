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
import dev.ftune.player.importer.PlaylistTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.ExperimentalComposeUiApi
import java.io.File

internal abstract class ScreenStateDownloads(
    d: File, st: LibraryStore, pl: Player, sc: kotlinx.coroutines.CoroutineScope
) : ScreenStatePlayback(d, st, pl, sc) {
    // Общая часть скачивания: файл, метаданные плейлиста, копия в «Музыку», запись в хранилище.
    val downloadCore: suspend (String, PlaylistTrack?, List<String>, String?) -> File = { u, originalTrack, keys, query ->
        withContext(Dispatchers.IO) {
            var last = -1
            val job = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
            val (downloadedFile, usedUrl) = downloadWithFallback(u, query, dir) { p ->
                if (job?.isActive == false) throw kotlinx.coroutines.CancellationException("stopped") // блокирующая загрузка сама не заметит отмену
                val i = p.toInt()
                if (i != last) {
                    last = i
                    activeProgress = p
                }
            }
            var file = downloadedFile
            if (originalTrack != null) {
                file = applyPlaylistMetadata(file, originalTrack, dir)
            }
            if (copyToMusic) {
                try {
                    exportToMusic(file)
                } catch (e: Exception) {
                    AppLog.error("Failed to copy downloaded audio to Music", e)
                }
            }
            store.record(file.nameWithoutExtension, usedUrl, listOf(u, usedUrl) + keys)
            file
        }
    }


    val setEntry: (Long, (DlEntry) -> DlEntry) -> Unit = { id, change ->
        dl = updateDownloadEntry(dl, id, change)
    }


    // Один рабочий проходит очередь по порядку; добавлять в неё можно в любой момент.
    val runWorker: () -> Unit = {
        if (worker == null) {
            worker = scope.launch {
                val myJob = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
                try {
                    while (true) {
                        val e = dl.firstOrNull { it.status == DlStatus.QUEUED } ?: break
                        setEntry(e.id) { it.copy(status = DlStatus.ACTIVE, error = null) }
                        activeProgress = 0f
                        try {
                            val item = e.item
                            val target = withContext(Dispatchers.IO) {
                                if (item.found != null) resolveFound(item.found)
                                else item.track?.let { t -> playlistManager.findAudio(t).firstOrNull()?.url }
                            } ?: throw Exception(tr("Аудио не найдено: {0}", e.title))
                            val q = listOf(
                                item.track?.title ?: item.found?.title ?: "",
                                item.track?.artist ?: item.found?.artist ?: ""
                            ).filter { it.isNotBlank() && !it.startsWith("http") }.joinToString(" ")
                            val keys = listOfNotNull(item.key, item.found?.url)
                            // Подмена другим треком при ошибке скачивания — только для импортированных плейлистов.
                            // Если человек сам выбрал трек в поиске, качаем именно его, а при ошибке показываем её.
                            val saved = downloadCore(target, item.track, keys, if (item.track != null) q.ifBlank { null } else null)
                            item.playlist?.let { pl ->
                                store.addToGroup(pl, listOf(saved.nameWithoutExtension))
                            }
                            refreshLibrary()
                            setEntry(e.id) {
                                it.copy(status = DlStatus.DONE, title = saved.nameWithoutExtension)
                            }
                        } catch (c: kotlinx.coroutines.CancellationException) {
                            throw c
                        } catch (ex: Exception) {
                            AppLog.error("Queued download failed for ${e.key}", ex)
                            setEntry(e.id) {
                                it.copy(status = DlStatus.FAILED, error = ex.message ?: ex.toString())
                            }
                        }
                    }
                } finally {
                    // После «Остановить всё» очередь уже пуста; если за это время запущен новый проход, его записи не трогаем
                    if (worker == null || worker === myJob) {
                        refreshLibrary()
                        dl = dl.mapNotNull { e ->
                            when (e.status) {
                                DlStatus.QUEUED, DlStatus.ACTIVE ->
                                    if (e.key in downloaded) e.copy(status = DlStatus.DONE) else null
                                else -> e
                            }
                        }
                        worker = null
                    }
                }
            }
        }
    }


    val enqueue: (List<BatchItem>) -> Unit = { items ->
        val update = enqueueDownloads(dl, nextDlId, items, downloaded)
        if (update.added.isNotEmpty()) {
            error = null
            info = null
            nextDlId = update.nextId
            dl = update.entries
            runWorker()
        }
    }


    val playlistFor: (String) -> String? = { k -> if (k in importKeys) importTarget else null }


    val downloadResult: (Found) -> Unit = { f ->
        enqueue(listOf(BatchItem(f.url, f.title, f.artist, f, null, playlistFor(f.url))))
    }


    val retryEntry: (Long) -> Unit = { id ->
        setEntry(id) { it.copy(status = DlStatus.QUEUED, error = null) }
        runWorker()
    }

    val retryFailed: () -> Unit = {
        dl = retryFailedDownloads(dl)
        runWorker()
    }

    val dismissEntry: (Long) -> Unit = { id -> dl = dl.filterNot { it.id == id } }

    val clearFinished: () -> Unit = {
        dl = clearFinishedDownloads(dl)
    }

    // «Остановить всё»: загрузка обрывается сразу, список и прогресс сбрасываются в ноль
    val stopDownloads: () -> Unit = {
        val w = worker
        worker = null
        w?.cancel()
        dl = emptyList()
        activeProgress = 0f
    }
}
