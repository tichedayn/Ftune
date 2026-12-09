package com.example.a1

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
import com.example.a1.importer.PlaylistTrack
import com.example.a1.importer.PlaylistImportManager
import com.example.a1.importer.PlaylistExtractor
import com.example.a1.importer.YandexMusicExtractor
import android.graphics.Bitmap

// ====================== Скачивание и поиск (NewPipeExtractor) ======================

object NPDownloader : Downloader() {
    const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

    val client: OkHttpClient = OkHttpClient.Builder()
        .readTimeout(30, TimeUnit.SECONDS)
        .connectTimeout(30, TimeUnit.SECONDS)
        .build()

    override fun execute(request: Request): Response {
        val method = request.httpMethod()
        val data = request.dataToSend()
        val body = when {
            data != null -> data.toRequestBody()
            method == "POST" -> ByteArray(0).toRequestBody()
            else -> null
        }
        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(method, body)
            .header("User-Agent", UA)
        for ((name, values) in request.headers()) {
            builder.removeHeader(name)
            for (v in values) builder.addHeader(name, v)
        }
        client.newCall(builder.build()).execute().use { resp ->
            if (resp.code == 429) {
                throw ReCaptchaException("YouTube просит проверку (429)", request.url())
            }
            return Response(
                resp.code,
                resp.message,
                resp.headers.toMultimap(),
                resp.body?.string(),
                resp.request.url.toString()
            )
        }
    }
}





fun fetchChunked(url: String, out: File, onProgress: (Float) -> Unit) {
    val chunk = 1_048_576L
    var start = 0L
    var total = -1L
    out.outputStream().use { os ->
        while (total < 0 || start < total) {
            val end = start + chunk - 1
            val req = okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", NPDownloader.UA)
                .header("Range", "bytes=$start-$end")
                .build()
            NPDownloader.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw Exception("Сервер ответил: HTTP ${r.code}")
                val cr = r.header("Content-Range")
                if (cr != null) total = cr.substringAfter('/').toLongOrNull() ?: -1L
                val bytes = (r.body ?: throw Exception("Пустой ответ")).bytes()
                if (bytes.isEmpty()) throw Exception("Пустой ответ")
                os.write(bytes)
                start += bytes.size
                if (r.code == 200) total = start
            }
            if (total < 0) throw Exception("Не удалось определить размер файла")
            onProgress(start * 100f / total)
        }
    }
}

// Обложка (jpg) и автор (txt) рядом с файлом
fun saveExtras(info: StreamInfo, dir: File, base: String) {
    try {
        val thumb = info.thumbnails.maxByOrNull { it.height }?.url
        if (thumb != null) {
            val rq = okhttp3.Request.Builder().url(thumb).header("User-Agent", NPDownloader.UA).build()
            NPDownloader.client.newCall(rq).execute().use { r ->
                if (r.isSuccessful) File(dir, "$base.jpg").writeBytes(r.body!!.bytes())
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    try {
        val artist = (info.uploaderName ?: "").removeSuffix(" - Topic")
        File(dir, "$base.txt").writeText(artist)
    } catch (e: Exception) {
        e.printStackTrace()
    }
}
// Собирает НЕзашифрованный HLS-поток в один файл. Возвращает расширение: m4a, mp3, aac или ts.
fun fetchHls(playlistUrl: String, out: File, onProgress: (Float) -> Unit): String {
    fun getText(u: String): String {
        val rq = okhttp3.Request.Builder().url(u).header("User-Agent", NPDownloader.UA).build()
        return NPDownloader.client.newCall(rq).execute().use { r ->
            if (!r.isSuccessful) throw Exception("Сервер ответил: HTTP ${r.code}")
            r.body?.string() ?: throw Exception("Пустой плейлист")
        }
    }

    fun resolve(base: String, line: String): String =
        if (line.startsWith("http")) line
        else base.substringBefore('?').substringBeforeLast('/') + "/" + line

    var plUrl = playlistUrl
    var text = getText(plUrl)

    // Если дали список вариантов качества, берём первый
    if (text.contains("#EXT-X-STREAM-INF")) {
        val variant = text.lineSequence().map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
            ?: throw Exception("Пустой плейлист потока")
        plUrl = resolve(plUrl, variant)
        text = getText(plUrl)
    }

    // Зашифрованные потоки не поддерживаем
    for (raw in text.lineSequence()) {
        val l = raw.trim()
        if (l.startsWith("#EXT-X-KEY") && !l.contains("METHOD=NONE")) {
            throw Exception("Поток защищён шифрованием, такой трек скачать нельзя")
        }
    }

    val initUri = Regex("#EXT-X-MAP:.*URI=\"([^\"]+)\"").find(text)?.groupValues?.get(1)
    val segs = text.lineSequence().map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { resolve(plUrl, it) }
        .toList()
    if (segs.isEmpty()) throw Exception("Пустой плейлист потока")

    val ext = if (initUri != null) {
        "m4a"
    } else {
        val p = segs[0].substringBefore('?').lowercase()
        when {
            p.endsWith(".mp3") -> "mp3"
            p.endsWith(".aac") -> "aac"
            p.endsWith(".ts") -> "ts"
            else -> "m4a"
        }
    }

    val parts = ArrayList<String>()
    if (initUri != null) parts += resolve(plUrl, initUri)
    parts += segs

    out.outputStream().use { os ->
        parts.forEachIndexed { i, u ->
            val req = okhttp3.Request.Builder().url(u).header("User-Agent", NPDownloader.UA).build()
            NPDownloader.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw Exception("Сервер ответил: HTTP ${r.code}")
                os.write((r.body ?: throw Exception("Пустой ответ")).bytes())
            }
            onProgress((i + 1) * 100f / parts.size)
        }
    }
    return ext
}

fun downloadAudio(videoUrl: String, dir: File, onProgress: (Float) -> Unit): File {
    val info = StreamInfo.getInfo(videoUrl)
    val progressive = info.audioStreams
        .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        .sortedWith(
            compareByDescending<AudioStream> { it.format == MediaFormat.M4A }
                .thenByDescending { it.averageBitrate }
        )
    val hls = info.audioStreams
        .filter {
            it.isUrl && it.deliveryMethod == DeliveryMethod.HLS &&
                    (it.format == MediaFormat.MP3 || it.format == MediaFormat.M4A)
        }
        .sortedByDescending { it.averageBitrate }

    if (progressive.isEmpty() && hls.isEmpty()) {
        val all = info.audioStreams.joinToString { "${it.format?.name ?: "?"}/${it.deliveryMethod}" }
        throw Exception(
            "Не найден подходящий аудиопоток. Доступно: " + (if (all.isEmpty()) "ничего" else all)
        )
    }

    val safe = info.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(100)
        .ifEmpty { "track" }
    val candidates = progressive.map { it to false } + hls.map { it to true }
    var last: Exception? = null
    for ((s, isHls) in candidates) {
        val tmp = File(dir, "$safe.part")
        try {
            val ext = if (isHls) {
                fetchHls(s.content, tmp, onProgress)
            } else {
                fetchChunked(s.content, tmp, onProgress)
                s.format?.suffix ?: "m4a"
            }
            val out = File(dir, "$safe.$ext")
            if (out.exists()) out.delete()
            tmp.renameTo(out)
            // у HLS-файлов в заголовке длительность первого фрагмента (~10 с): исправляем
            Mp4Duration.repair(out)
            saveExtras(info, dir, safe)
            return out
        } catch (e: Exception) {
            tmp.delete()
            last = e
        }
    }
    throw last ?: Exception("Не удалось скачать")
}
fun applyPlaylistMetadata(
    downloaded: File,
    track: PlaylistTrack,
    dir: File
): File {

    val safeName = track.title
        .replace(Regex("""[\\/:*?"<>|]"""), "_")
        .trim()
        .take(100)
        .ifEmpty { "track" }

    var target = File(dir, "$safeName.${downloaded.extension}")
    var number = 2

    while (target.exists() && target.absolutePath != downloaded.absolutePath) {
        target = File(
            dir,
            "$safeName ($number).${downloaded.extension}"
        )
        number++
    }

    val oldBase = downloaded.nameWithoutExtension

    if (!downloaded.renameTo(target)) {
        throw Exception("Не удалось переименовать аудиофайл")
    }

    File(dir, "$oldBase.txt").delete()
    File(dir, "$oldBase.jpg").delete()

    val newBase = target.nameWithoutExtension

    File(dir, "$newBase.txt").writeText(track.artist)

    track.artworkUrl?.let { imageUrl ->
        try {
            val request = okhttp3.Request.Builder()
                .url(imageUrl)
                .header("User-Agent", NPDownloader.UA)
                .build()

            NPDownloader.client.newCall(request).execute().use {
                if (it.isSuccessful) {
                    File(dir, "$newBase.jpg")
                        .writeBytes(it.body!!.bytes())
                }
            }
        } catch (_: Exception) {
        }
    }

    return target
}

// ====================== Модель и файлы ======================

/** stamp меняется при замене обложки/автора, чтобы интерфейс перерисовал трек, даже если пути те же. */
data class Track(val file: File, val title: String, val artist: String, val cover: File?, val stamp: Long = 0L)

val AUDIO_EXT = setOf("m4a", "webm", "opus", "ogg", "oga", "mp3", "flac", "wav", "aac")

fun loadTracks(dir: File): List<Track> =
    (dir.listFiles() ?: emptyArray())
        .filter { it.extension.lowercase() in AUDIO_EXT }
        .sortedBy { it.name.lowercase() }
        .map { f ->
            val base = f.nameWithoutExtension
            val cover = File(dir, "$base.jpg").takeIf { it.exists() }
            val txt = File(dir, "$base.txt").takeIf { it.exists() }
            val artist = try {
                txt?.readText()?.trim() ?: ""
            } catch (e: Exception) {
                ""
            }
            Track(f, base, artist, cover, (cover?.lastModified() ?: 0L) + (txt?.lastModified() ?: 0L))
        }

private val artCache = HashMap<String, ByteArray?>()

fun loadArtwork(file: File?): ByteArray? {
    if (file == null || !file.exists()) return null
    return artCache.getOrPut(file.absolutePath + ":" + file.lastModified()) {
        try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@getOrPut null
            val scale = 512f / maxOf(bmp.width, bmp.height)
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true
                )
            } else bmp
            val out = java.io.ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        } catch (e: Exception) {
            null
        }
    }
}

fun Track.toItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(file.absolutePath)
        .setUri(Uri.fromFile(file))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist.ifEmpty { null })
                .apply {
                    loadArtwork(cover)?.let {
                        setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    }
                }
                .build()
        )
        .build()

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

fun exportToMusic(ctx: Context, file: File) {
    if (Build.VERSION.SDK_INT < 29) return
    val mime = when (file.extension.lowercase()) {
        "webm" -> "audio/webm"
        "opus", "ogg", "oga" -> "audio/ogg"
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "wav" -> "audio/x-wav"
        "aac" -> "audio/aac"
        else -> "audio/mp4"
    }
    val values = ContentValues().apply {
        put(MediaStore.Audio.Media.DISPLAY_NAME, file.name)
        put(MediaStore.Audio.Media.MIME_TYPE, mime)
        put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/TubeAudio")
        put(MediaStore.Audio.Media.IS_PENDING, 1)
    }
    val resolver = ctx.contentResolver
    val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return
    resolver.openOutputStream(uri)?.use { out ->
        file.inputStream().use { it.copyTo(out) }
    }
    values.clear()
    values.put(MediaStore.Audio.Media.IS_PENDING, 0)
    resolver.update(uri, values, null, null)
}

// ====================== Приложение, сервис, активность ======================

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        NewPipe.init(NPDownloader)
    }
}

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        session = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)
    private var sharedUrl by mutableStateOf<String?>(null)
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC)!!

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({ controller = future.get() }, ContextCompat.getMainExecutor(this))

        handleIntent(intent)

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

            val scheme = when {
                Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(ctx)
                Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(ctx)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }

            MaterialTheme(colorScheme = scheme) {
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

@Composable

fun Cover(file: File?, modifier: Modifier, corner: Dp = 12.dp, iconSize: Dp = 28.dp) {
    val bmp by produceState<ImageBitmap?>(initialValue = null, key1 = file?.absolutePath, key2 = file?.lastModified()) {
        value = withContext(Dispatchers.IO) {
            try {
                if (file != null && file.exists()) {
                    val o = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeFile(file.absolutePath, o)?.asImageBitmap()
                } else null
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
    player: Player,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    onSetDark: (Boolean) -> Unit,
    sharedUrl: String?,
    onSharedConsumed: () -> Unit,
    resumeTick: Int
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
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
    var playingFrom by remember { mutableStateOf<String?>(null) }
    val queue: QueueManager = remember(player) { QueueManager(player) }
    LaunchedEffect(player) {
        queue.shuffle = shuffle
        player.shuffleModeEnabled = false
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
    LaunchedEffect(resumeTick, tab) { refreshLibrary() }
    // Чиним длительность у скачанных HLS-треков (в заголовке там ~10 с); уже проверенные файлы пропускаются
    LaunchedEffect(tracks) {
        withContext(Dispatchers.IO) { tracks.forEach { Mp4Duration.repair(it.file) } }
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
        copyToMusic = store.copyToMusic
        shuffle = store.shuffle
        queue.applyShuffle(shuffle)
        repeatMode = store.repeatMode
        queue.applyRepeat(repeatMode)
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
    LaunchedEffect(tab) { if (tab != 2) closeImportResult() }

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
                                ?: throw IllegalStateException("Не удалось открыть файл")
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

    val runExport: (Uri?, ExportFormat) -> Unit = { uri, format ->
        if (uri != null) {
            val snapshot = tracks
            scope.launch {
                exportBusy = true
                exportMsg = null
                try {
                    withContext(Dispatchers.IO) {
                        val out = ctx.contentResolver.openOutputStream(uri, "wt")
                            ?: throw IllegalStateException("Не удалось открыть файл для записи")
                        out.use { LibraryExport.write(format, it, snapshot, store) }
                    }
                    exportMsg = "Экспортировано треков: ${snapshot.size} (${format.name})"
                } catch (e: Exception) {
                    exportMsg = "Ошибка экспорта: " + (e.message ?: e.toString())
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
                                ?: throw IllegalStateException("Не удалось открыть файл")
                            LibraryImport.importZip(input, dir, store)
                        }
                        if (target != null && r.bases.isNotEmpty()) {
                            store.addToGroup(target, r.bases.toList())
                        }
                        refreshLibrary()
                        if (r.state?.settings == true) applyStoredSettings()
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

    // История: трек засчитывается, если играет дольше 5 секунд
    LaunchedEffect(currentId) {
        val id = currentId ?: return@LaunchedEffect
        delay(5_000)
        if (currentId == id && tracks.any { it.file.absolutePath == id }) {
            store.addHistory(File(id).nameWithoutExtension)
            history = store.history()
        }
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
        for (t in list) {
            queue.remove(t.file.absolutePath)
            t.file.delete()
            File(dir, t.file.nameWithoutExtension + ".jpg").delete()
            File(dir, t.file.nameWithoutExtension + ".txt").delete()
            store.remove(t.file.nameWithoutExtension)
        }
        libSel = libSel - list.map { it.file.absolutePath }.toSet()
        refreshLibrary()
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

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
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
                BackHandler(enabled = libSel.isNotEmpty()) { libSel = emptySet() }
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
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 8.dp)) {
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
                                modifier = Modifier.weight(1f)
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
                    item {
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
                                android.widget.Toast.makeText(
                                    ctx, "Играть следующим: ${t.title}", android.widget.Toast.LENGTH_SHORT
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
                                modifier = Modifier.fillMaxWidth(),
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
                    copyToMusic = copyToMusic,
                    onCopyToMusic = {
                        copyToMusic = it
                        store.copyToMusic = it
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

            if (current != null) {
                MiniPlayer(player, current, isPlaying, onOpen = { expanded = true })
            }

            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Rounded.Home, null) },
                    label = { Text("Главная") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Rounded.LibraryMusic, null) },
                    label = { Text("Библиотека") }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.Rounded.Search, null) },
                    label = { Text("Поиск") }
                )
                NavigationBarItem(
                    selected = tab == 4,
                    onClick = { tab = 4 },
                    icon = { Icon(Icons.Rounded.History, null) },
                    label = { Text("История") }
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    icon = { Icon(Icons.Rounded.Settings, null) },
                    label = { Text("Настройки") }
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
                        tab = 2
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
                source = playingFrom ?: "Вся библиотека",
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
                                ctx, "Файл: ${t.file.absolutePath}", android.widget.Toast.LENGTH_LONG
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
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { importFileLauncher.launch(arrayOf("text/*", "application/json", "audio/x-mpegurl", "application/vnd.apple.mpegurl")) },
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
                        android.widget.Toast.makeText(ctx, err, android.widget.Toast.LENGTH_LONG).show()
                    } else {
                        refreshLibrary()
                        editTarget = null
                        android.widget.Toast.makeText(ctx, "Изменения сохранены", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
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
                    modifier = Modifier.fillMaxWidth()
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

/** Пытается открыть папку Music/TubeAudio в файловом менеджере. false — не получилось (или копии в «Музыке» нет). */
fun openTrackLocation(ctx: Context, file: File, copiedToMusic: Boolean): Boolean {
    if (!copiedToMusic || Build.VERSION.SDK_INT < 29) return false
    return try {
        val uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3AMusic%2FTubeAudio")
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "vnd.android.document/directory")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(i)
        true
    } catch (e: Exception) {
        false
    }
}
