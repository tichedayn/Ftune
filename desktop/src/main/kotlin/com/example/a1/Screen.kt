package com.example.a1

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.a1.importer.PlaylistImportManager
import com.example.a1.importer.PlaylistExtractor
import com.example.a1.importer.YandexMusicExtractor
import com.example.a1.importer.PlaylistTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Page
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ====================== Интерфейс ======================

@Composable
fun Cover(file: File?, modifier: Modifier, corner: Dp = 12.dp, iconSize: Dp = 28.dp) {
    val bmp by produceState<ImageBitmap?>(null, file?.absolutePath, file?.lastModified()) {
        value = withContext(Dispatchers.IO) {
            try {
                if (file != null && file.exists()) decodeImage(file.readBytes()) else null
            } catch (e: Exception) {
                null
            }
        }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        if (b != null) {
            Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(
                Icons.Rounded.MusicNote, null,
                Modifier.size(iconSize),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun Screen(
    dir: File,
    store: LibraryStore,
    player: Player,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    onSetDark: (Boolean) -> Unit,
    sharedUrl: String?,
    onSharedConsumed: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var tracks by remember { mutableStateOf(loadTracks(dir)) }
    var copyToMusic by remember { mutableStateOf(store.copyToMusic) }
    var downloaded by remember { mutableStateOf(store.downloadedKeys()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var exportBusy by remember { mutableStateOf(false) }
    var exportMsg by remember { mutableStateOf<String?>(null) }
    var importMsg by remember { mutableStateOf<String?>(null) }
    // «группы» в коде — это плейлисты в интерфейсе
    var groups by remember { mutableStateOf(store.groups()) }
    var activeGroup by remember { mutableStateOf<String?>(null) }
    var libSel by remember { mutableStateOf<Set<String>>(emptySet()) }
    var libQuery by remember { mutableStateOf("") }
    var libSort by remember { mutableStateOf(LibSort.fromId(store.librarySort)) }
    var history by remember { mutableStateOf(store.history()) }
    var editTarget by remember { mutableStateOf<Track?>(null) }
    var groupTargets by remember { mutableStateOf<List<String>>(emptyList()) }
    var newGroupName by remember { mutableStateOf("") }
    var confirmDeleteSel by remember { mutableStateOf(false) }
    var renameGroupDialog by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var deleteGroupDialog by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Track?>(null) }
    var results by remember { mutableStateOf<List<Found>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    // 0 — Главная, 1 — Библиотека, 2 — Поиск, 3 — Настройки, 4 — История
    var tab by remember { mutableIntStateOf(0) }
    var kind by remember { mutableStateOf(SearchKind.MUSIC) }
    var nextPage by remember { mutableStateOf<Page?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var searchedQuery by remember { mutableStateOf("") }
    var searchedKind by remember { mutableStateOf(SearchKind.MUSIC) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var showSuggestions by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var importedPlaylist by remember {
        mutableStateOf<List<PlaylistTrack>>(emptyList())
    }

    var playlistMatches by remember {
        mutableStateOf<Map<Int, List<Found>>>(emptyMap())
    }

    val playlistManager = remember {
        PlaylistImportManager()
    }
    var importDialog by remember { mutableStateOf(false) }
    var importUrl by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }

    // Загрузки: очередь, статусы, ошибки (показываются на главном экране)
    var dl by remember { mutableStateOf<List<DlEntry>>(emptyList()) }
    var activeProgress by remember { mutableFloatStateOf(0f) }
    var worker by remember { mutableStateOf<Job?>(null) }
    var nextDlId by remember { mutableLongStateOf(1L) }
    var dlOpen by remember { mutableStateOf(false) }
    var lastDlActivity by remember { mutableLongStateOf(0L) }
    var dlClock by remember { mutableLongStateOf(0L) }
    LaunchedEffect(dl) {
        val now = System.currentTimeMillis()
        lastDlActivity = now
        dlClock = now
        delay(121_000)
        dlClock = System.currentTimeMillis()
    }

    // Куда импортируем: null — в библиотеку, иначе имя плейлиста
    var importTarget by remember { mutableStateOf<String?>(null) }
    var importKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var destCallback by remember { mutableStateOf<((String?) -> Unit)?>(null) }

    // Воспроизведение
    var shuffle by remember { mutableStateOf(store.shuffle) }
    var trayOnClose by remember { mutableStateOf(store.trayOnClose) }
    var globalKeys by remember { mutableStateOf(store.globalHotkeys) }
    var repeatMode by remember { mutableIntStateOf(store.repeatMode) }
    var playingFrom by remember { mutableStateOf<String?>(null) }
    val queue: QueueManager = remember(player) { QueueManager(player) }
    LaunchedEffect(player) {
        queue.shuffle = shuffle
        player.shuffleModeEnabled = shuffle
        player.volume = store.volume
        queue.applyRepeat(repeatMode)
    }

    // Синхронизация с файлами: убирает отметки «скачано» и участие в плейлистах у пропавших файлов
    val refreshLibrary: () -> Unit = {
        val fresh = loadTracks(dir)
        if (dir.listFiles() != null) {
            store.prune(fresh.map { it.file.nameWithoutExtension }.toSet())
        }
        tracks = fresh
        downloaded = store.downloadedKeys()
        groups = store.groups()
        history = store.history()
    }
    // Добавление своих файлов (один или несколько); внутри открытого плейлиста — сразу в него
    val addOwnTracks: () -> Unit = {
        val picked = pickOpenFiles("Выберите треки (можно несколько)")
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
    // Применяет сохранённые настройки к интерфейсу и плееру (после импорта резервной копии)
    val applyStoredSettings: () -> Unit = {
        copyToMusic = store.copyToMusic
        trayOnClose = store.trayOnClose
        shuffle = store.shuffle
        queue.applyShuffle(shuffle)
        repeatMode = store.repeatMode
        queue.applyRepeat(repeatMode)
        player.volume = store.volume
        libSort = LibSort.fromId(store.librarySort)
        store.dark?.let { onSetDark(it) }
    }
    // Аналог onResume на Android: сверяемся с файлами, когда окно снова в фокусе
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused, tab) { if (windowFocused) refreshLibrary() }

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
    LaunchedEffect(tab) { if (tab != 2) closeImportResult() }

    val pickImportFile: () -> Unit = {
        val picked = pickOpenFile("Выберите файл M3U / JSON / CSV / TXT")
        if (picked != null) {
            destCallback = { target ->
                scope.launch {
                    importing = true
                    error = null
                    try {
                        val imported = withContext(Dispatchers.IO) {
                            val name = picked.name
                            val content = picked.readText()
                            CollectionImporter.importText(content, name)
                        }
                        if (imported.isEmpty()) error = "В файле не найдено треков"
                        results = imported
                        importTarget = target
                        importKeys = imported.map { it.url }.toSet()
                        importedPlaylist = emptyList()
                        nextPage = null
                        searchedQuery = ""
                        tab = 2
                        importDialog = false
                    } catch (e: Exception) {
                        error = e.message ?: e.toString()
                    } finally { importing = false }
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
                            LibraryExport.write(format, out, snapshot, store)
                        }
                    }
                    exportMsg = "Экспортировано треков: ${snapshot.size} (${format.name})"
                } catch (e: Exception) {
                    exportMsg = "Ошибка экспорта: " + (e.message ?: e.toString())
                }
                exportBusy = false
            }
        }
    }
    val pickZipImport: () -> Unit = {
        val picked = pickOpenFile("Выберите ZIP, созданный экспортом")
        if (picked != null) {
            destCallback = { target ->
                scope.launch {
                    exportBusy = true
                    importMsg = null
                    try {
                        val r = withContext(Dispatchers.IO) {
                            picked.inputStream().use { input ->
                                LibraryImport.importZip(input, dir, store)
                            }
                        }
                        if (target != null && r.bases.isNotEmpty()) {
                            store.addToGroup(target, r.bases.toList())
                        }
                        if (r.state?.settings == true) applyStoredSettings()
                        refreshLibrary()
                        importMsg = "Импортировано треков: ${r.imported}" +
                                (if (r.skipped > 0) ", уже были: ${r.skipped}" else "") +
                                (if (r.groupsRestored > 0) ", плейлистов восстановлено: ${r.groupsRestored}" else "") +
                                (if (target != null) ". Добавлено в плейлист «$target»" else ". Добавлено в библиотеку") +
                                (if (r.state?.settings == true) ". Настройки, плейлисты и история восстановлены" else "")
                    } catch (e: Exception) {
                        importMsg = "Ошибка импорта: " + (e.message ?: e.toString())
                    }
                    exportBusy = false
                }
            }
        }
    }
    val launchExport: (ExportFormat) -> Unit = { f ->
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val name = "tubeaudio_library_$day.${f.ext}"
        val target = pickSaveFile("Экспорт библиотеки", name)
        runExport(target?.withExtension(f.ext), f)
    }

    var currentId by remember { mutableStateOf(player.currentMediaItem?.mediaId) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                currentId = item?.mediaId
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }

    // История: трек засчитывается, если играет дольше 5 секунд
    LaunchedEffect(currentId) {
        val id = currentId ?: return@LaunchedEffect
        delay(5_000)
        if (currentId == id && tracks.any { it.file.absolutePath == id }) {
            store.addHistory(File(id).nameWithoutExtension)
            history = store.history()
        }
    }

    LaunchedEffect(sharedUrl) {
        if (sharedUrl != null) {
            url = sharedUrl
            tab = 2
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

    val current = tracks.find { it.file.absolutePath == currentId }
    val isLink = url.trim().startsWith("http")
    val busy = searching
    val totalBytes = remember(tracks) { tracks.sumOf { it.file.length() } }
    val visibleTracks = remember(tracks, groups, activeGroup) {
        val g = activeGroup
        if (g == null) tracks
        else {
            val set = groups[g]?.toSet() ?: emptySet()
            tracks.filter { it.title in set }
        }
    }
    LaunchedEffect(groups, activeGroup) {
        val g = activeGroup
        if (g != null && g !in groups) activeGroup = null
    }
    // то, что реально показано в библиотеке: поиск + сортировка (по ним же строится очередь воспроизведения)
    val shownTracks = remember(visibleTracks, libQuery, libSort, history) {
        sortTracks(filterTracks(visibleTracks, libQuery), libSort, history)
    }
    val deleteTracks: (List<Track>) -> Unit = { list ->
        libSel = libSel - list.map { it.file.absolutePath }.toSet()
        scope.launch {
            // 1) отпускаем файлы в плеере, 2) убираем из очереди, 3) стираем (с повторами)
            withContext(Dispatchers.IO) { player.releaseFiles(list.map { it.file }) }
            for (t in list) queue.remove(t.file.absolutePath)
            val stuck = withContext(Dispatchers.IO) {
                val failed = ArrayList<File>()
                for (t in list) {
                    val base = t.file.nameWithoutExtension
                    if (!deleteFileReliably(t.file)) failed += t.file
                    deleteFileReliably(File(dir, "$base.jpg"))
                    deleteFileReliably(File(dir, "$base.txt"))
                    DurationProbe.forget(t.file.absolutePath)
                    store.remove(base)
                }
                if (failed.isNotEmpty()) PendingDelete.add(failed)
                failed
            }
            if (stuck.isNotEmpty()) {
                Toaster.show("Файл занят другой программой, удалится при следующем запуске: ${stuck.first().name}")
            }
            refreshLibrary()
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
            playList(list, if (shuffle) list.indices.random() else 0)
            playingFrom = name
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

    val pendingSel = selected.count { k ->
        k !in downloaded && (results.any { it.url == k } || importedPlaylist.any { it.sourceUrl == k })
    }
    val toggleSel: (String) -> Unit = { k ->
        selected = if (k in selected) selected - k else selected + k
    }
    val entryByKey = dl.associateBy { it.key }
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

    // Общая часть скачивания: файл, метаданные плейлиста, копия в «Музыку», запись в хранилище.
    val downloadCore: suspend (String, PlaylistTrack?, List<String>, String?) -> File = { u, originalTrack, keys, query ->
        withContext(Dispatchers.IO) {
            var last = -1
            val (downloadedFile, usedUrl) = downloadWithFallback(u, query, dir) { p ->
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
                    e.printStackTrace()
                }
            }
            store.record(file.nameWithoutExtension, usedUrl, listOf(u, usedUrl) + keys)
            file
        }
    }

    val setEntry: (Long, (DlEntry) -> DlEntry) -> Unit = { id, change ->
        dl = dl.map { e -> if (e.id == id) change(e) else e }
    }

    // Один рабочий проходит очередь по порядку; добавлять в неё можно в любой момент.
    val runWorker: () -> Unit = {
        if (worker == null) {
            worker = scope.launch {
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
                            } ?: throw Exception("Аудио не найдено: ${e.title}")
                            val q = listOf(
                                item.track?.title ?: item.found?.title ?: "",
                                item.track?.artist ?: item.found?.artist ?: ""
                            ).filter { it.isNotBlank() && !it.startsWith("http") }.joinToString(" ")
                            val keys = listOfNotNull(item.key, item.found?.url)
                            val saved = downloadCore(target, item.track, keys, q.ifBlank { null })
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
                            setEntry(e.id) {
                                it.copy(status = DlStatus.FAILED, error = ex.message ?: ex.toString())
                            }
                        }
                    }
                } finally {
                    // При остановке: недокачанное убираем, а то, что успело сохраниться, считаем готовым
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

    val enqueue: (List<BatchItem>) -> Unit = { items ->
        val fresh = items.distinctBy { it.key }.filter { b ->
            b.key !in downloaded && dl.none { e ->
                e.key == b.key && (e.status == DlStatus.QUEUED || e.status == DlStatus.ACTIVE)
            }
        }
        if (fresh.isNotEmpty()) {
            error = null
            info = null
            var id = nextDlId
            val added = ArrayList<DlEntry>()
            for (b in fresh) {
                added += DlEntry(id, b, b.label, b.artist, DlStatus.QUEUED)
                id++
            }
            nextDlId = id
            dl = dl.filter { e -> fresh.none { b -> b.key == e.key } } + added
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
    val dismissEntry: (Long) -> Unit = { id -> dl = dl.filter { it.id != id } }
    val clearFinished: () -> Unit = {
        dl = dl.filter { it.status == DlStatus.QUEUED || it.status == DlStatus.ACTIVE }
    }
    val stopDownloads: () -> Unit = { worker?.cancel() }

    val runSearch: (String, SearchKind) -> Unit = { q, k ->
        scope.launch {
            searching = true
            error = null
            info = null
            showSuggestions = false
            try {
                val page = withContext(Dispatchers.IO) { searchYouTube(q, k) }
                results = page.items
                nextPage = page.next
                searchedQuery = q
                searchedKind = k
                importedPlaylist = emptyList()
                importKeys = emptySet()
                importTarget = null
                if (results.isEmpty()) error = "Ничего не найдено"
            } catch (e: Exception) {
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
            tab = 2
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
            scope.launch {
                loadingMore = true
                try {
                    val more = withContext(Dispatchers.IO) {
                        searchYouTube(searchedQuery, searchedKind, page)
                    }
                    results = (results + more.items).distinctBy { it.url }
                    nextPage = more.next
                } catch (e: Exception) {
                    error = e.message ?: e.toString()
                }
                loadingMore = false
            }
        }
    }

    val importPlaylistRun: (String?) -> Unit = { target ->
        val playlistUrl = url.trim()

        scope.launch {
            searching = true
            error = null

            try {
                val imported = withContext(Dispatchers.IO) {
                    playlistManager.importPlaylist(playlistUrl)
                }

                // Ушли с вкладки «Поиск», пока шла загрузка: результат уже никому не нужен
                if (tab == 2) {
                    importedPlaylist = imported
                    playlistMatches = emptyMap()
                    importTarget = target
                    importKeys = imported.map { it.sourceUrl }.toSet()

                    if (imported.isEmpty()) {
                        error = "Плейлист пуст"
                    } else {
                        url = ""
                    }
                }

            } catch (e: Exception) {
                error = e.message ?: "Ошибка импорта"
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
            scope.launch {
                searching = true
                error = null

                try {
                    val found = withContext(Dispatchers.IO) {
                        playlistManager.findAudio(track)
                    }

                    playlistMatches = playlistMatches + (index to found)

                    if (found.isEmpty()) {
                        error = "Аудио не найдено"
                    }

                } catch (e: Exception) {
                    error = e.message ?: "Ошибка поиска"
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

    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val li = listState.layoutInfo
            val last = li.visibleItemsInfo.lastOrNull()?.index ?: 0
            li.totalItemsCount > 0 && last >= li.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, nextPage, results.size) {
        if (tab == 2 && nearEnd && nextPage != null && results.isNotEmpty()) loadMore()
    }

    val activeEntry = dl.firstOrNull { it.status == DlStatus.ACTIVE }
    val queuedCount = dl.count { it.status == DlStatus.QUEUED }

    // Esc — аналог системной кнопки «назад» на Android
    SideEffect {
        BackHost.handler = {
            when {
                expanded -> { expanded = false; true }
                dlOpen -> { dlOpen = false; true }
                tab == 1 && libSel.isNotEmpty() -> { libSel = emptySet(); true }
                else -> false
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
        // Вкладки слева: рейка по центру по высоте, плеер остаётся на всю ширину внизу
        NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)) {
            Spacer(Modifier.weight(1f))
            RailTab(tab == 0, Icons.Rounded.Home, "Главная") { tab = 0 }
            RailTab(tab == 1, Icons.Rounded.LibraryMusic, "Библиотека") { tab = 1 }
            RailTab(tab == 2, Icons.Rounded.Search, "Поиск") { tab = 2 }
            RailTab(tab == 4, Icons.Rounded.History, "История") { tab = 4 }
            RailTab(tab == 3, Icons.Rounded.Settings, "Настройки") { tab = 3 }
            Spacer(Modifier.weight(1f))
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    when (tab) {
                        0 -> "Главная"
                        1 -> "Библиотека"
                        2 -> "Поиск"
                        3 -> "Настройки"
                        else -> "История"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                // Кнопка загрузок видна, пока что-то качается, есть ошибки или недавно что-то менялось
                val dlVisible = dl.any { it.status != DlStatus.DONE } ||
                        (dl.isNotEmpty() && dlClock - lastDlActivity < 120_000)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (tab == 1) {
                        TextButton(onClick = addOwnTracks) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Добавить треки")
                        }
                    }
                    if (dlVisible) {
                        val liveCount = dl.count { it.status == DlStatus.ACTIVE || it.status == DlStatus.QUEUED }
                        val failedCount = dl.count { it.status == DlStatus.FAILED }
                        IconButton(onClick = { dlOpen = true }) {
                            BadgedBox(badge = {
                                if (liveCount > 0) Badge { Text("$liveCount") }
                                else if (failedCount > 0) Badge { Text("!") }
                            }) {
                                Icon(Icons.Rounded.Download, "Загрузки")
                            }
                        }
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }
                }
            }

            // Короткий статус: скачивание (на главной его заменяет окно загрузок), сообщения, ошибки
            val showDl = activeEntry != null
            if (showDl || importing || info != null || error != null) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                    if (showDl && activeEntry != null) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Скачивание: ${activeEntry.title} · ${activeProgress.toInt()}%" +
                                        (if (queuedCount > 0) " · в очереди $queuedCount" else ""),
                                Modifier.weight(1f).clickable { dlOpen = true },
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextButton(onClick = stopDownloads) { Text("Остановить") }
                        }
                        LinearProgressIndicator(
                            progress = { (activeProgress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
                    info?.let {
                        Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    }
                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                }
            }

            if (tab == 0) {
                // ========================= Вкладка «Главная» =========================
                HomeTab(
                    modifier = Modifier.weight(1f),
                    tracks = tracks,
                    playlists = groups,
                    onOpenPlaylist = { name ->
                        activeGroup = name
                        libSel = emptySet()
                        tab = 1
                    },
                    onPlayPlaylist = playPlaylist,
                    onCreatePlaylist = { name ->
                        store.addToGroup(name, emptyList())
                        groups = store.groups()
                    }
                )
            } else if (tab == 1) {
                // ======================= Вкладка «Библиотека» =======================
                if (libSel.isNotEmpty()) {
                    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { libSel = emptySet() }) {
                                Icon(Icons.Rounded.Close, "Отмена")
                            }
                            Text(
                                "Выбрано: ${libSel.size}",
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium
                            )
                            IconButton(onClick = {
                                libSel = shownTracks.map { it.file.absolutePath }.toSet()
                            }) { Icon(Icons.Rounded.SelectAll, "Выбрать все") }
                            IconButton(onClick = {
                                newGroupName = ""
                                groupTargets = tracks.filter { it.file.absolutePath in libSel }.map { it.title }
                            }) { Icon(Icons.Rounded.CreateNewFolder, "В плейлист") }
                            activeGroup?.let { g ->
                                TextButton(onClick = {
                                    store.removeFromGroup(
                                        g,
                                        tracks.filter { it.file.absolutePath in libSel }.map { it.title }
                                    )
                                    groups = store.groups()
                                    libSel = emptySet()
                                }) { Text("Из плейлиста") }
                            }
                            IconButton(onClick = { confirmDeleteSel = true }) {
                                Icon(Icons.Rounded.Delete, "Удалить")
                            }
                        }
                    }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val wide = maxWidth >= 640.dp
                val trackList: @Composable (Modifier) -> Unit = { listMod ->
                LazyColumn(listMod, contentPadding = PaddingValues(bottom = 8.dp)) {
                    if (groups.isNotEmpty()) {
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item {
                                    FilterChip(
                                        selected = activeGroup == null,
                                        onClick = { activeGroup = null },
                                        label = { Text("Все · ${tracks.size}") }
                                    )
                                }
                                items(groups.keys.toList()) { g ->
                                    FilterChip(
                                        selected = activeGroup == g,
                                        onClick = { activeGroup = g },
                                        label = { Text("$g · ${groups[g]?.size ?: 0}") }
                                    )
                                }
                            }
                        }
                    }
                    item {
                        var sortMenu by remember { mutableStateOf(false) }
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = libQuery,
                                onValueChange = { libQuery = it },
                                placeholder = { Text("Поиск по названию и исполнителю") },
                                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                trailingIcon = {
                                    if (libQuery.isNotEmpty()) {
                                        IconButton(onClick = { libQuery = "" }) {
                                            Icon(Icons.Rounded.Close, "Очистить")
                                        }
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.trackTextFocus().weight(1f)
                            )
                            Box {
                                IconButton(onClick = { sortMenu = true }) {
                                    Icon(Icons.Rounded.Sort, "Сортировка")
                                }
                                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                    LibSort.values().forEach { opt ->
                                        DropdownMenuItem(
                                            text = { Text(opt.label) },
                                            leadingIcon = {
                                                if (opt == libSort) Icon(Icons.Rounded.Check, null)
                                                else Spacer(Modifier.size(24.dp))
                                            },
                                            onClick = {
                                                libSort = opt
                                                store.librarySort = opt.id
                                                sortMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            "Сортировка: ${libSort.label}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 20.dp, top = 2.dp)
                        )
                    }
                    if (!wide) item {
                        val g = activeGroup
                        var groupMenu by remember { mutableStateOf(false) }
                        Row(
                            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                (g ?: "Все треки") + (if (libQuery.isNotBlank()) " · ${shownTracks.size} из ${visibleTracks.size}" else " · ${visibleTracks.size}"),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                            if (g != null) {
                                Box {
                                    IconButton(onClick = { groupMenu = true }) {
                                        Icon(Icons.Rounded.MoreVert, "Плейлист")
                                    }
                                    DropdownMenu(expanded = groupMenu, onDismissRequest = { groupMenu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Переименовать") },
                                            onClick = {
                                                groupMenu = false
                                                renameText = g
                                                renameGroupDialog = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Удалить плейлист") },
                                            onClick = {
                                                groupMenu = false
                                                deleteGroupDialog = true
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (shownTracks.isEmpty()) {
                        item {
                            Column(Modifier.padding(horizontal = 20.dp)) {
                                if (libQuery.isNotBlank()) {
                                    Text(
                                        "Ничего не найдено по запросу «${libQuery.trim()}»",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(onClick = { libQuery = "" }) { Text("Сбросить поиск") }
                                } else if (activeGroup == null) {
                                    Text(
                                        "Пока пусто. Найди музыку во вкладке «Поиск» или вставь ссылку.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(onClick = { tab = 2 }) { Text("Перейти к поиску") }
                                } else {
                                    Text(
                                        "В плейлисте пока нет треков. Зажмите трек в библиотеке, чтобы выбрать и добавить.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    items(shownTracks, key = { it.file.absolutePath }) { t ->
                        val path = t.file.absolutePath
                        TrackRow(
                            track = t,
                            isCurrent = path == currentId,
                            isPlaying = isPlaying,
                            selectionMode = libSel.isNotEmpty(),
                            checked = path in libSel,
                            onClick = {
                                if (libSel.isNotEmpty()) {
                                    libSel = if (path in libSel) libSel - path else libSel + path
                                } else {
                                    playList(shownTracks, shownTracks.indexOf(t))
                                }
                            },
                            onLongClick = { libSel = libSel + path },
                            onPlayNext = {
                                queue.playNext(t.toItem())
                                Toaster.show("Играть следующим: ${t.title}")
                            },
                            onAddToGroup = {
                                newGroupName = ""
                                groupTargets = listOf(t.title)
                            },
                            onEdit = { editTarget = t },
                            onDelete = { toDelete = t }
                        )
                    }
                }
                }
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        LibraryInfoPane(
                            modifier = Modifier.fillMaxHeight(),
                            title = activeGroup ?: "Все треки",
                            subtitle = if (activeGroup == null) "Ваша библиотека" else "Плейлист",
                            count = visibleTracks.size,
                            covers = rememberRandomCovers(visibleTracks),
                            canPlay = shownTracks.isNotEmpty(),
                            onShuffle = {
                                if (!shuffle) toggleShuffle()
                                playList(shownTracks, shownTracks.indices.random())
                            },
                            onPlay = {
                                if (shuffle) toggleShuffle()
                                playList(shownTracks, 0)
                            },
                            onBack = if (activeGroup != null) ({ activeGroup = null; libSel = emptySet() }) else null,
                            onRename = activeGroup?.let { g -> { renameText = g; renameGroupDialog = true } },
                            onDelete = activeGroup?.let { { deleteGroupDialog = true } }
                        )
                        trackList(Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    trackList(Modifier.fillMaxSize())
                }
                }
            } else if (tab == 2) {
                // ========================= Вкладка «Поиск» =========================
                LazyColumn(
                    Modifier.weight(1f),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            OutlinedTextField(
                                value = url,
                                onValueChange = {
                                    url = it
                                    showSuggestions = true
                                },
                                label = { Text("Название песни или ссылка") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    if (url.isNotBlank() && !busy) action()
                                }),
                                // На ПК Enter в однострочном поле не всегда вызывает onSearch — ловим сами
                                modifier = Modifier.trackTextFocus().fillMaxWidth().onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown &&
                                        (ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                    ) {
                                        if (url.isNotBlank() && !busy) action()
                                        true
                                    } else false
                                },
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (url.isNotEmpty()) {
                                            IconButton(onClick = {
                                                url = ""
                                                suggestions = emptyList()
                                            }) { Icon(Icons.Rounded.Close, "Очистить") }
                                        }
                                        IconButton(
                                            enabled = url.isNotBlank() && !busy,
                                            onClick = action
                                        ) {
                                            Icon(
                                                if (isLink) Icons.Rounded.Download else Icons.Rounded.Search,
                                                if (isLink) "Скачать" else "Найти"
                                            )
                                        }
                                    }
                                }
                            )

                            if (!isLink) {
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SearchKind.values().forEach { k ->
                                        FilterChip(
                                            selected = kind == k,
                                            onClick = {
                                                if (kind != k) {
                                                    kind = k
                                                    if (url.isNotBlank() && !busy) runSearch(url.trim(), k)
                                                }
                                            },
                                            label = { Text(k.label) }
                                        )
                                    }
                                }
                            }

                            if (PlaylistExtractor.supports(url)) {
                                OutlinedButton(
                                    onClick = importPlaylist,
                                    enabled = url.isNotBlank() && !busy,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.Download, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Импортировать плейлист")
                                }
                            }
                            if (searching) {
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                        }
                    }

                    // Подсказки при наборе
                    if (showSuggestions && !isLink && !searching && suggestions.isNotEmpty()) {
                        items(suggestions, key = { "s_$it" }) { s ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable(enabled = !busy) {
                                        url = s
                                        runSearch(s, kind)
                                    }
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Search, null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(16.dp))
                                Text(s, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    if (importedPlaylist.isNotEmpty()) {
                        item(key = "playlist_banner") {
                            Text(
                                "Импорт → " + (importTarget?.let { "плейлист «$it»" } ?: "библиотека") +
                                        ". Выберите треки и нажмите «Скачать».",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                            )
                        }
                        item {
                            val selectable = importedPlaylist.map { it.sourceUrl }.filter { it !in downloaded }
                            val allSel = selectable.isNotEmpty() && selectable.all { it in selected }
                            val doneN = importedPlaylist.count { it.sourceUrl in downloaded }
                            Row(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Плейлист · ${importedPlaylist.size}" +
                                            (if (doneN > 0) " (скачано $doneN)" else ""),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                TextButton(
                                    enabled = selectable.isNotEmpty(),
                                    onClick = {
                                        selected = if (allSel) selected - selectable.toSet()
                                        else selected + selectable
                                    }
                                ) { Text(if (allSel) "Снять" else "Выбрать все") }
                            }
                        }

                        items(
                            importedPlaylist.indices.toList(),
                            key = { "playlist_$it" }
                        ) { index ->
                            val track = importedPlaylist[index]
                            Column(
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusSlot(
                                        status = statusOf(track.sourceUrl),
                                        selected = track.sourceUrl in selected,
                                        onToggle = { toggleSel(track.sourceUrl) },
                                        enabled = true
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    AsyncImage(
                                        model = track.artworkUrl,
                                        contentDescription = null,
                                        modifier = Modifier.size(52.dp)
                                            .clip(RoundedCornerShape(8.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            track.title,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            track.artist,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (statusOf(track.sourceUrl) != RowStatus.DONE) {
                                        TextButton(
                                            enabled = !busy,
                                            onClick = { findPlaylistAudio(index) }
                                        ) { Text("Найти аудио") }
                                    }
                                }
                                if (statusOf(track.sourceUrl) != RowStatus.DONE) playlistMatches[index]?.forEach { candidate ->
                                    ResultRow(
                                        f = candidate,
                                        enabled = !busy,
                                        onClick = {
                                            enqueue(
                                                listOf(
                                                    BatchItem(
                                                        track.sourceUrl, track.title, track.artist,
                                                        candidate, track, playlistFor(track.sourceUrl)
                                                    )
                                                )
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (results.isNotEmpty()) {
                        if (importKeys.isNotEmpty() && results.any { it.url in importKeys }) {
                            item(key = "import_banner") {
                                Text(
                                    "Импорт → " + (importTarget?.let { "плейлист «$it»" } ?: "библиотека") +
                                            ". Выберите треки и нажмите «Скачать».",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                                )
                            }
                        }
                        item {
                            val selectable = results.map { it.url }.filter { it !in downloaded }
                            val allSel = selectable.isNotEmpty() && selectable.all { it in selected }
                            val doneN = results.count { it.url in downloaded }
                            Row(
                                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Результаты · ${results.size}" +
                                            (if (doneN > 0) " (скачано $doneN)" else ""),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        enabled = selectable.isNotEmpty(),
                                        onClick = {
                                            selected = if (allSel) selected - selectable.toSet()
                                            else selected + selectable
                                        }
                                    ) { Text(if (allSel) "Снять" else "Выбрать все") }
                                    IconButton(onClick = {
                                        selected = selected - results.map { it.url }.toSet()
                                        results = emptyList()
                                        nextPage = null
                                    }) {
                                        Icon(Icons.Rounded.Close, "Закрыть")
                                    }
                                }
                            }
                        }
                        items(results, key = { "r_" + it.url }) { f ->
                            val st = statusOf(f.url)
                            ResultRow(
                                f = f,
                                enabled = true,
                                status = st,
                                selected = f.url in selected,
                                onToggle = { toggleSel(f.url) },
                                onDownload = { downloadResult(f) },
                                onClick = {
                                    if (pendingSel > 0) {
                                        if (st != RowStatus.DONE) toggleSel(f.url)
                                    } else downloadResult(f)
                                }
                            )
                        }
                        if (nextPage != null) {
                            item(key = "more") {
                                Box(
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (loadingMore) {
                                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                    } else {
                                        TextButton(onClick = loadMore) { Text("Показать ещё") }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (tab == 3) {
                // ========================= Вкладка «Настройки» =========================
                SettingsTab(
                    modifier = Modifier.weight(1f),
                    dark = dark,
                    onToggleTheme = onToggleTheme,
                    trayOnClose = trayOnClose,
                    onTrayOnClose = {
                        trayOnClose = it
                        store.trayOnClose = it
                    },
                    copyToMusic = copyToMusic,
                    onCopyToMusic = {
                        copyToMusic = it
                        store.copyToMusic = it
                    },
                    globalHotkeys = globalKeys,
                    onGlobalHotkeys = {
                        store.globalHotkeys = it
                        val ok = Hotkeys.setGlobal(it)
                        globalKeys = it
                        if (it && !ok) Toaster.show("«Везде» не запустилось: ${Hotkeys.lastError ?: "нет прав / Wayland"}. «В окне» работает")
                    },
                    onAddTracks = addOwnTracks,
                    trackCount = tracks.size,
                    totalBytes = totalBytes,
                    markedCount = downloaded.size,
                    exporting = exportBusy,
                    exportMessage = exportMsg,
                    onExport = launchExport,
                    onImportZip = pickZipImport,
                    onImportCollection = { importDialog = true },
                    importMessage = importMsg,
                    onClearMarks = {
                        store.clearMarks()
                        downloaded = emptySet()
                    }
                )
            } else {
                // ========================= Вкладка «История» =========================
                HistoryTab(
                    modifier = Modifier.weight(1f),
                    tracks = tracks,
                    history = history,
                    currentId = currentId,
                    isPlaying = isPlaying,
                    onPlay = { list, t ->
                        playList(list, list.indexOfFirst { it.file.absolutePath == t.file.absolutePath }.coerceAtLeast(0))
                        playingFrom = "История"
                    },
                    onClear = {
                        store.clearHistory()
                        history = store.history()
                    }
                )
            }

            if (tab == 2 && pendingSel > 0) {
                SelectionBar(
                    count = pendingSel,
                    onDownload = startBatch,
                    onClear = { selected = emptySet() }
                )
            }

        }
        }
        if (current != null) {
            MiniPlayer(player, current, isPlaying, onOpen = { expanded = true })
        }
        }

        if (dlOpen) {
            Surface(Modifier.fillMaxSize()) {
                DownloadsPanel(
                    modifier = Modifier.fillMaxSize(),
                    downloads = dl,
                    activeProgress = activeProgress,
                    onStopDownloads = stopDownloads,
                    onRetry = retryEntry,
                    onFindInSearch = findInSearch,
                    onDismiss = dismissEntry,
                    onClearFinished = clearFinished,
                    onGoSearch = {
                        dlOpen = false
                        tab = 2
                    },
                    onClose = { dlOpen = false }
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            FullPlayer(
                player = player,
                track = current,
                isPlaying = isPlaying,
                source = playingFrom ?: "Вся библиотека",
                shuffle = shuffle,
                repeatMode = repeatMode,
                onAddToPlaylist = {
                    current?.let { t ->
                        newGroupName = ""
                        groupTargets = listOf(t.title)
                    }
                },
                onEdit = { current?.let { t -> editTarget = t } },
                onDelete = { current?.let { t -> toDelete = t } },
                onOpenLocation = {
                    current?.let { t ->
                        if (!openTrackLocation(t.file)) {
                            Toaster.show("Файл: ${t.file.absolutePath}")
                        }
                    }
                },
                onToggleShuffle = toggleShuffle,
                onCycleRepeat = cycleRepeat,
                onVolumeSaved = { store.volume = it },
                onClose = { expanded = false }
            )
        }
    }

    if (importDialog) {
        AlertDialog(
            onDismissRequest = { if (!importing) importDialog = false },
            title = { Text("Импорт плейлиста / канала / файла") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Вставьте публичную ссылку на плейлист, канал, профиль или отдельный трек (в том числе Яндекс Музыки: плейлисты, «Мне нравится», альбомы). Также можно импортировать M3U, JSON, CSV или TXT. Дальше выберете, куда добавить: в библиотеку или в плейлист.")
                    OutlinedTextField(
                        value = importUrl,
                        onValueChange = { importUrl = it },
                        label = { Text("Ссылка на коллекцию") },
                        singleLine = true,
                        modifier = Modifier.trackTextFocus().fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { pickImportFile() },
                        enabled = !importing,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Выбрать файл M3U / JSON / CSV / TXT") }
                    if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(
                    enabled = importUrl.isNotBlank() && !importing,
                    onClick = {
                        val u = importUrl.trim()
                        destCallback = { target ->
                            scope.launch {
                                importing = true
                                error = null
                                try {
                                    if (YandexMusicExtractor.matches(u)) {
                                        val tracksY = withContext(Dispatchers.IO) { playlistManager.importPlaylist(u) }
                                        results = emptyList()
                                        importedPlaylist = tracksY
                                        playlistMatches = emptyMap()
                                        importTarget = target
                                        importKeys = tracksY.map { it.sourceUrl }.toSet()
                                        nextPage = null
                                        searchedQuery = ""
                                    } else {
                                        val imported = withContext(Dispatchers.IO) { CollectionImporter.importUrl(u) }
                                        if (imported.isEmpty()) error = "По ссылке не найдено треков"
                                        results = imported
                                        importTarget = target
                                        importKeys = imported.map { it.url }.toSet()
                                        importedPlaylist = emptyList()
                                        nextPage = null
                                        searchedQuery = ""
                                    }
                                    tab = 2
                                    importUrl = ""
                                    importDialog = false
                                } catch (e: Exception) {
                                    error = e.message ?: e.toString()
                                } finally { importing = false }
                            }
                        }
                    }
                ) { Text("Импортировать") }
            },
            dismissButton = {
                TextButton(onClick = { importDialog = false }) { Text("Закрыть") }
            }
        )
    }

    destCallback?.let { cb ->
        ImportDestinationDialog(
            playlists = groups.keys.toList(),
            onChoose = { target ->
                destCallback = null
                cb(target)
            },
            onDismiss = { destCallback = null }
        )
    }

    editTarget?.let { t ->
        EditTrackDialog(
            track = t,
            isCurrent = t.file.absolutePath == currentId,
            onDismiss = { editTarget = null },
            onSave = { title, artist, cover ->
                // при переименовании трек нельзя оставлять в очереди под старым путём
                if (sanitizeTrackName(title) != t.title) queue.remove(t.file.absolutePath)
                scope.launch {
                    val err = withContext(Dispatchers.IO) { applyTrackEdit(dir, store, t, title, artist, cover) }
                    if (err != null) {
                        Toaster.show(err)
                    } else {
                        refreshLibrary()
                        editTarget = null
                        Toaster.show("Изменения сохранены")
                    }
                }
            }
        )
    }

    toDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Удалить трек?") },
            text = { Text(t.title) },
            confirmButton = {
                TextButton(onClick = {
                    deleteTracks(listOf(t))
                    toDelete = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Отмена") } }
        )
    }

    if (confirmDeleteSel) {
        val victims = tracks.filter { it.file.absolutePath in libSel }
        AlertDialog(
            onDismissRequest = { confirmDeleteSel = false },
            title = { Text("Удалить ${victims.size} трек(ов)?") },
            text = { Text("Файлы будут удалены с устройства без возможности восстановления.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTracks(victims)
                    libSel = emptySet()
                    confirmDeleteSel = false
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteSel = false }) { Text("Отмена") } }
        )
    }

    if (groupTargets.isNotEmpty()) {
        val finish = {
            groupTargets = emptyList()
            libSel = emptySet()
            groups = store.groups()
        }
        AlertDialog(
            onDismissRequest = { groupTargets = emptyList() },
            title = { Text("В плейлист (${groupTargets.size})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (groups.isNotEmpty()) {
                        Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                            groups.keys.forEach { g ->
                                TextButton(
                                    onClick = {
                                        store.addToGroup(g, groupTargets)
                                        finish()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("$g · ${groups[g]?.size ?: 0}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = newGroupName,
                        onValueChange = { newGroupName = it },
                        label = { Text("Новый плейлист") },
                        singleLine = true,
                        modifier = Modifier.trackTextFocus().fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newGroupName.isNotBlank(),
                    onClick = {
                        store.addToGroup(newGroupName.trim(), groupTargets)
                        activeGroup = newGroupName.trim()
                        finish()
                    }
                ) { Text("Создать") }
            },
            dismissButton = { TextButton(onClick = { groupTargets = emptyList() }) { Text("Отмена") } }
        )
    }

    if (renameGroupDialog) {
        val old = activeGroup
        AlertDialog(
            onDismissRequest = { renameGroupDialog = false },
            title = { Text("Переименовать плейлист") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.trackTextFocus().fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank() && old != null,
                    onClick = {
                        if (old != null) {
                            store.renameGroup(old, renameText.trim())
                            groups = store.groups()
                            activeGroup = renameText.trim()
                        }
                        renameGroupDialog = false
                    }
                ) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { renameGroupDialog = false }) { Text("Отмена") } }
        )
    }

    if (deleteGroupDialog) {
        val g = activeGroup
        AlertDialog(
            onDismissRequest = { deleteGroupDialog = false },
            title = { Text("Удалить плейлист «${g.orEmpty()}»?") },
            text = { Text("Сами треки останутся в библиотеке.") },
            confirmButton = {
                TextButton(onClick = {
                    if (g != null) store.deleteGroup(g)
                    groups = store.groups()
                    activeGroup = null
                    deleteGroupDialog = false
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { deleteGroupDialog = false }) { Text("Отмена") } }
        )
    }
}


@Composable
fun ResultRow(
    f: Found,
    enabled: Boolean,
    onClick: () -> Unit,
    status: RowStatus = RowStatus.NONE,
    selected: Boolean = false,
    onToggle: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled && status != RowStatus.DONE, onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onToggle != null) {
            StatusSlot(status, selected, onToggle, enabled)
            Spacer(Modifier.width(4.dp))
        }
        Box(
            Modifier.size(width = 96.dp, height = 54.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = f.thumb,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                f.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontSize = 14.sp
            )
            val sub = listOf(
                f.artist,
                if (f.durationSec > 0) fmt(f.durationSec * 1000) else ""
            ).filter { it.isNotEmpty() }.joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(
                    sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (status != RowStatus.DONE) {
            IconButton(enabled = enabled, onClick = onDownload ?: onClick) {
                Icon(Icons.Rounded.Download, "Скачать")
            }
        } else {
            Spacer(Modifier.width(8.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    selectionMode: Boolean,
    checked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToGroup: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .background(if (checked) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) {
            Checkbox(checked = checked, onCheckedChange = { onClick() })
        }
        Cover(track.cover, Modifier.size(52.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
            if (track.artist.isNotEmpty()) {
                Text(
                    track.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (isCurrent && isPlaying) {
            Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary)
        }
        if (!selectionMode) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Меню") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Играть следующим") },
                        leadingIcon = { Icon(Icons.Rounded.SkipNext, null) },
                        onClick = {
                            menu = false
                            onPlayNext()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("В плейлист…") },
                        leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                        onClick = {
                            menu = false
                            onAddToGroup()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Изменить…") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = {
                            menu = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Удалить") },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                        onClick = {
                            menu = false
                            onDelete()
                        }
                    )
                }
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}


/** Пункт правой панели вкладок. */
@Composable
private fun RailTab(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, label) },
        label = { Text(label, fontSize = 10.sp, maxLines = 1, softWrap = false) }
    )
}
