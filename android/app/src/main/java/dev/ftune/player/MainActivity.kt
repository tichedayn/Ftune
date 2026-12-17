package dev.ftune.player

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import coil.compose.AsyncImage
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import dev.ftune.player.importer.PlaylistTrack
import dev.ftune.player.importer.PlaylistImportManager
import dev.ftune.player.importer.PlaylistExtractor
import dev.ftune.player.importer.YandexMusicExtractor
import android.graphics.Bitmap

// ====================== Скачивание и поиск (NewPipeExtractor) ======================

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        NewPipe.init(NPDownloader)
        initAudioFx(this)
    }
}

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)
    private var sharedUrl by mutableStateOf<String?>(null)
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // новый заход в приложение (не поворот экрана) — обложки плейлистов выбираются заново
        if (savedInstanceState == null) CoverPick.renew()
        val dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC)!!

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({ controller = future.get() }, ContextCompat.getMainExecutor(this))

        handleIntent(intent)
        // язык ставится до первого кадра, чтобы интерфейс не мигал системным языком
        setAppLanguage(LibraryStore(this).language)

        setContent {
            val ctx = LocalContext.current
            val systemDark = isSystemInDarkTheme()
            val settingsStore = remember { LibraryStore(this@MainActivity) }
            var dark by rememberSaveable { mutableStateOf(settingsStore.dark ?: systemDark) }
            val notifLauncher =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= 33) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            var themeId by rememberSaveable { mutableStateOf(settingsStore.theme) }
            var dynamicOn by rememberSaveable { mutableStateOf(settingsStore.dynamicThemes) }
            val appTheme = AppTheme.byId(themeId).let { if (it == AppTheme.DYNAMIC) AppTheme.CLASSIC else it }
            val dynamicTheme = dynamicOn
            val dynamicPick = rememberDynamicTheme(dynamicTheme)
            val shownTheme = if (dynamicTheme) dynamicPick else appTheme
            val scheme = animatedScheme(appColorScheme(shownTheme, dark, ctx), if (dynamicTheme) DYNAMIC_FADE_MS else 350)

            AppMaterialTheme(colorScheme = scheme, shapes = appShapes(appTheme)) {
                Surface(Modifier.fillMaxSize()) {
                    val c = controller
                    if (c == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        Screen(
                            dir = dir,
                            player = c,
                            dark = dark,
                            onToggleTheme = {
                                dark = !dark
                                settingsStore.dark = dark
                            },
                            onSetDark = { dark = it },
                            theme = themeId,
                            dynamicThemes = dynamicOn,
                            onSetDynamicThemes = { dynamicOn = it; settingsStore.dynamicThemes = it },
                            onSetTheme = {
                                themeId = it
                                settingsStore.theme = it
                            },
                            sharedUrl = sharedUrl,
                            onSharedConsumed = { sharedUrl = null },
                            resumeTick = resumeTick
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
            sharedUrl = Regex("https?://\\S+").find(text)?.value ?: text
        }
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onDestroy()
    }
}

// ====================== Интерфейс ======================

/** Кэш декодированных обложек: уменьшены до нужного размера, число одновременных декодирований ограничено. */
object CoverCache {
    private val cache = object : android.util.LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 6).coerceAtMost(64L * 1024 * 1024).toInt()
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    private val gate = kotlinx.coroutines.sync.Semaphore(3)

    fun peek(key: String): ImageBitmap? = cache.get(key)

    fun key(file: File, maxSide: Int) = "${file.absolutePath}|${file.lastModified()}|$maxSide"

    suspend fun load(key: String, file: File, maxSide: Int): ImageBitmap? = gate.withPermit {
        cache.get(key)?.let { return@withPermit it }
        try {
            if (!file.exists()) return@withPermit null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (longest / (sample * 2) >= maxSide) sample *= 2
            val o = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, o)?.asImageBitmap()?.also { cache.put(key, it) }
        } catch (e: Exception) {
            null
        }
    }
}

@Composable

fun Cover(file: File?, modifier: Modifier, corner: Dp = 12.dp, iconSize: Dp = 28.dp, maxSide: Int = 512) {
    val key = file?.let { CoverCache.key(it, maxSide) }
    // Из кэша — сразу, без мигания и без повторного декодирования: раньше каждая обложка в списке
    // декодировалась заново при каждом возврате на вкладку и при смене трека, отсюда лаги.
    val bmp by produceState<ImageBitmap?>(initialValue = key?.let { CoverCache.peek(it) }, key1 = key) {
        if (key == null || file == null) { value = null; return@produceState }
        value = CoverCache.peek(key) ?: withContext(Dispatchers.IO) { CoverCache.load(key, file, maxSide) }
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
    resumeTick: Int
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val systemDark = isSystemInDarkTheme()
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    // пустая выдача поиска: показывается только в самом поиске, а не в общей строке статуса
    var searchEmpty by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf(loadTracks(dir)) }
    val store = remember { LibraryStore(ctx) }
    var copyToMusic by remember { mutableStateOf(store.copyToMusic) }
    var downloaded by remember { mutableStateOf(store.downloadedKeys()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var exportBusy by remember { mutableStateOf(false) }
    var exportMsg by remember { mutableStateOf<String?>(null) }
    var importMsg by remember { mutableStateOf<String?>(null) }
    // «группы» в коде — это плейлисты в интерфейсе
    var groups by remember { mutableStateOf(store.groups()) }
    var groupCovers by remember { mutableStateOf(store.groupCovers()) }
    var activeGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var libSel by remember { mutableStateOf<Set<String>>(emptySet()) }
    var libQuery by rememberSaveable { mutableStateOf("") }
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
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val libListState = rememberLazyListState() // не сбрасывается при переходе между вкладками
    var kind by rememberSaveable { mutableStateOf(SearchKind.MUSIC) }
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
    val openSearch: () -> Unit = { if (tab != 2) searchSheet = true }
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
    var repeatMode by remember { mutableIntStateOf(store.repeatMode) }
    var playingFrom by remember { mutableStateOf<String?>(store.lastSource) }
    val queue: QueueManager = remember(player) { QueueManager(player) }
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
    // При смене вкладки библиотека перечитывается в фоне (раньше это шло в потоке интерфейса: чтение папки
    // и всех .txt с исполнителями подвешивало переключение вкладок), а состояние меняется, только если что-то изменилось —
    // иначе весь список перекомпоновывался бы зря.
    LaunchedEffect(resumeTick, tab) {
        class Snap(
            val tracks: List<Track>,
            val downloaded: Set<String>,
            val groups: Map<String, List<String>>,
            val covers: Map<String, File>,
            val history: List<HistoryEntry>
        )
        val snap = withContext(Dispatchers.IO) {
            val fresh = loadTracks(dir)
            if (dir.listFiles() != null) {
                store.prune(fresh.map { it.file.nameWithoutExtension }.toSet())
            }
            Snap(fresh, store.downloadedKeys(), store.groups(), store.groupCovers(), store.history())
        }
        if (snap.tracks != tracks) tracks = snap.tracks
        if (snap.downloaded != downloaded) downloaded = snap.downloaded
        if (snap.groups != groups) groups = snap.groups
        if (snap.covers != groupCovers) groupCovers = snap.covers
        if (snap.history != history) history = snap.history
    }
    // Чиним длительность у скачанных HLS-треков (в заголовке там ~10 с); уже проверенные файлы пропускаются
    LaunchedEffect(tracks) {
        withContext(Dispatchers.IO) { tracks.forEach { Mp4Duration.repair(it.file) } }
    }

    // Своя обложка плейлиста (только у плейлистов); выбирается из галереи
    val pickCoverLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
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
    val addOwnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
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
    val addOwnTracks: () -> Unit = { addOwnLauncher.launch(arrayOf("audio/*", "application/ogg")) }
    // Применяет сохранённые настройки к интерфейсу и плееру (после импорта резервной копии)
    val applyStoredSettings: () -> Unit = {
        setAppLanguage(store.language)
        AudioFx.restore(store.eqEnabled, store.eqGains, store.crossfadeEnabled, store.crossfadeSec)
        copyToMusic = store.copyToMusic
        shuffle = store.shuffle
        queue.applyShuffle(shuffle)
        repeatMode = store.repeatMode
        queue.applyRepeat(repeatMode)
        PlaybackHub.modesChanged()
        libSort = LibSort.fromId(store.librarySort)
        store.dark?.let { onSetDark(it) }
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
    LaunchedEffect(tab, searchSheet) { if (tab != 2 && !searchSheet) closeImportResult() }
    // Закрыли выдвижной поиск — он сбрасывается целиком: запрос, результаты, подсказки, выбор
    val resetSearch: () -> Unit = {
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
    var prevTab by remember { mutableIntStateOf(tab) }
    LaunchedEffect(tab) {
        if (prevTab == 2 && tab != 2 && !searchSheet) resetSearch()
        if (prevTab == 1 && tab != 1) libQuery = ""
        prevTab = tab
    }

    val importFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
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
                        error = e.message ?: e.toString()
                    } finally { importing = false }
                }
            }
        }
    }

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
                        out.use { LibraryExport.write(format, it, snapshot, store) }
                    }
                    exportMsg = tr("Экспортировано треков: {0} ({1})", snapshot.size, format.name)
                } catch (e: Exception) {
                    exportMsg = tr("Ошибка экспорта: ") + (e.message ?: e.toString())
                }
                exportBusy = false
            }
        }
    }
    val zipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { runExport(it, ExportFormat.ZIP) }
    val jsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { runExport(it, ExportFormat.JSON) }
    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { runExport(it, ExportFormat.CSV) }
    val zipImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            destCallback = { target ->
                scope.launch {
                    exportBusy = true
                    importMsg = null
                    try {
                        val r = withContext(Dispatchers.IO) {
                            val input = ctx.contentResolver.openInputStream(uri)
                                ?: throw IllegalStateException(tr("Не удалось открыть файл"))
                            LibraryImport.importZip(input, dir, store)
                        }
                        if (target != null && r.bases.isNotEmpty()) {
                            store.addToGroup(target, r.bases.toList())
                        }
                        refreshLibrary()
                        if (r.state?.settings == true) applyStoredSettings()
                        importMsg = tr("Импортировано треков: {0}", r.imported) +
                                (if (r.skipped > 0) tr(", уже были: {0}", r.skipped) else "") +
                                (if (r.groupsRestored > 0) tr(", плейлистов восстановлено: {0}", r.groupsRestored) else "") +
                                (if (target != null) tr(". Добавлено в плейлист «{0}»", target) else tr(". Добавлено в библиотеку")) +
                                (if (r.state?.settings == true) tr(". Настройки, плейлисты и история восстановлены") else "")
                    } catch (e: Exception) {
                        importMsg = tr("Ошибка импорта: ") + (e.message ?: e.toString())
                    }
                    exportBusy = false
                }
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

    var currentId by remember { mutableStateOf(player.currentMediaItem?.mediaId) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    val repeatNow by rememberUpdatedState(repeatMode)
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

    val current = remember(tracks, currentId) { tracks.find { it.file.absolutePath == currentId } }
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
    val deleteTracks: (List<Track>) -> Unit = { list ->
        for (t in list) {
            queue.remove(t.file.absolutePath)
            t.file.delete()
            File(dir, t.file.nameWithoutExtension + ".jpg").delete()
            File(dir, t.file.nameWithoutExtension + ".txt").delete()
        }
        store.removeAll(list.map { it.file.nameWithoutExtension })
        libSel = libSel - list.map { it.file.absolutePath }.toSet()
        refreshLibrary()
    }

    // Обложки для плеера готовятся в фоне: на большой библиотеке нажатие на трек больше не подвешивает интерфейс
    val playJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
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
        if (wipeTracks) deleteTracks(tracks)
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
                    exportToMusic(ctx, file)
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
            searchEmpty = false
            error = null
            info = null
            showSuggestions = false
            try {
                val page = withContext(Dispatchers.IO) { searchYouTube(q, k) }
                results = page.items
                nextPage = page.next
                searchedQuery = q
                searchedKind = page.kind
                importedPlaylist = emptyList()
                importKeys = emptySet()
                importTarget = null
                searchEmpty = results.isEmpty()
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

    // Новая ошибка загрузки: коротко сообщаем сверху (значок загрузок при этом краснеет)
    var seenFailed by remember { mutableIntStateOf(0) }
    val failedNow = dl.count { it.status == DlStatus.FAILED }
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

    // Содержимое поиска: используется и во вкладке «Поиск», и в выдвижном окне
    val searchPane: @Composable (Modifier) -> Unit = { paneModifier ->
                LazyColumn(
                    paneModifier,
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
                                label = { Text(tr("Название песни или ссылка")) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    if (url.isNotBlank() && !busy) action()
                                }),
                                modifier = Modifier.fillMaxWidth(),
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (url.isNotEmpty()) {
                                            IconButton(onClick = {
                                                url = ""
                                                suggestions = emptyList()
                                            }) { Icon(Icons.Rounded.Close, tr("Очистить")) }
                                        }
                                        IconButton(
                                            enabled = url.isNotBlank() && !busy,
                                            onClick = action
                                        ) {
                                            Icon(
                                                if (isLink) Icons.Rounded.Download else Icons.Rounded.Search,
                                                if (isLink) tr("Скачать") else tr("Найти")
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
                                    Text(tr("Импортировать плейлист"))
                                }
                            }
                            if (searching) {
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                            if (searchEmpty && !searching && url.isNotBlank()) {
                                Text(
                                    tr("Ничего не найдено"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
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

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    when (tab) {
                        0 -> tr("Главная")
                        1 -> tr("Библиотека")
                        2 -> tr("Поиск")
                        3 -> tr("Настройки")
                        else -> tr("История")
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                // Кнопка загрузок видна, пока что-то качается, есть ошибки или недавно что-то менялось
                val dlVisible = dl.any { it.status != DlStatus.DONE } ||
                        (dl.isNotEmpty() && dlClock - lastDlActivity < 120_000)
                if (dlVisible) {
                    val liveCount = dl.count { it.status == DlStatus.ACTIVE || it.status == DlStatus.QUEUED }
                    val failedCount = dl.count { it.status == DlStatus.FAILED }
                    val errColor = MaterialTheme.colorScheme.error
                    val success = failedCount == 0 && liveCount == 0 && dl.any { it.status == DlStatus.DONE }
                    val green = androidx.compose.ui.graphics.Color(0xFF34A853)
                    // при ошибках значок краснеет, красное кольцо слегка пульсирует
                    val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "dl-err").animateFloat(
                        0.25f, 0.9f,
                        androidx.compose.animation.core.infiniteRepeatable(
                            androidx.compose.animation.core.tween(900),
                            androidx.compose.animation.core.RepeatMode.Reverse
                        ),
                        label = "dl-err-pulse"
                    )
                    // Один размер во всех состояниях; рамка, подсветка нажатия и кнопка совпадают по форме
                    val ring = when {
                        failedCount > 0 -> errColor.copy(alpha = pulse)
                        success -> green
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                        // значок-счётчик рисуется вне clip, чтобы круг его не обрезал
                        BadgedBox(badge = {
                            if (liveCount > 1) Badge(Modifier.offset(x = (-2).dp, y = 2.dp)) { Text("$liveCount", fontSize = 9.sp) }
                            else if (failedCount > 0) Badge(Modifier.offset(x = (-2).dp, y = 2.dp), containerColor = errColor) { Text("$failedCount", fontSize = 9.sp) }
                        }) {
                            Box(
                                Modifier.size(28.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { dlOpen = true }
                                    .border(1.5.dp, ring, androidx.compose.foundation.shape.CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Download, tr("Загрузки"),
                                    modifier = Modifier.size(16.dp),
                                    tint = when {
                                        failedCount > 0 -> errColor
                                        success -> green
                                        liveCount > 0 -> MaterialTheme.colorScheme.primary
                                        else -> LocalContentColor.current
                                    }
                                )
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.size(28.dp))
                }
            }

            // Короткий статус: сообщения и ошибки (ход загрузок — только в окне загрузок по значку)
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

            Column(Modifier.weight(1f).fillMaxWidth()) {
            if (tab == 0) {
                // ========================= Вкладка «Главная» =========================
                HomeTab(
                    modifier = Modifier.weight(1f),
                    tracks = tracks,
                    playlists = groups,
                    customCovers = groupCovers,
                    onOpenPlaylist = { name ->
                        activeGroup = name
                        libSel = emptySet()
                        tab = 1
                    },
                    onPlayPlaylist = playPlaylist,
                    onRenamePlaylist = { g -> activeGroup = g; renameText = g; renameGroupDialog = true },
                    onDeletePlaylist = { g -> activeGroup = g; deleteGroupDialog = true },
                    onCreatePlaylist = { name ->
                        store.addToGroup(name, emptyList())
                        groups = store.groups()
                    },
                    hasCurrent = current != null,
                    playingFrom = playingFrom,
                    isPlaying = isPlaying
                )
            } else if (tab == 1) {
                // ======================= Вкладка «Библиотека» =======================
                BackHandler(enabled = libSel.isNotEmpty()) { libSel = emptySet() }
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
                LazyColumn(Modifier.weight(1f), state = libListState, contentPadding = PaddingValues(bottom = 8.dp)) {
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
                            OutlinedTextField(
                                value = libQuery,
                                onValueChange = { libQuery = it },
                                placeholder = { Text(tr("Поиск по названию и исполнителю")) },
                                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                trailingIcon = {
                                    if (libQuery.isNotEmpty()) {
                                        IconButton(onClick = { libQuery = "" }) {
                                            Icon(Icons.Rounded.Close, tr("Очистить"))
                                        }
                                    }
                                },
                                singleLine = true,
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
                    item {
                        val g = activeGroup
                        var groupMenu by remember { mutableStateOf(false) }
                        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                        // Меню плейлиста — по зажатию заголовка (кнопки «⋮» больше нет)
                        Box(
                            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp)
                                .pressAndHold(
                                    onLongClick = if (g != null) {
                                        {
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                            groupMenu = true
                                        }
                                    } else null,
                                    onClick = {}
                                )
                        ) {
                            Text(
                                (g ?: tr("Все треки")) + (if (libQuery.isNotBlank()) tr(" · {0} из {1}", shownTracks.size, visibleTracks.size) else " · ${visibleTracks.size}"),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                            if (g != null) {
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
                                            text = { Text(tr("Сменить обложку…")) },
                                            onClick = {
                                                groupMenu = false
                                                pickCoverLauncher.launch("image/*")
                                            }
                                        )
                                        if (groupCovers.containsKey(g)) {
                                            DropdownMenuItem(
                                                text = { Text(tr("Сбросить обложку")) },
                                                onClick = {
                                                    groupMenu = false
                                                    store.clearGroupCover(g)
                                                    groupCovers = store.groupCovers()
                                                }
                                            )
                                        }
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
                    items(shownTracks, key = { it.file.absolutePath }, contentType = { "track" }) { t ->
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
                                android.widget.Toast.makeText(
                                    ctx, tr("Играть следующим: {0}", t.title), android.widget.Toast.LENGTH_SHORT
                                ).show()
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
                    copyToMusic = copyToMusic,
                    onCopyToMusic = {
                        copyToMusic = it
                        store.copyToMusic = it
                    },
                    language = currentAppLanguage(),
                    onSetLanguage = {
                        store.language = it
                        setAppLanguage(it)
                    },
                    onAddTracks = addOwnTracks,
                    trackCount = tracks.size,
                    totalBytes = totalBytes,
                    markedCount = downloaded.size,
                    exporting = exportBusy,
                    exportMessage = exportMsg,
                    onExport = launchExport,
                    onImportZip = {
                        zipImportLauncher.launch(
                            arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                        )
                    },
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
            }

            if (tab == 2 && pendingSel > 0) {
                SelectionBar(
                    count = pendingSel,
                    onDownload = startBatch,
                    onClear = { selected = emptySet() }
                )
            }

            if (current != null) {
                MiniPlayer(player, current, isPlaying, onOpen = { expanded = true })
            }

            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Rounded.Home, null) },
                    label = { Text(tr("Главная")) }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Rounded.LibraryMusic, null) },
                    label = { Text(tr("Библиотека")) }
                )
                NavigationBarItem(
                    selected = tab == 2 || searchSheet,
                    onClick = openSearch,
                    icon = { Icon(Icons.Rounded.Search, null) },
                    label = { Text(tr("Поиск")) }
                )
                NavigationBarItem(
                    selected = tab == 4,
                    onClick = { tab = 4 },
                    icon = { Icon(Icons.Rounded.History, null) },
                    label = { Text(tr("История")) }
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    icon = { Icon(Icons.Rounded.Settings, null) },
                    label = { Text(tr("Настройки")) }
                )
            }
        }

        if (dlOpen) {
            BackHandler { dlOpen = false }
            Surface(Modifier.fillMaxSize()) {
                DownloadsPanel(
                    modifier = Modifier.fillMaxSize().statusBarsPadding(),
                    downloads = dl,
                    activeProgress = activeProgress,
                    onStopDownloads = stopDownloads,
                    onRetry = retryEntry,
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
        }

        BackHandler(enabled = expanded) { expanded = false }
        AnimatedVisibility(
            visible = expanded,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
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
                onDelete = { current?.let { t -> toDelete = t } },
                onEdit = { current?.let { t -> editTarget = t } },
                onOpenLocation = {
                    current?.let { t ->
                        if (!openTrackLocation(ctx, t.file, copyToMusic)) {
                            android.widget.Toast.makeText(
                                ctx, tr("Файл: {0}", t.file.absolutePath), android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                },
                onToggleShuffle = toggleShuffle,
                onCycleRepeat = cycleRepeat,
                onClose = { expanded = false }
            )
        }
    }

    if (searchSheet) {
        SearchSheet(
            onDismiss = {
                searchSheet = false
                resetSearch()
            },
            onExpand = {
                searchSheet = false
                tab = 2
            },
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
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { importFileLauncher.launch(arrayOf("text/*", "application/json", "audio/x-mpegurl", "application/vnd.apple.mpegurl")) },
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

    toDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(tr("Удалить трек?")) },
            text = { Text(t.title) },
            confirmButton = {
                TextButton(onClick = {
                    deleteTracks(listOf(t))
                    toDelete = null
                }) { Text(tr("Удалить")) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(tr("Отмена")) } }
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
                        android.widget.Toast.makeText(ctx, err, android.widget.Toast.LENGTH_LONG).show()
                    } else {
                        refreshLibrary()
                        editTarget = null
                        android.widget.Toast.makeText(ctx, tr("Изменения сохранены"), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (confirmDeleteSel) {
        val victims = tracks.filter { it.file.absolutePath in libSel }
        AlertDialog(
            onDismissRequest = { confirmDeleteSel = false },
            title = { Text(tr("Удалить {0} трек(ов)?", victims.size)) },
            text = { Text(tr("Файлы будут удалены с устройства без возможности восстановления.")) },
            confirmButton = {
                TextButton(onClick = {
                    deleteTracks(victims)
                    libSel = emptySet()
                    confirmDeleteSel = false
                }) { Text(tr("Удалить")) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteSel = false }) { Text(tr("Отмена")) } }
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
            title = { Text(tr("В плейлист ({0})", groupTargets.size)) },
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
                        label = { Text(tr("Новый плейлист")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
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
                ) { Text(tr("Создать")) }
            },
            dismissButton = { TextButton(onClick = { groupTargets = emptyList() }) { Text(tr("Отмена")) } }
        )
    }

    if (renameGroupDialog) {
        val old = activeGroup
        AlertDialog(
            onDismissRequest = { renameGroupDialog = false },
            title = { Text(tr("Переименовать плейлист")) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank() && old != null,
                    onClick = {
                        if (old != null) {
                            store.renameGroup(old, renameText.trim())
                            groupCovers = store.groupCovers()
                            groups = store.groups()
                            activeGroup = renameText.trim()
                        }
                        renameGroupDialog = false
                    }
                ) { Text(tr("Сохранить")) }
            },
            dismissButton = { TextButton(onClick = { renameGroupDialog = false }) { Text(tr("Отмена")) } }
        )
    }

    if (deleteGroupDialog) {
        val g = activeGroup
        AlertDialog(
            onDismissRequest = { deleteGroupDialog = false },
            title = { Text(tr("Удалить плейлист «{0}»?", g.orEmpty())) },
            text = { Text(tr("Сами треки останутся в библиотеке.")) },
            confirmButton = {
                TextButton(onClick = {
                    if (g != null) store.deleteGroup(g)
                    groupCovers = store.groupCovers()
                    groups = store.groups()
                    activeGroup = null
                    deleteGroupDialog = false
                }) { Text(tr("Удалить")) }
            },
            dismissButton = { TextButton(onClick = { deleteGroupDialog = false }) { Text(tr("Отмена")) } }
        )
    }
}
