@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal abstract class ScreenStateLibrary(
    c: android.content.Context, d: File, st: LibraryStore, pl: Player, sc: kotlinx.coroutines.CoroutineScope, sv: ScreenSaved
) : ScreenStateCore(c, d, st, pl, sc, sv) {
    // Синхронизация с файлами: убирает отметки «скачано» и участие в плейлистах у пропавших файлов
    val refreshLibrary: () -> Unit = {
        val fresh = loadTracks(dir)
        if (dir.listFiles() != null) {
            store.prune(fresh.map { it.file.nameWithoutExtension }.toSet())
        }
        tracks = fresh
        downloaded = store.downloadedKeys()
        groups = store.groups()
        groupCovers = store.groupCovers()
        history = store.history()
        pinned = store.pinned()
    }

    val addOwnTracks: () -> Unit = { addOwnLauncher.launch(arrayOf("audio/*", "application/ogg")) }

    // Применяет сохранённые настройки к интерфейсу и плееру (после импорта резервной копии)
    val applyStoredSettings: () -> Unit = {
        setAppLanguage(store.language)
        AudioFx.restore(store.eqEnabled, store.eqGains, store.crossfadeEnabled, store.crossfadeSec, store.normalize)
        copyToMusic = store.copyToMusic
        shuffle = store.shuffle
        queue.applyShuffle(shuffle)
        repeatMode = store.repeatMode
        queue.applyRepeat(repeatMode)
        PlaybackHub.modesChanged()
        libSort = LibSort.fromId(store.librarySort)
        store.dark?.let { onSetDark(it) }
        onSetTheme(store.theme)
        onSetDynamicThemes(store.dynamicThemes)
    }


    // Результат импорта живёт, пока открыта вкладка «Поиск». Ушли с неё — закрываем.
    // Очередь загрузок не страдает: каждый элемент очереди уже хранит свой трек и плейлист.
    val closeImportResult: () -> Unit = {
        if (importKeys.isNotEmpty() || importedPlaylist.isNotEmpty()) {
            val keys = importKeys + importedPlaylist.map { it.sourceUrl }
            selected = selected - keys
            results = results.filter { it.url !in keys }
            importedPlaylist = emptyList()
            playlistMatches = emptyMap()
            importKeys = emptySet()
            importTarget = null
            if (results.isEmpty()) {
                nextPage = null
                searchedQuery = ""
            }
        }
    }

    // Закрыли выдвижной поиск — он сбрасывается целиком: запрос, результаты, подсказки, выбор
    // Прерывание идущего поиска; подставляется в ScreenStateSearch (он ниже по цепочке наследования)
    var cancelSearchHook: () -> Unit = {}

    val resetSearch: () -> Unit = {
        cancelSearchHook()
        closeImportResult()
        selected = selected - results.map { it.url }.toSet()
        url = ""
        results = emptyList()
        nextPage = null
        suggestions = emptyList()
        showSuggestions = false
        searchedQuery = ""
        searchEmpty = false
        error = null
        info = null
    }


    // Ушли с вкладки «Поиск» или «Библиотека» — запрос и выдача сбрасываются, как при закрытии выдвижного окна
    var prevTab by mutableIntStateOf(tab)

    val runExport: (Uri?, ExportFormat) -> Unit = { uri, format ->
        if (uri != null) {
            val snapshot = tracks
            scope.launch {
                exportBusy = true
                exportMsg = null
                try {
                    withContext(Dispatchers.IO) {
                        val out = ctx.contentResolver.openOutputStream(uri, "wt")
                            ?: throw IllegalStateException(tr("Не удалось открыть файл для записи"))
                        out.use { LibraryExport.write(format, it, snapshot, store, java.io.File(ctx.filesDir, "lyrics4")) }
                    }
                    exportMsg = tr("Экспортировано треков: {0} ({1})", snapshot.size, format.name)
                } catch (e: Exception) {
                    exportMsg = tr("Ошибка экспорта: ") + (e.message ?: e.toString())
                }
                exportBusy = false
            }
        }
    }

    val launchExport: (ExportFormat) -> Unit = { f ->
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val name = "ftune_library_$day.${f.ext}"
        when (f) {
            ExportFormat.ZIP -> zipLauncher.launch(name)
            ExportFormat.JSON -> jsonLauncher.launch(name)
            ExportFormat.CSV -> csvLauncher.launch(name)
        }
    }


    var currentId by mutableStateOf(player.currentMediaItem?.mediaId)
    var isPlaying by mutableStateOf(player.isPlaying)
}
