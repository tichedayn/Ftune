@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Побочные эффекты экрана (в том же порядке, как они шли внутри Screen()). */
@Composable
internal fun ScreenEffects(s: ScreenState) {
    with(s) {
        val sharedUrl = s.sharedUrl
        val onSharedConsumed = s.onSharedConsumed
        val resumeTick = s.resumeTick
        val failedNow = s.failedNow
        val shownTracks = s.shownTracks

        LaunchedEffect(tab) { if (tab == 1) tab = 0 else if (tab != 0) homeOpen = false }

        LaunchedEffect(homeOpen) {
            if (!homeOpen) {
                // сброс — только когда анимация возврата уже закончилась, иначе список под ней перестраивается
                delay(700)
                if (!homeOpen && tab == 0) { activeGroup = null; libSel = emptySet(); libQuery = "" }
            }
        }

        BackHandler(enabled = tab == 0 && homeOpen) { homeOpen = false }

        LaunchedEffect(dl) {
            val now = System.currentTimeMillis()
            lastDlActivity = now
            dlClock = now
            delay(121_000)
            dlClock = System.currentTimeMillis()
        }

        LaunchedEffect(player) {
            queue.shuffle = shuffle
            player.shuffleModeEnabled = false
            queue.applyRepeat(repeatMode)
        }

        // кнопки «перемешать» / «повтор» в уведомлении меняют режимы в сервисе — подтягиваем их в интерфейс
        LaunchedEffect(Unit) {
            PlaybackHub.modeTick.collect {
                shuffle = store.shuffle
                repeatMode = store.repeatMode
                queue.shuffle = shuffle
            }
        }

        LaunchedEffect(playingFrom) { store.lastSource = playingFrom }

        // Запоминаем текущий трек и позицию каждые несколько секунд (на случай, если приложение закроют аварийно)
        LaunchedEffect(player) {
            var savedId: String? = null
            var savedPos = -1L
            while (true) {
                delay(4_000)
                val item = player.currentMediaItem ?: continue
                val pos = player.currentPosition
                if (item.mediaId == savedId && kotlin.math.abs(pos - savedPos) < 1_000) continue
                savedId = item.mediaId
                savedPos = pos
                store.savePlayback(File(item.mediaId).nameWithoutExtension, pos)
            }
        }

        // При смене вкладки библиотека перечитывается в фоне (раньше это шло в потоке интерфейса: чтение папки
        // и всех .txt с исполнителями подвешивало переключение вкладок), а состояние меняется, только если что-то изменилось —
        // иначе весь список перекомпоновывался бы зря.
        LaunchedEffect(resumeTick, tab) {
            val snap = withContext(Dispatchers.IO) {
                val fresh = loadTracks(dir)
                if (dir.listFiles() != null) {
                    store.prune(fresh.map { it.file.nameWithoutExtension }.toSet())
                }
                LibrarySnapshot(fresh, store.downloadedKeys(), store.groups(), store.groupCovers(), store.history())
            }
            if (snap.tracks != tracks) tracks = snap.tracks
            if (snap.downloaded != downloaded) downloaded = snap.downloaded
            if (snap.groups != groups) groups = snap.groups
            if (snap.covers != groupCovers) groupCovers = snap.covers
            if (snap.history != history) history = snap.history
            pinned = store.pinned()
        }

        // Чиним длительность у скачанных HLS-треков (в заголовке там ~10 с); уже проверенные файлы пропускаются
        LaunchedEffect(tracks) {
            withContext(Dispatchers.IO) { tracks.forEach { Mp4Duration.repair(it.file) } }
        }

        // Своя обложка плейлиста (только у плейлистов); выбирается из галереи
        pickCoverLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val g = activeGroup
            if (uri != null && g != null) {
                scope.launch {
                    val err = withContext(Dispatchers.IO) {
                        try {
                            val f = copyUriToCache(ctx, uri) ?: throw IllegalStateException(tr("Не удалось открыть картинку"))
                            try { store.setGroupCover(g, f); null } finally { f.delete() }
                        } catch (e: Exception) {
                            e.message ?: e.toString()
                        }
                    }
                    groupCovers = store.groupCovers()
                    android.widget.Toast.makeText(ctx, err ?: tr("Обложка плейлиста изменена"), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }

        // Добавление своих файлов (один или несколько); внутри открытого плейлиста — сразу в него
        addOwnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                val group = activeGroup
                scope.launch {
                    val res = withContext(Dispatchers.IO) { importAudioUris(ctx, uris, dir) }
                    if (group != null && res.bases.isNotEmpty()) store.addToGroup(group, res.bases)
                    refreshLibrary()
                    android.widget.Toast.makeText(ctx, res.summary(), android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }

        // поиск по библиотеке сбрасывается, когда уходим с неё
        LaunchedEffect(tab, homeOpen) { if (!(tab == 1 || (tab == 0 && homeOpen))) libQuery = "" }
        LaunchedEffect(tab, searchSheet) { if (tab != 2 && !searchSheet) closeImportResult() }

        LaunchedEffect(tab) {
            if (prevTab == 2 && tab != 2 && !searchSheet) resetSearch()
            if (prevTab == 1 && tab != 1) libQuery = ""
            prevTab = tab
        }

        importFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                destCallback = { target ->
                    scope.launch {
                        importing = true
                        error = null
                        try {
                            val imported = withContext(Dispatchers.IO) {
                                val name = uri.lastPathSegment.orEmpty()
                                val content = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                                    ?: throw IllegalStateException(tr("Не удалось открыть файл"))
                                CollectionImporter.importText(content, name)
                            }
                            if (imported.isEmpty()) {
                                error = tr("В файле не найдено треков")
                                android.widget.Toast.makeText(ctx, error ?: "", android.widget.Toast.LENGTH_LONG).show()
                            }
                            results = imported
                            importTarget = target
                            importKeys = imported.map { it.url }.toSet()
                            importedPlaylist = emptyList()
                            nextPage = null
                            searchedQuery = ""
                            openSearch()
                            importDialog = false
                        } catch (e: Exception) {
                            AppLog.error("Failed to import collection from $uri", e)
                            error = e.message ?: e.toString()
                            android.widget.Toast.makeText(ctx, error ?: "", android.widget.Toast.LENGTH_LONG).show()
                        } finally { importing = false }
                    }
                }
            }
        }

        zipLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/zip")
        ) { runExport(it, ExportFormat.ZIP) }

        jsonLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json")
        ) { runExport(it, ExportFormat.JSON) }

        csvLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("text/csv")
        ) { runExport(it, ExportFormat.CSV) }

        zipImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                destCallback = { target ->
                    scope.launch {
                        exportBusy = true
                        importMsg = tr("Импорт…")
                        try {
                            val r = withContext(Dispatchers.IO) {
                                LibraryImport.importZip({
                                    ctx.contentResolver.openInputStream(uri)
                                        ?: throw IllegalStateException(tr("Не удалось открыть файл"))
                                }, dir, store, java.io.File(ctx.filesDir, "lyrics4"))
                            }
                            if (target != null && r.bases.isNotEmpty()) {
                                store.addToGroup(target, r.bases.toList())
                            }
                            refreshLibrary()
                            if (r.state?.settings == true) applyStoredSettings()
                            importMsg = r.summaryText(target)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            AppLog.error("Failed to import ZIP library $uri", e)
                            importMsg = tr("Ошибка импорта: ") + (e.message ?: e.toString())
                        } finally {
                            exportBusy = false
                        }
                    }
                }
            }
        }

        DisposableEffect(player) {
            val l = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                    currentId = item?.mediaId
                }

                // Запасной вариант: если плеер дошёл до конца очереди, а повтор включён — начинаем заново
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED && player.mediaItemCount > 0) {
                        when (repeatNow) {
                            REPEAT_ALL -> {
                                player.seekTo(0, 0L)
                                player.play()
                            }
                            REPEAT_ONE -> {
                                player.seekTo(player.currentMediaItemIndex, 0L)
                                player.play()
                            }
                        }
                    }
                }
            }
            player.addListener(l)
            onDispose { player.removeListener(l) }
        }

        // Запуск приложения: возвращаем трек и секунду, на которых остановились (на паузе, звук не включаем)
        LaunchedEffect(player) {
            if (player.currentMediaItem != null) return@LaunchedEffect
            val base = store.lastTrack ?: return@LaunchedEffect
            val src = store.lastSource
            val inGroup = src?.let { g -> groups[g]?.toSet() }
            var list = if (inGroup != null) tracks.filter { it.title in inGroup } else tracks
            var idx = list.indexOfFirst { it.title == base }
            if (idx < 0 && inGroup != null) {
                list = tracks
                idx = list.indexOfFirst { it.title == base }
                playingFrom = null
            }
            if (idx < 0) return@LaunchedEffect
            if (inGroup == null && src != null) playingFrom = null
            val items = withContext(Dispatchers.Default) { list.map { it.toItem() } }
            if (player.currentMediaItem != null) return@LaunchedEffect // пока готовили, пользователь уже что-то включил
            queue.restore(items, idx, store.lastPos)
            currentId = player.currentMediaItem?.mediaId
        }

        LaunchedEffect(sharedUrl) {
            if (sharedUrl != null) {
                url = sharedUrl
                openSearch()
                onSharedConsumed()
            }
        }

        LaunchedEffect(url) {
            val q = url.trim()
            if (q.length < 2 || q.startsWith("http")) {
                suggestions = emptyList()
                return@LaunchedEffect
            }
            delay(300)
            suggestions = withContext(Dispatchers.IO) { youtubeSuggestions(q) }
        }

        LaunchedEffect(currentId, isPlaying) {
            val id = currentId ?: return@LaunchedEffect
            if (!isPlaying || historyCountedId == id) return@LaunchedEffect
            delay(5_000)
            if (currentId == id && tracks.any { it.file.absolutePath == id }) {
                historyCountedId = id
                store.addHistory(File(id).nameWithoutExtension)
                history = store.history()
            }
        }

        LaunchedEffect(groups, activeGroup) {
            val g = activeGroup
            if (g != null && g !in groups) activeGroup = null
        }

        // Обложки первых строк списка готовим заранее, чтобы первое открытие библиотеки не декодировало их на ходу
        LaunchedEffect(shownTracks) {
            withContext(Dispatchers.IO) {
                for (t in shownTracks.take(40)) {
                    val f = t.cover ?: continue
                    val k = CoverCache.key(f, 192)
                    if (CoverCache.peek(k) == null) CoverCache.load(k, f, 192)
                }
            }
        }

        LaunchedEffect(nearEnd, nextPage, results.size) {
            if ((tab == 2 || searchSheet) && nearEnd && nextPage != null && results.isNotEmpty()) loadMore()
        }

        LaunchedEffect(failedNow) {
            if (failedNow > seenFailed) {
                val last = dl.lastOrNull { it.status == DlStatus.FAILED }
                android.widget.Toast.makeText(
                    ctx, tr("Не удалось скачать") + (last?.title?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            seenFailed = failedNow
        }
    }
}
