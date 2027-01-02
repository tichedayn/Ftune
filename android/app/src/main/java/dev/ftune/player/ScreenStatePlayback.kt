@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal abstract class ScreenStatePlayback(
    c: android.content.Context, d: File, st: LibraryStore, pl: Player, sc: kotlinx.coroutines.CoroutineScope, sv: ScreenSaved
) : ScreenStateLibrary(c, d, st, pl, sc, sv) {
    val repeatNow: Int get() = repeatMode

    // История: трек засчитывается, если он именно играет (а не просто выбран на паузе) дольше 5 секунд.
    // Трек, восстановленный после запуска, стоит на паузе и в историю сам не попадает.
    var historyCountedId by mutableStateOf<String?>(null)

    val current by derivedStateOf {
        tracks.find { it.file.absolutePath == currentId }
    }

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

    val deleteTracks: (List<Track>) -> Unit = { list ->
        for (t in list) {
            queue.remove(t.file.absolutePath)
            t.file.delete()
            coverFile(dir, t.file.nameWithoutExtension).delete()
            infoFile(dir, t.file.nameWithoutExtension).delete()
            deleteMusicCopy(ctx, t.file.name)
        }
        store.removeAll(list.map { it.file.nameWithoutExtension })
        libSel = libSel - list.map { it.file.absolutePath }.toSet()
        refreshLibrary()
    }


    // Обложки для плеера готовятся в фоне: на большой библиотеке нажатие на трек больше не подвешивает интерфейс
    val playJob = arrayOfNulls<kotlinx.coroutines.Job>(1)

    val playList: (List<Track>, Int) -> Unit = { list, start ->
        queue.shuffle = shuffle
        playingFrom = activeGroup
        playJob[0]?.cancel()
        playJob[0] = scope.launch {
            val items = withContext(Dispatchers.Default) { list.map { it.toItem() } }
            queue.play(items, start)
        }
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


    // Полный сброс: настройки, плейлисты, история, отметки, запомненный трек; по желанию — и сами треки
    val resetAll: (Boolean) -> Unit = { wipeTracks ->
        if (player.mediaItemCount > 0) {
            player.pause()
            player.removeMediaItems(0, player.mediaItemCount)
        }
        // иначе идущая загрузка положит файл уже после сброса
        worker?.cancel()
        worker = null
        dl = emptyList()
        if (wipeTracks) {
            deleteTracks(tracks)
            dir.listFiles()?.forEach { it.deleteRecursively() }
            deleteMusicCopy(ctx, null)
        }
        store.resetAll()
        applyStoredSettings()
        onSetDark(systemDark) // тема снова по системной
        onSetTheme("classic")
        onSetDynamicThemes(false)
        store.dark = null
        activeGroup = null
        playingFrom = null
        selected = emptySet()
        libSel = emptySet()
        libQuery = ""
        expanded = false
        refreshLibrary()
        android.widget.Toast.makeText(
            ctx, if (wipeTracks) tr("Всё сброшено, треки удалены") else tr("Всё сброшено"), android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    val toggleShuffle: () -> Unit = {
        shuffle = !shuffle
        store.shuffle = shuffle
        queue.applyShuffle(shuffle)
        PlaybackHub.modesChanged()
    }

    val cycleRepeat: () -> Unit = {
        repeatMode = (repeatMode + 1) % 3
        store.repeatMode = repeatMode
        queue.applyRepeat(repeatMode)
        PlaybackHub.modesChanged()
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
