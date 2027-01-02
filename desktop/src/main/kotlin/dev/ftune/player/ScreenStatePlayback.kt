@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package dev.ftune.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.key
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.ExperimentalComposeUiApi
import java.io.File

internal abstract class ScreenStatePlayback(
    d: File, st: LibraryStore, pl: Player, sc: kotlinx.coroutines.CoroutineScope
) : ScreenStateLibrary(d, st, pl, sc) {
    var currentId by mutableStateOf(player.currentMediaItem?.mediaId)
    var isPlaying by mutableStateOf(player.isPlaying)

    // История: трек засчитывается, если он именно играет (а не просто выбран на паузе) дольше 5 секунд.
    // Трек, восстановленный после запуска, стоит на паузе и в историю сам не попадает.
    var historyCountedId by mutableStateOf<String?>(null)
    val current by derivedStateOf { tracks.find { it.file.absolutePath == currentId } }
    val isLink by derivedStateOf { url.trim().startsWith("http") }
    val busy by derivedStateOf { searching }

    val totalBytes by derivedStateOf {
        tracks.sumOf { it.file.length() }
    }

    val visibleTracks by derivedStateOf {
        tracksInGroup(tracks, groups, activeGroup)
    
    }

    // то, что реально показано в библиотеке: поиск + сортировка (по ним же строится очередь воспроизведения)
    val shownTracks by derivedStateOf {
        visibleLibraryTracks(tracks, groups, activeGroup, libQuery, libSort, history, pinned)
    
    }

    private suspend fun removeTracks(list: List<Track>) {
        // 1) отпускаем файлы в плеере, 2) убираем из очереди, 3) стираем (с повторами)
        withContext(Dispatchers.IO) { player.releaseFiles(list.map { it.file }) }
        for (t in list) queue.remove(t.file.absolutePath)
        val stuck = withContext(Dispatchers.IO) {
            val failed = ArrayList<File>()
            for (t in list) {
                val base = t.file.nameWithoutExtension
                if (!deleteFileReliably(t.file)) failed += t.file
                deleteFileReliably(coverFile(dir, base))
                deleteFileReliably(infoFile(dir, base))
                deleteFileReliably(File(AppPaths.systemMusicDir, t.file.name))
                DurationProbe.forget(t.file.absolutePath)
            }
            store.removeAll(list.map { it.file.nameWithoutExtension })
            if (failed.isNotEmpty()) PendingDelete.add(failed)
            failed
        }
        if (stuck.isNotEmpty()) {
            Toaster.show(tr("Файл занят другой программой, удалится при следующем запуске: {0}", stuck.first().name))
        }
        refreshLibrary()
    }

    val deleteTracks: (List<Track>) -> Unit = { list ->
        libSel = libSel - list.map { it.file.absolutePath }.toSet()
        scope.launch { removeTracks(list) }
    }

    // Полный сброс: настройки, плейлисты, история, отметки, запомненный трек; по желанию — и сами треки
    val resetAll: (Boolean) -> Unit = { wipeTracks ->
        scope.launch {
            Hotkeys.setGlobal(false)
            Hotkeys.resetDefaults()
            // сначала прерываем загрузки: иначе файл ляжет в папку уже после сброса
            worker?.cancel()
            worker = null
            dl = emptyList()
            // останавливаем воспроизведение и очищаем очередь
            if (player.mediaItemCount > 0) player.removeMediaItems(0, player.mediaItemCount)
            if (wipeTracks) {
                removeTracks(tracks)
                withContext(Dispatchers.IO) {
                    val leftovers: List<File> = dir.walkBottomUp().filter { it != dir }.toList() +
                        AppPaths.systemMusicDir.listFiles().orEmpty().filter { it.extension.lowercase() in AUDIO_EXT }
                    val stuck = ArrayList<File>()
                    for (file in leftovers) {
                        if (!deleteFileReliably(file) && file.isFile) stuck.add(file)
                    }
                    if (stuck.isNotEmpty()) PendingDelete.add(stuck)
                }
            }
            store.resetAll()
            applyStoredSettings()
            onSetDark(systemDark) // тема снова по системной
            onSetTheme("classic")
            onSetDynamicThemes(false)
            store.dark = null
            globalKeys = true
            Hotkeys.setGlobal(true)
            activeGroup = null
            playingFrom = null
            selected = emptySet()
            libSel = emptySet()
            expanded = false
            refreshLibrary()
            Toaster.show(if (wipeTracks) tr("Всё сброшено, треки удалены") else tr("Всё сброшено"))
        }
    }


    val playList: (List<Track>, Int) -> Unit = { list, start ->
        queue.shuffle = shuffle
        playingFrom = activeGroup
        queue.play(list.map { it.toItem() }, start)
    }

    val playPlaylist: (String?) -> Unit = { name ->
        val list = if (name == null) tracks
        else {
            val set = groups[name]?.toSet() ?: emptySet()
            tracks.filter { it.title in set }
        }
        if (list.isNotEmpty()) {
            if (currentId != null && playingFrom == name) {
                // эта подборка уже играет: кнопка работает как пауза / продолжить
                if (isPlaying) player.pause() else player.play()
            } else {
                playList(list, if (shuffle) list.indices.random() else 0)
                playingFrom = name
            }
        }
    }

    val toggleShuffle: () -> Unit = {
        shuffle = !shuffle
        store.shuffle = shuffle
        queue.applyShuffle(shuffle)
    }

    val cycleRepeat: () -> Unit = {
        repeatMode = (repeatMode + 1) % 3
        store.repeatMode = repeatMode
        queue.applyRepeat(repeatMode)
    }


    val pendingSel by derivedStateOf {
        selected.count { k ->
            k !in downloaded && (results.any { it.url == k } || importedPlaylist.any { it.sourceUrl == k })
        }
    }

    val toggleSel: (String) -> Unit = { k ->
        selected = if (k in selected) selected - k else selected + k
    }

    val entryByKey by derivedStateOf { dl.associateBy { it.key } }

    val statusOf: (String) -> RowStatus = { k ->
        when (entryByKey[k]?.status) {
            DlStatus.ACTIVE -> RowStatus.ACTIVE
            DlStatus.QUEUED -> RowStatus.QUEUED
            else -> when {
                k in downloaded -> RowStatus.DONE
                entryByKey[k]?.status == DlStatus.FAILED -> RowStatus.FAILED
                else -> RowStatus.NONE
            }
        }
    }
}
