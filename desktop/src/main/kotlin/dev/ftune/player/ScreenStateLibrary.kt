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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal abstract class ScreenStateLibrary(
    d: File, st: LibraryStore, pl: Player, sc: kotlinx.coroutines.CoroutineScope
) : ScreenStateCore(d, st, pl, sc) {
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

    // Добавление своих файлов (один или несколько); внутри открытого плейлиста — сразу в него
    val addOwnTracks: () -> Unit = {
        val picked = pickOpenFiles(tr("Выберите треки (можно несколько)"))
        if (picked.isNotEmpty()) {
            val group = activeGroup
            scope.launch {
                val res = withContext(Dispatchers.IO) { importAudioFiles(picked, dir) }
                if (group != null && res.bases.isNotEmpty()) store.addToGroup(group, res.bases)
                refreshLibrary()
                Toaster.show(res.summary())
            }
        }
    }

    // Файлы и папки, перетащенные в окно: то же добавление, что и по кнопке «Добавить треки»
    var dropActive by mutableStateOf(false)

    // Импорт ZIP по файлу; реализация задаётся ниже (ей нужны функции, объявленные позже)
    val zipImportHolder = arrayOfNulls<(File, String?) -> Unit>(1)

    val addDroppedFiles: (List<File>) -> Unit = { dropped ->
        val group = activeGroup
        val all = dropped.flatMap { f -> if (f.isDirectory) f.walkTopDown().filter { it.isFile }.toList() else listOf(f) }
        val (zips, others) = all.partition { it.extension.equals("zip", ignoreCase = true) }
        // ZIP, созданный экспортом, импортируется как через «Импорт ZIP»
        zips.forEach { zipImportHolder[0]?.invoke(it, group) }
        if (others.isNotEmpty() || zips.isEmpty()) {
            scope.launch {
                val res = withContext(Dispatchers.IO) { importAudioFiles(others, dir) }
                if (group != null && res.bases.isNotEmpty()) store.addToGroup(group, res.bases)
                refreshLibrary()
                Toaster.show(res.summary())
            }
        }
    }

    val onDropFiles: (List<File>) -> Unit get() = addDroppedFiles

    val dropTarget = object : DragAndDropTarget {
        override fun onEntered(event: DragAndDropEvent) {
            dropActive = true
        }

        override fun onExited(event: DragAndDropEvent) {
            dropActive = false
        }

        override fun onEnded(event: DragAndDropEvent) {
            dropActive = false
        }

        override fun onDrop(event: DragAndDropEvent): Boolean {
            dropActive = false
            val data = event.dragData() as? DragData.FilesList ?: return false
            val files = data.readFiles().map { s -> runCatching { File(java.net.URI(s)) }.getOrElse { File(s) } }
            if (files.isEmpty()) return false
            onDropFiles(files)
            return true
        }
    }

    // Применяет сохранённые настройки к интерфейсу и плееру (после импорта резервной копии)
    val applyStoredSettings: () -> Unit = {
        copyToMusic = store.copyToMusic
        trayOnClose = store.trayOnClose
        pulseOn = store.pulseEnabled
        Pulse.enabled = pulseOn
        Pulse.strength = store.pulseStrength
        Pulse.bounce = store.coverBounce
        Pulse.sensitivity = store.pulseSensitivity
        Pulse.vocal = store.pulseVocal
        AudioFx.restore(store.eqEnabled, store.eqGains, store.crossfadeEnabled, store.crossfadeSec, store.normalize)
        shuffle = store.shuffle
        queue.applyShuffle(shuffle)
        repeatMode = store.repeatMode
        queue.applyRepeat(repeatMode)
        player.volume = store.volume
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

    val pickImportFile: () -> Unit = {
        // окно выбора файла — вне потока интерфейса, как и при импорте ZIP
        scope.launch {
            val picked = withContext(Dispatchers.IO) { pickOpenFile(tr("Выберите файл M3U / JSON / CSV / TXT")) }
            if (picked == null) {
                Toaster.show(tr("Файл не выбран"))
            } else {
                destCallback = { target ->
                    scope.launch {
                        importing = true
                        error = null
                        try {
                            val imported = withContext(Dispatchers.IO) {
                                CollectionImporter.importText(picked.readText(), picked.name)
                            }
                            if (imported.isEmpty()) {
                                error = tr("В файле не найдено треков")
                                Toaster.show(error ?: "")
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
                            AppLog.error("Failed to import collection from ${picked.name}", e)
                            error = e.message ?: e.toString()
                            Toaster.show(error ?: "")
                        } finally { importing = false }
                    }
                }
            }
        }
    }


    val runExport: (File?, ExportFormat) -> Unit = { target, format ->
        if (target != null) {
            val snapshot = tracks
            scope.launch {
                exportBusy = true
                exportMsg = null
                try {
                    withContext(Dispatchers.IO) {
                        java.io.FileOutputStream(target).use { out ->
                            LibraryExport.write(format, out, snapshot, store, java.io.File(System.getProperty("user.home"), ".ftune/lyrics4"))
                        }
                    }
                    exportMsg = tr("Экспортировано треков: {0} ({1})", snapshot.size, format.name)
                } catch (e: Exception) {
                    exportMsg = tr("Ошибка экспорта: ") + (e.message ?: e.toString())
                }
                exportBusy = false
            }
        }
    }

    val runZipImport: (File, String?) -> Unit = { picked, target ->
        scope.launch {
            exportBusy = true
            importMsg = tr("Импорт…")
            try {
                val r = withContext(Dispatchers.IO) {
                    LibraryImport.importZip({ picked.inputStream() }, dir, store, java.io.File(System.getProperty("user.home"), ".ftune/lyrics4"))
                }
                if (target != null && r.bases.isNotEmpty()) {
                    store.addToGroup(target, r.bases.toList())
                }
                if (r.state?.settings == true) applyStoredSettings()
                refreshLibrary()
                importMsg = r.summaryText(target)
                Toaster.show(importMsg ?: "")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                AppLog.error("Failed to import ZIP library ${picked.name}", e)
                importMsg = tr("Ошибка импорта: ") + (e.message ?: e.toString())
                Toaster.show(importMsg ?: "")
            } finally {
                exportBusy = false
            }
        }
    }

    init {
    zipImportHolder[0] = runZipImport
    }

    val pickZipImport: () -> Unit = {
        // окно выбора файла — вне потока интерфейса, импорт стартует сразу после выбора (без промежуточного диалога);
        // плейлисты и история восстанавливаются из самого архива
        scope.launch {
            val picked = withContext(Dispatchers.IO) { pickOpenFile(tr("Выберите ZIP, созданный экспортом")) }
            if (picked == null) {
                Toaster.show(tr("Файл не выбран"))
            } else {
                Toaster.show(tr("Импорт…") + " " + picked.name)
                runZipImport(picked, null)
            }
        }
    }

    val launchExport: (ExportFormat) -> Unit = { f ->
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val name = "ftune_library_$day.${f.ext}"
        val target = pickSaveFile(tr("Экспорт библиотеки"), name)
        runExport(target?.withExtension(f.ext), f)
    }
}
