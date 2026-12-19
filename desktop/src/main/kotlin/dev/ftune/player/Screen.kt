@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.ftune.player

import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.animation.fadeOut
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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
import dev.ftune.player.importer.PlaylistImportManager
import dev.ftune.player.importer.PlaylistExtractor
import dev.ftune.player.importer.YandexMusicExtractor
import dev.ftune.player.importer.PlaylistTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Page
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ====================== Интерфейс ======================

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun Screen(
    dir: File,
    store: LibraryStore,
    player: Player,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    onSetDark: (Boolean) -> Unit,
    theme: String = "classic",
    onSetTheme: (String) -> Unit = {},
    dynamicThemes: Boolean = false,
    onSetDynamicThemes: (Boolean) -> Unit = {},
    sharedUrl: String?,
    onSharedConsumed: () -> Unit,
    /** Высота полосы заголовка окна, лежащей поверх экрана. Плеер на весь экран заходит под неё. */
    topInset: Dp = 0.dp,
    onPlayerExpanded: (Boolean) -> Unit = {},
    /** Полоса заголовка окна; второй параметр — содержимое между названием и кнопками окна (поиск, загрузки). */
    titleBar: @Composable (transparent: Boolean, center: @Composable () -> Unit) -> Unit = { _, _ -> }
) {
    val scope = rememberCoroutineScope()
    var appLanguage by remember(store) { mutableStateOf(store.language) }
    // язык ставится сразу, до первого кадра, а не после него
    remember(store) { setAppLanguage(store.language) }
    SideEffect { setAppLanguage(appLanguage) }
    val systemDark = isSystemInDarkTheme()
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
    var groupCovers by remember { mutableStateOf(store.groupCovers()) }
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
    LaunchedEffect(expanded) { onPlayerExpanded(expanded) }
    val morph = remember { PlayerMorph() }
    val volume = remember(player) { VolumeState(player, store) }
    LaunchedEffect(volume) {
        while (true) {
            volume.sync()
            kotlinx.coroutines.delay(300)
        }
    }
    var toDelete by remember { mutableStateOf<Track?>(null) }
    var results by remember { mutableStateOf<List<Found>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    // 0 — Главная, 1 — Библиотека, 2 — Поиск, 3 — Настройки, 4 — История
    var tab by remember { mutableIntStateOf(0) }
    // Открыт плейлист / «Вся библиотека» с главной (всё в одной вкладке «Главная») и ключ его карточки
    var homeOpen by remember { mutableStateOf(false) }
    var homeKey by remember { mutableStateOf(SharedNav.ALL) }
    val libraryShown = tab == 1 || (tab == 0 && homeOpen)
    LaunchedEffect(tab) { if (tab != 0) homeOpen = false }
    // после закрытия, когда анимация уже прошла, выбор плейлиста сбрасывается (во вкладке «Библиотека» снова «Все»)
    LaunchedEffect(homeOpen) {
        if (!homeOpen) {
            delay(450)
            if (!homeOpen && tab == 0) activeGroup = null
        }
    }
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
    // Выдвижное окно поиска поверх текущего раздела (сама вкладка «Поиск» остаётся как была)
    var searchSheet by remember { mutableStateOf(false) }
    var sheetBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    // Из любой вкладки, кроме самого «Поиска», поиск открывается шторкой и не переносит на другую вкладку
    val openSearch: () -> Unit = { if (tab != 2) { dlOpen = false; searchSheet = true } }
    var searchOpen by remember { mutableStateOf(false) }
    // Во вкладке «Поиск» поле запроса — в самой странице (как в «Библиотеке»), его надо сфокусировать
    var searchFocusPending by remember { mutableStateOf(false) }
    val pageSearchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(tab) { if (tab == 2) searchOpen = false }
    // Окно поиска открыто (любым способом) — вводить запрос можно только в строке сверху, она раскрыта
    LaunchedEffect(searchSheet) { if (searchSheet) searchOpen = true }
    var searchGen by remember { mutableIntStateOf(0) } // меняется при очистке: поздние ответы старого поиска отбрасываются
    var searchBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var cardBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var dlButtonBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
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
    var pulseOn by remember { mutableStateOf(store.pulseEnabled) }
    var customFrameOn by remember { mutableStateOf(store.customFrame) }
    var repeatMode by remember { mutableIntStateOf(store.repeatMode) }
    var playingFrom by remember { mutableStateOf<String?>(store.lastSource) }
    val queue: QueueManager = remember(player) { QueueManager(player) }
    LaunchedEffect(player) {
        queue.shuffle = shuffle
        player.shuffleModeEnabled = shuffle
        player.volume = store.volume
        queue.applyRepeat(repeatMode)
    }
    LaunchedEffect(playingFrom) { store.lastSource = playingFrom }

    // Запуск приложения: возвращаем трек и секунду, на которых остановились в прошлый раз (на паузе, звук не включаем)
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
        queue.restore(list.map { it.toItem() }, idx, store.lastPos)
    }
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
    var dropActive by remember { mutableStateOf(false) }
    // Импорт ZIP по файлу; реализация задаётся ниже (ей нужны функции, объявленные позже)
    val zipImportHolder = remember { arrayOfNulls<(File, String?) -> Unit>(1) }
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
    val onDropFiles by rememberUpdatedState(addDroppedFiles)
    val dropTarget = remember {
        object : DragAndDropTarget {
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
    }
    val dropColor = MaterialTheme.colorScheme.primary
    // Применяет сохранённые настройки к интерфейсу и плееру (после импорта резервной копии)
    val applyStoredSettings: () -> Unit = {
        copyToMusic = store.copyToMusic
        trayOnClose = store.trayOnClose
        pulseOn = store.pulseEnabled
        Pulse.enabled = pulseOn
        AudioFx.restore(store.eqEnabled, store.eqGains, store.crossfadeEnabled, store.crossfadeSec)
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
    LaunchedEffect(tab, searchSheet) { if (tab != 2 && !searchSheet) closeImportResult() }

    val pickImportFile: () -> Unit = {
        val picked = pickOpenFile(tr("Выберите файл M3U / JSON / CSV / TXT"))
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
                        if (imported.isEmpty()) error = tr("В файле не найдено треков")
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
                    LibraryImport.importZip({ picked.inputStream() }, dir, store)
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
    zipImportHolder[0] = runZipImport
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

    // История: трек засчитывается, если он именно играет (а не просто выбран на паузе) дольше 5 секунд.
    // Трек, восстановленный после запуска, стоит на паузе и в историю сам не попадает.
    var historyCountedId by remember { mutableStateOf<String?>(null) }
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
    }

    // Полный сброс: настройки, плейлисты, история, отметки, запомненный трек; по желанию — и сами треки
    val resetAll: (Boolean) -> Unit = { wipeTracks ->
        scope.launch {
            Hotkeys.setGlobal(false)
            Hotkeys.resetDefaults()
            // останавливаем воспроизведение и очищаем очередь
            if (player.mediaItemCount > 0) player.removeMediaItems(0, player.mediaItemCount)
            if (wipeTracks) deleteTracks(tracks)
            store.resetAll()
            applyStoredSettings()
            onSetDark(systemDark) // тема снова по системной
            onSetTheme("classic")
            onSetDynamicThemes(false)
            store.dark = null
            globalKeys = false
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

    // мини-плеер из трея работает с теми же перемешиванием, повтором и громкостью
    LaunchedEffect(shuffle, repeatMode) {
        TrayControls.shuffle = shuffle
        TrayControls.repeat = repeatMode
    }
    SideEffect {
        TrayControls.toggleShuffle = toggleShuffle
        TrayControls.cycleRepeat = cycleRepeat
        TrayControls.volume = volume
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

    val runSearch: (String, SearchKind) -> Unit = { q, k ->
        val gen = searchGen
        scope.launch {
            searching = true
            error = null
            info = null
            showSuggestions = false
            try {
                val page = withContext(Dispatchers.IO) { searchYouTube(q, k) }
                if (gen != searchGen) { searching = false; return@launch }
                results = page.items
                nextPage = page.next
                searchedQuery = q
                searchedKind = page.kind
                importedPlaylist = emptyList()
                importKeys = emptySet()
                importTarget = null
                if (results.isEmpty()) error = tr("Ничего не найдено")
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

    // Ушли с вкладки «Поиск» — строка, результаты, подсказки и выбор очищаются
    LaunchedEffect(tab, searchSheet) {
        if (tab != 2 && !searchSheet) {
            searchGen++
            url = ""
            results = emptyList()
            nextPage = null
            searchedQuery = ""
            suggestions = emptyList()
            showSuggestions = false
            importedPlaylist = emptyList()
            playlistMatches = emptyMap()
            importKeys = emptySet()
            importTarget = null
            selected = emptySet()
            searching = false
            loadingMore = false
            error = null
            searchOpen = false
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
            scope.launch {
                loadingMore = true
                try {
                    val more = withContext(Dispatchers.IO) {
                        searchYouTube(searchedQuery, searchedKind, page)
                    }
                    if (gen == searchGen) {
                        results = (results + more.items).distinctBy { it.url }
                        nextPage = more.next
                    }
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

        scope.launch {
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
            scope.launch {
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

    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val li = listState.layoutInfo
            val last = li.visibleItemsInfo.lastOrNull()?.index ?: 0
            li.totalItemsCount > 0 && last >= li.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, nextPage, results.size) {
        if ((tab == 2 || searchSheet) && nearEnd && nextPage != null && results.isNotEmpty()) loadMore()
    }

    val activeEntry = dl.firstOrNull { it.status == DlStatus.ACTIVE }
    val queuedCount = dl.count { it.status == DlStatus.QUEUED }

    // Esc — аналог системной кнопки «назад» на Android
    SideEffect {
        BackHost.handler = {
            when {
                expanded -> { expanded = false; true }
                dlOpen -> { dlOpen = false; true }
                searchOpen -> { searchOpen = false; focusManager.clearFocus(); searchSheet = false; true }
                searchSheet -> { searchSheet = false; true }
                libraryShown && libSel.isNotEmpty() -> { libSel = emptySet(); true }
                tab == 0 && homeOpen -> { homeOpen = false; true }
                else -> false
            }
        }
    }

    // Содержимое поиска: используется и во вкладке «Поиск», и в выдвижном окне
    val searchPane: @Composable (Modifier) -> Unit = { paneModifier ->
                LazyColumn(
                    paneModifier,
                    state = listState,
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            // Во вкладке «Поиск» поле ввода — прямо на странице (строки поиска в заголовке окна здесь нет);
                            // в шторке поле своё, оно лежит в самой шторке
                            if (tab == 2) {
                                LaunchedEffect(searchFocusPending) {
                                    if (searchFocusPending) {
                                        searchFocusPending = false
                                        try { pageSearchFocus.requestFocus() } catch (loggedError: Throwable) { AppLog.error("Caught exception in Screen.kt:992", loggedError) }
                                    }
                                }
                                CompactSearchField(
                                    value = url,
                                    onValueChange = { url = it; showSuggestions = true },
                                    placeholder = tr("Название песни или ссылка"),
                                    modifier = Modifier.fillMaxWidth(),
                                    onSubmit = { if (url.isNotBlank() && !busy) action() },
                                    focusRequester = pageSearchFocus
                                )
                            }
                            if (url.isBlank() && results.isEmpty() && importedPlaylist.isEmpty() && !searching) {
                                Text(
                                    tr("Введите название песни или вставьте ссылку в поле поиска."),
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }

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
                                    Text(tr("Импортировать плейлист"))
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
                                tr("Импорт → ") + (importTarget?.let { tr("плейлист «{0}»", it) } ?: tr("библиотека")) +
                                        tr(". Выберите треки и нажмите «Скачать»."),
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
                                    tr("Плейлист · {0}", importedPlaylist.size) +
                                            (if (doneN > 0) tr(" (скачано {0})", doneN) else ""),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                TextButton(
                                    enabled = selectable.isNotEmpty(),
                                    onClick = {
                                        selected = if (allSel) selected - selectable.toSet()
                                        else selected + selectable
                                    }
                                ) { Text(if (allSel) tr("Снять") else tr("Выбрать все")) }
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
                                        ) { Text(tr("Найти аудио")) }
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
                                    tr("Импорт → ") + (importTarget?.let { tr("плейлист «{0}»", it) } ?: tr("библиотека")) +
                                            tr(". Выберите треки и нажмите «Скачать»."),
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
                                    tr("Результаты · {0}", results.size) +
                                            (if (doneN > 0) tr(" (скачано {0})", doneN) else ""),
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
                                    ) { Text(if (allSel) tr("Снять") else tr("Выбрать все")) }
                                    IconButton(onClick = {
                                        selected = selected - results.map { it.url }.toSet()
                                        results = emptyList()
                                        nextPage = null
                                    }) {
                                        Icon(Icons.Rounded.Close, tr("Закрыть"))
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
                                        TextButton(onClick = loadMore) { Text(tr("Показать ещё")) }
                                    }
                                }
                            }
                        }
                    }
                }
    }

    Box(
        morph.hostModifier.fillMaxSize()
            .dragAndDropTarget(
                shouldStartDragAndDrop = { it.dragData() is DragData.FilesList },
                target = dropTarget
            )
            .drawWithContent {
                drawContent()
                if (dropActive) {
                    drawRect(dropColor.copy(alpha = 0.12f))
                    inset(2.dp.toPx()) { drawRect(dropColor, style = Stroke(width = 4.dp.toPx())) }
                }
            }
            .pointerInput(Unit) {
            // Поиск сворачивается от любого нажатия вне него; исключение — область результатов поиска
            // (вся карточка контента на вкладке «Поиск»: результаты, подсказки, фильтры).
            awaitPointerEventScope {
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    if ((searchOpen || searchSheet) && ev.type == PointerEventType.Press) {
                        val pos = ev.changes.first().position
                        val inSearch = searchBounds.contains(pos)
                        val inResults = (tab == 2 && cardBounds.contains(pos)) || (searchSheet && sheetBounds.contains(pos))
                        // кнопка загрузок смещается, когда строка поиска сворачивается: не сворачиваем до самого нажатия,
                        // иначе кнопка «уезжает» из-под курсора и срабатывает только со второго раза
                        val inDownloads = dlButtonBounds.contains(pos)
                        if (!inSearch && !inResults && !inDownloads) {
                            searchOpen = false
                            focusManager.clearFocus()
                            if (searchSheet) searchSheet = false // нажатие вне окна поиска закрывает и его
                        }
                    }
                }
            }
        }
    ) {
        Column(Modifier.fillMaxSize().padding(top = topInset)) {
        Row(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp))) {
        // Вкладки слева: рейка по центру по высоте, плеер остаётся на всю ширину внизу
        NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)) {
            Spacer(Modifier.weight(1f))
            RailTab(tab == 0, Icons.Rounded.Home, tr("Главная")) { tab = 0; homeOpen = false }
            RailTab(tab == 1, Icons.Rounded.LibraryMusic, tr("Библиотека")) { tab = 1 }
            RailTab(tab == 2, Icons.Rounded.Search, tr("Поиск")) {
                // кнопка слева — обычная вкладка в границах интерфейса, как «Библиотека»
                searchSheet = false
                searchOpen = false
                dlOpen = false
                tab = 2
                searchFocusPending = true
            }
            RailTab(tab == 4, Icons.Rounded.History, tr("История")) { tab = 4 }
            RailTab(tab == 3, Icons.Rounded.Settings, tr("Настройки")) { tab = 3 }
            Spacer(Modifier.weight(1f))
        }
        // При переключении вкладки содержимое плавно проявляется и чуть «выезжает» снизу
        // Animatable создаётся заново прямо при смене вкладки (с нуля), иначе новое содержимое на кадр
        // мелькало полностью видимым, а потом «проигрывалось» второй раз
        val tabAnim = remember(tab) { Animatable(0f) }
        LaunchedEffect(tab) { tabAnim.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
        // Область контента — отдельная «карточка»: своё скругление, цвет и тонкая рамка; рейка, заголовок
        // окна и плеер остаются на цвете рамки интерфейса.
        val cardShape = RoundedCornerShape(18.dp)
        Box(
            Modifier.weight(1f).fillMaxHeight()
                .padding(start = 2.dp, end = 10.dp, top = 2.dp, bottom = 8.dp)
                .onGloballyPositioned { cardBounds = it.boundsInRoot() }
                .clip(cardShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), cardShape)
        ) {
        Column(
            Modifier.fillMaxSize().graphicsLayer {
                alpha = tabAnim.value
                translationY = (1f - tabAnim.value) * 8.dp.toPx()
            }
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    when (tab) {
                        0 -> if (homeOpen) tr("Библиотека") else tr("Главная")
                        1 -> tr("Библиотека")
                        2 -> tr("Поиск")
                        3 -> tr("Настройки")
                        else -> tr("История")
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (libraryShown) {
                        TextButton(onClick = addOwnTracks) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Добавить треки"))
                        }
                    } else {
                        Spacer(Modifier.height(48.dp))
                    }
                }
            }

            // Короткий статус: скачивание (на главной его заменяет окно загрузок), сообщения, ошибки
            if (!searchSheet && (importing || info != null || error != null)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                    if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
                    info?.let {
                        androidx.compose.foundation.text.selection.SelectionContainer { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp) }
                    }
                    error?.let {
                        androidx.compose.foundation.text.selection.SelectionContainer { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
                    }
                }
            }

            val libraryBody: @Composable ColumnScope.() -> Unit = {
                // ======================= Вкладка «Библиотека» =======================
                if (libSel.isNotEmpty()) {
                    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { libSel = emptySet() }) {
                                Icon(Icons.Rounded.Close, tr("Отмена"))
                            }
                            Text(
                                tr("Выбрано: {0}", libSel.size),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium
                            )
                            IconButton(onClick = {
                                libSel = shownTracks.map { it.file.absolutePath }.toSet()
                            }) { Icon(Icons.Rounded.SelectAll, tr("Выбрать все")) }
                            IconButton(onClick = {
                                newGroupName = ""
                                groupTargets = tracks.filter { it.file.absolutePath in libSel }.map { it.title }
                            }) { Icon(Icons.Rounded.CreateNewFolder, tr("В плейлист")) }
                            activeGroup?.let { g ->
                                TextButton(onClick = {
                                    store.removeFromGroup(
                                        g,
                                        tracks.filter { it.file.absolutePath in libSel }.map { it.title }
                                    )
                                    groups = store.groups()
                                    libSel = emptySet()
                                }) { Text(tr("Из плейлиста")) }
                            }
                            IconButton(onClick = { confirmDeleteSel = true }) {
                                Icon(Icons.Rounded.Delete, tr("Удалить"))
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
                                        label = { Text(tr("Все · {0}", tracks.size), maxLines = 1, softWrap = false) }
                                    )
                                }
                                items(groups.keys.toList(), key = { it }) { g ->
                                    FilterChip(
                                        selected = activeGroup == g,
                                        onClick = { activeGroup = g },
                                        label = { Text("$g · ${groups[g]?.size ?: 0}", maxLines = 1, softWrap = false) }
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
                            CompactSearchField(
                                value = libQuery,
                                onValueChange = { libQuery = it },
                                placeholder = tr("Поиск по названию и исполнителю"),
                                modifier = Modifier.weight(1f)
                            )
                            Box {
                                IconButton(onClick = { sortMenu = true }) {
                                    Icon(Icons.Rounded.Sort, tr("Сортировка"))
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
                            tr("Сортировка: {0}", libSort.label),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 20.dp, top = 2.dp)
                        )
                    }
                    if (!wide) item {
                        val g = activeGroup
                        var groupMenu by remember { mutableStateOf(false) }
                        Row(
                            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp)
                                .onSecondaryClick { if (g != null) groupMenu = true },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                (g ?: tr("Все треки")) + (if (libQuery.isNotBlank()) tr(" · {0} из {1}", shownTracks.size, visibleTracks.size) else " · ${visibleTracks.size}"),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                            if (g != null) {
                                Box {
                                    DropdownMenu(expanded = groupMenu, onDismissRequest = { groupMenu = false }) {
                                        DropdownMenuItem(
                                            text = { Text(tr("Переименовать")) },
                                            onClick = {
                                                groupMenu = false
                                                renameText = g
                                                renameGroupDialog = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(tr("Удалить плейлист")) },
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
                                        tr("Ничего не найдено по запросу «{0}»", libQuery.trim()),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(onClick = { libQuery = "" }) { Text(tr("Сбросить поиск")) }
                                } else if (activeGroup == null) {
                                    Text(
                                        tr("Пока пусто. Найди музыку во вкладке «Поиск» или вставь ссылку."),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(onClick = openSearch) { Text(tr("Перейти к поиску")) }
                                } else {
                                    Text(
                                        tr("В плейлисте пока нет треков. Зажмите трек в библиотеке, чтобы выбрать и добавить."),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    items(shownTracks, key = { it.file.absolutePath }) { t ->
                        val path = t.file.absolutePath
                        androidx.compose.foundation.text.selection.DisableSelection {
                        TrackRow(
                            track = t,
                            isCurrent = path == currentId,
                            isPlaying = isPlaying,
                            selectionMode = libSel.isNotEmpty(),
                            checked = path in libSel,
                            onClick = {
                                if (libSel.isNotEmpty()) {
                                    libSel = if (path in libSel) libSel - path else libSel + path
                                } else if (path == currentId) {
                                    // повторное нажатие на играющий трек — пауза / продолжить
                                    if (isPlaying) player.pause() else player.play()
                                } else {
                                    playList(shownTracks, shownTracks.indexOf(t))
                                }
                            },
                            onLongClick = { libSel = libSel + path },
                            onPlayNext = {
                                queue.playNext(t.toItem())
                                Toaster.show(tr("Играть следующим: {0}", t.title))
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
                }
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        LibraryInfoPane(
                            modifier = Modifier.fillMaxHeight(),
                            title = activeGroup ?: tr("Все треки"),
                            subtitle = if (activeGroup == null) tr("Ваша библиотека") else tr("Плейлист"),
                            count = visibleTracks.size,
                            covers = rememberRandomCovers(visibleTracks),
                            canPlay = shownTracks.isNotEmpty(),
                            playing = currentId != null && playingFrom == activeGroup && isPlaying,
                            onShuffle = {
                                if (!shuffle) toggleShuffle()
                                playList(shownTracks, shownTracks.indices.random())
                            },
                            onPlay = {
                                if (currentId != null && playingFrom == activeGroup) {
                                    if (isPlaying) player.pause() else player.play()
                                } else {
                                    if (shuffle) toggleShuffle()
                                    playList(shownTracks, 0)
                                }
                            },
                            onBack = if (tab == 0 && homeOpen) ({ homeOpen = false; libSel = emptySet() })
                                else if (activeGroup != null) ({ activeGroup = null; libSel = emptySet() }) else null,
                            onRename = activeGroup?.let { g -> { renameText = g; renameGroupDialog = true } },
                            onDelete = activeGroup?.let { { deleteGroupDialog = true } },
                            customCover = activeGroup?.let { groupCovers[it] },
                            onChangeCover = activeGroup?.let { g ->
                                {
                                    val picked = pickOpenFile(tr("Выберите картинку для обложки плейлиста"))
                                    if (picked != null) {
                                        scope.launch {
                                            val err = withContext(Dispatchers.IO) {
                                                try { store.setGroupCover(g, picked); null } catch (e: Exception) { e.message ?: e.toString() }
                                            }
                                            groupCovers = store.groupCovers()
                                            Toaster.show(err ?: tr("Обложка плейлиста изменена"))
                                        }
                                    }
                                }
                            },
                            onResetCover = activeGroup?.let { g ->
                                {
                                    store.clearGroupCover(g)
                                    groupCovers = store.groupCovers()
                                }
                            }
                        )
                        trackList(Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    trackList(Modifier.fillMaxSize())
                }
                }
            }
            if (tab == 0) {
                // ======= «Главная»: карточка плейлиста раскрывается в экран плейлиста, всё в одной вкладке =======
                SharedTransitionLayout(Modifier.weight(1f).fillMaxWidth()) {
                    AnimatedContent(
                        targetState = homeOpen,
                        transitionSpec = {
                            if (targetState) {
                                (fadeIn(tween(320, delayMillis = 60)) + scaleIn(tween(360), initialScale = 0.92f)) togetherWith fadeOut(tween(200))
                            } else {
                                fadeIn(tween(260)) togetherWith (fadeOut(tween(200)) + scaleOut(tween(300), targetScale = 0.94f))
                            }
                        },
                        label = "home-open"
                    ) { open ->
                        CompositionLocalProvider(LocalSharedNav provides SharedNav(this@SharedTransitionLayout, this@AnimatedContent, homeKey)) {
                            if (!open) {
                                // ========================= Вкладка «Главная» =========================
                                HomeTab(
                                    modifier = Modifier.fillMaxSize(),
                                    tracks = tracks,
                                    playlists = groups,
                                    customCovers = groupCovers,
                                    onOpenPlaylist = { name ->
                                        activeGroup = name
                                        libSel = emptySet()
                                        homeKey = name ?: SharedNav.ALL
                                        homeOpen = true
                                    },
                                    onPlayPlaylist = playPlaylist,
                                    playingFrom = playingFrom,
                                    hasCurrent = currentId != null,
                                    isPlaying = isPlaying,
                                    onRenamePlaylist = { g -> activeGroup = g; renameText = g; renameGroupDialog = true },
                                    onDeletePlaylist = { g -> activeGroup = g; deleteGroupDialog = true },
                                    onCreatePlaylist = { name ->
                                        store.addToGroup(name, emptyList())
                                        groups = store.groups()
                                    }
                                )
                            } else {
                                Column(Modifier.fillMaxSize()) { libraryBody() }
                            }
                        }
                    }
                }
            } else if (tab == 1) {
                libraryBody()
            } else if (tab == 2) {
                // ========================= Вкладка «Поиск» =========================
                searchPane(Modifier.weight(1f))
            } else if (tab == 3) {
                // ========================= Вкладка «Настройки» =========================
                SettingsTab(
                    modifier = Modifier.weight(1f),
                    dark = dark,
                    onToggleTheme = onToggleTheme,
                    theme = theme,
                    onSetTheme = onSetTheme,
                    dynamicThemes = dynamicThemes,
                    onSetDynamicThemes = onSetDynamicThemes,
                    language = appLanguage,
                    onSetLanguage = { appLanguage = it; store.language = it; setAppLanguage(it) },
                    customFrame = customFrameOn,
                    onCustomFrame = {
                        customFrameOn = it
                        store.customFrame = it
                        Toaster.show(tr("Перезапустите приложение, чтобы применить"))
                    },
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
                    pulseEnabled = pulseOn,
                    onPulseEnabled = {
                        pulseOn = it
                        store.pulseEnabled = it
                        Pulse.enabled = it
                    },
                    globalHotkeys = globalKeys,
                    onGlobalHotkeys = {
                        store.globalHotkeys = it
                        val ok = Hotkeys.setGlobal(it)
                        globalKeys = it
                        if (it && !ok) Toaster.show(tr("«Везде» не запустилось: {0}. «В окне» работает", Hotkeys.lastError ?: tr("нет прав / Wayland")))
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
                    },
                    historyCount = history.size,
                    onClearHistory = {
                        store.clearHistory()
                        history = store.history()
                    },
                    onResetAll = resetAll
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
                        if (t.file.absolutePath == currentId) {
                            // повторное нажатие на играющий трек — пауза / продолжить
                            if (isPlaying) player.pause() else player.play()
                        } else {
                            playList(list, list.indexOfFirst { it.file.absolutePath == t.file.absolutePath }.coerceAtLeast(0))
                            playingFrom = tr("История")
                        }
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
        }
        if (current != null) {
            MiniPlayer(
                player, current, isPlaying,
                shuffle = shuffle,
                repeatMode = repeatMode,
                onToggleShuffle = toggleShuffle,
                onCycleRepeat = cycleRepeat,
                volume = volume,
                morph = morph,
                onOpen = { expanded = true }
            )
        }
        }

        // Загрузки — выпадающая панель под кнопкой, как и поиск: страница под ней остаётся на месте
        TopSheet(
            visible = dlOpen,
            topInset = topInset,
            onDismiss = { dlOpen = false }
        ) {
            DownloadsPanel(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                downloads = dl,
                activeProgress = activeProgress,
                onStopDownloads = stopDownloads,
                onRetry = retryEntry,
                onRetryFailed = retryFailed,
                onFindInSearch = findInSearch,
                onDismiss = dismissEntry,
                onClearFinished = clearFinished,
                onGoSearch = {
                    dlOpen = false
                    openSearch()
                },
                onClose = { dlOpen = false }
            )
        }

        SearchPanel(
            visible = searchSheet,
            topInset = topInset,
            query = url,
            onQueryChange = {
                url = it
                showSuggestions = true
            },
            onSubmit = { if (url.isNotBlank() && !busy) action() },
            onDismiss = { searchSheet = false },
            onExpand = {
                searchSheet = false
                searchOpen = false
                tab = 2
                searchFocusPending = true
            },
            onBounds = { sheetBounds = it },
            showField = false, // ввод только в строке поиска сверху
            footer = {
                if (pendingSel > 0) {
                    SelectionBar(
                        count = pendingSel,
                        onDownload = startBatch,
                        onClear = { selected = emptySet() }
                    )
                }
            }
        ) {
            if (importing || info != null || error != null) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp)) {
                    if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
                    info?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp) }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
                }
            }
            searchPane(Modifier.weight(1f))
        }

        PlayerTransform(morph, expanded, current?.cover) {
            FullPlayer(
                player = player,
                track = current,
                isPlaying = isPlaying,
                source = playingFrom ?: tr("Вся библиотека"),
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
                            Toaster.show(tr("Файл: {0}", t.file.absolutePath))
                        }
                    }
                },
                onToggleShuffle = toggleShuffle,
                onCycleRepeat = cycleRepeat,
                volume = volume,
                morph = morph,
                onClose = { expanded = false },
                topInset = topInset
            )
        }

        // Полоса заголовка окна лежит поверх всего; между названием и кнопками окна — поиск и загрузки
        val windowW = with(androidx.compose.ui.platform.LocalDensity.current) {
            LocalWindowInfo.current.containerSize.width.toDp()
        }
        val dlVisible = dl.any { it.status != DlStatus.DONE } ||
                (dl.isNotEmpty() && dlClock - lastDlActivity < 120_000)
        val liveCount = dl.count { it.status == DlStatus.ACTIVE || it.status == DlStatus.QUEUED }
        val failedCount = dl.count { it.status == DlStatus.FAILED }
        // новая ошибка загрузки — короткое сообщение сверху (значок загрузок при этом красный)
        var seenFailed by remember { mutableIntStateOf(0) }
        LaunchedEffect(failedCount) {
            if (failedCount > seenFailed) Toaster.show(tr("Не удалось скачать: {0}. Подробности — в загрузках", failedCount))
            seenFailed = failedCount
        }
        Box(Modifier.align(Alignment.TopStart).fillMaxWidth()) {
            titleBar(expanded) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (tab != 2) {
                Spacer(Modifier.width(36.dp)) // зеркало кнопки загрузок: поиск остаётся ровно по центру
                TitleSearch(
                    modifier = Modifier.onGloballyPositioned { searchBounds = it.boundsInRoot() },
                    query = url,
                    onQueryChange = {
                        url = it
                        showSuggestions = true
                        if (it.isNotBlank()) openSearch()
                    },
                    open = searchOpen,
                    onOpenChange = {
                        if (it) {
                            searchOpen = true
                            openSearch() // нажали на поиск сверху — сразу открывается окно поиска, вкладка не меняется
                        } else if (!searchSheet) {
                            searchOpen = false // пока окно поиска открыто, строка сверху не сворачивается (клики по фильтрам и результатам)
                        }
                    },
                    isLink = isLink,
                    busy = busy,
                    onSubmit = {
                        if (url.isNotBlank() && !busy) {
                            if (!isLink) openSearch()
                            action()
                        }
                    },
                    collapsedWidth = if (windowW >= 620.dp) 190.dp else 32.dp,
                    // по центру, не заходя на кнопки окна справа (и симметрично слева)
                    expandedWidth = (windowW - 200.dp).coerceIn(40.dp, 420.dp)
                )
                }
                Box(Modifier.onGloballyPositioned { dlButtonBounds = it.boundsInRoot() }) {
                TitleDownloads(
                    visible = dlVisible,
                    liveCount = liveCount,
                    failedCount = failedCount,
                    doneCount = dl.count { it.status == DlStatus.DONE },
                    progress = activeProgress / 100f,
                    onClick = {
                        // кнопка загрузок работает как поиск: выезжает шторка, вкладка остаётся прежней
                        searchSheet = false
                        searchOpen = false
                        dlOpen = !dlOpen
                    }
                )
                }
              }
            }
        }
    }

    if (importDialog) {
        AlertDialog(
            onDismissRequest = { if (!importing) importDialog = false },
            title = { Text(tr("Импорт плейлиста / канала / файла")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("Вставьте публичную ссылку на плейлист, канал, профиль или отдельный трек (в том числе Яндекс Музыки: плейлисты, «Мне нравится», альбомы). Также можно импортировать M3U, JSON, CSV или TXT. Дальше выберете, куда добавить: в библиотеку или в плейлист."))
                    OutlinedTextField(
                        value = importUrl,
                        onValueChange = { importUrl = it },
                        label = { Text(tr("Ссылка на коллекцию")) },
                        singleLine = true,
                        modifier = Modifier.trackTextFocus().fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { pickImportFile() },
                        enabled = !importing,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(tr("Выбрать файл M3U / JSON / CSV / TXT")) }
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
                                    if (PlaylistExtractor.supports(u)) {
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
                                        if (imported.isEmpty()) error = tr("По ссылке не найдено треков")
                                        results = imported
                                        importTarget = target
                                        importKeys = imported.map { it.url }.toSet()
                                        importedPlaylist = emptyList()
                                        nextPage = null
                                        searchedQuery = ""
                                    }
                                    openSearch()
                                    importUrl = ""
                                    importDialog = false
                                } catch (e: Exception) {
                                    AppLog.error("Failed to import collection URL $u", e)
                                    error = e.message ?: e.toString()
                                } finally { importing = false }
                            }
                        }
                    }
                ) { Text(tr("Импортировать")) }
            },
            dismissButton = {
                TextButton(onClick = { importDialog = false }) { Text(tr("Закрыть")) }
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
            onSave = { title, artist ->
                // при переименовании трек нельзя оставлять в очереди под старым путём
                if (sanitizeTrackName(title) != t.title) queue.remove(t.file.absolutePath)
                scope.launch {
                    val err = withContext(Dispatchers.IO) { applyTrackEdit(dir, store, t, title, artist) }
                    if (err != null) {
                        Toaster.show(err)
                    } else {
                        refreshLibrary()
                        editTarget = null
                        Toaster.show(tr("Изменения сохранены"))
                    }
                }
            }
        )
    }

    toDelete?.let { t ->
        DeleteTrackDialog(
            title = t.title,
            onDismiss = { toDelete = null },
            onDelete = {
                deleteTracks(listOf(t))
                toDelete = null
            }
        )
    }

    if (confirmDeleteSel) {
        val victims = tracks.filter { it.file.absolutePath in libSel }
        DeleteTracksDialog(
            count = victims.size,
            onDismiss = { confirmDeleteSel = false },
            onDelete = {
                deleteTracks(victims)
                libSel = emptySet()
                confirmDeleteSel = false
            }
        )
    }

    if (groupTargets.isNotEmpty()) {
        val finish = {
            groupTargets = emptyList()
            libSel = emptySet()
            groups = store.groups()
        }
        AddToPlaylistDialog(
            trackCount = groupTargets.size,
            playlists = groups.mapValues { it.value.size },
            newPlaylistName = newGroupName,
            onNameChange = { newGroupName = it },
            onAddToPlaylist = { name ->
                store.addToGroup(name, groupTargets)
                finish()
            },
            onCreatePlaylist = { name ->
                store.addToGroup(name, groupTargets)
                activeGroup = name
                finish()
            },
            onDismiss = { groupTargets = emptyList() }
        )
    }

    if (renameGroupDialog) {
        RenamePlaylistDialog(
            oldName = activeGroup,
            name = renameText,
            onNameChange = { renameText = it },
            onDismiss = { renameGroupDialog = false },
            onRename = { oldName, newName ->
                store.renameGroup(oldName, newName)
                groups = store.groups()
                groupCovers = store.groupCovers()
                activeGroup = newName
            }
        )
    }

    if (deleteGroupDialog) {
        DeletePlaylistDialog(
            name = activeGroup,
            onDismiss = { deleteGroupDialog = false },
            onDelete = {
                activeGroup?.let(store::deleteGroup)
                groups = store.groups()
                groupCovers = store.groupCovers()
                activeGroup = null
                deleteGroupDialog = false
            }
        )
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
        icon = { Icon(icon, label, Modifier.popOnChange(selected)) },
        label = { Text(label, fontSize = 10.sp, maxLines = 1, softWrap = false) }
    )
}