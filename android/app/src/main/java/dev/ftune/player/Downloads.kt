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

object NPDownloader : Downloader() {
    const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

    private val plainClient: OkHttpClient = OkHttpClient.Builder()
        .readTimeout(30, TimeUnit.SECONDS)
        .connectTimeout(30, TimeUnit.SECONDS)
        .dns(Ipv4FirstDns)
        .build()

    val client: OkHttpClient = plainClient.newBuilder()
        .addInterceptor(CompatFallbackInterceptor(lazy { compatClient(plainClient) }))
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
                throw ReCaptchaException(tr("YouTube просит проверку (429)"), request.url())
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
                .header("User-Agent", streamUserAgent(url, NPDownloader.UA))
                .header("Range", "bytes=$start-$end")
                .build()
            NPDownloader.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw Exception(tr("Сервер ответил: HTTP {0}", r.code))
                val cr = r.header("Content-Range")
                if (cr != null) total = cr.substringAfter('/').toLongOrNull() ?: -1L
                val bytes = (r.body ?: throw Exception(tr("Пустой ответ"))).bytes()
                if (bytes.isEmpty()) throw Exception(tr("Пустой ответ"))
                os.write(bytes)
                start += bytes.size
                if (r.code == 200) total = start
            }
            if (total < 0) throw Exception(tr("Не удалось определить размер файла"))
            onProgress(start * 100f / total)
        }
    }
}

// Обложка (jpg) и автор (txt) рядом с файлом
fun saveExtras(info: StreamInfo, dir: File, base: String, parsed: ParsedName? = null) {
    writeSourceInfo(dir, base, info.url, info.name, info.uploaderName)
    var savedArtist = ""
    try {
        val channel = (info.uploaderName ?: "").removeSuffix(" - Topic")
        // с очисткой названия исполнитель берётся из заголовка («Артист - Название»), а канал — запасной
        val artist = if (parsed?.exact == true) parsed.artist else if (parsed != null) {
            val who = parsed.artist.ifBlank { channel }
            verifiedArtist(if (parsed.artist.isNotBlank()) parsed.artist + " - " + parsed.title else parsed.title, who)
        } else verifiedArtist(info.name, channel)
        savedArtist = artist
        File(dir, "$base.txt").writeText(artist)
    } catch (e: Exception) {
        e.printStackTrace()
    }
    // обложка: сначала официальная квадратная, если нашлась, иначе кадр из ролика
    val name = parsed ?: videoTrackName(info.name, info.uploaderName, info.description?.content)
    val official = officialCoverUrl(info.url, name.title, savedArtist.ifBlank { name.artist }, info.duration)
    val video = info.thumbnails.maxByOrNull { it.height }?.url
    for (url in listOfNotNull(official, video)) {
        try {
            val rq = okhttp3.Request.Builder().url(url).header("User-Agent", NPDownloader.UA).build()
            val saved = NPDownloader.client.newCall(rq).execute().use { r ->
                if (r.isSuccessful) File(dir, "$base.jpg").writeBytes(r.body!!.bytes())
                r.isSuccessful
            }
            if (saved) break
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
// Собирает НЕзашифрованный HLS-поток в один файл. Возвращает расширение: m4a, mp3, aac или ts.
fun fetchHls(playlistUrl: String, out: File, onProgress: (Float) -> Unit): String {
    fun getText(u: String): String {
        val rq = okhttp3.Request.Builder().url(u).header("User-Agent", streamUserAgent(u, NPDownloader.UA)).build()
        return NPDownloader.client.newCall(rq).execute().use { r ->
            if (!r.isSuccessful) throw Exception(tr("Сервер ответил: HTTP {0}", r.code))
            r.body?.string() ?: throw Exception(tr("Пустой плейлист"))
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
            ?: throw Exception(tr("Пустой плейлист потока"))
        plUrl = resolve(plUrl, variant)
        text = getText(plUrl)
    }

    // Зашифрованные потоки не поддерживаем
    for (raw in text.lineSequence()) {
        val l = raw.trim()
        if (l.startsWith("#EXT-X-KEY") && !l.contains("METHOD=NONE")) {
            throw Exception(tr("Поток защищён шифрованием, такой трек скачать нельзя"))
        }
    }

    val initUri = Regex("#EXT-X-MAP:.*URI=\"([^\"]+)\"").find(text)?.groupValues?.get(1)
    val segs = text.lineSequence().map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { resolve(plUrl, it) }
        .toList()
    if (segs.isEmpty()) throw Exception(tr("Пустой плейлист потока"))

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
            val req = okhttp3.Request.Builder().url(u).header("User-Agent", streamUserAgent(u, NPDownloader.UA)).build()
            NPDownloader.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw Exception(tr("Сервер ответил: HTTP {0}", r.code))
                os.write((r.body ?: throw Exception(tr("Пустой ответ"))).bytes())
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
            tr("Не найден подходящий аудиопоток. Доступно: ") + (if (all.isEmpty()) tr("ничего") else all)
        )
    }

    // название и исполнитель из заголовка ролика; выключается в настройках
    val parsed = if (AutoNames.enabled) videoTrackName(info.name, info.uploaderName, info.description?.content) else null
    val safe = if (parsed == null) info.name.replace(Regex("[\\/:*?\"<>|]"), "_").trim().take(100).ifEmpty { "track" }
        else freeTrackBase(
            dir,
            cleanBase(parsed.title).ifEmpty { "track" },
            parsed.artist.takeIf { it.isNotBlank() }?.let { cleanBase(it + " - " + parsed.title) },
            info.url, AUDIO_EXT
        )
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
            saveExtras(info, dir, safe, parsed)
            return out
        } catch (e: Exception) {
            tmp.delete()
            last = e
        }
    }
    throw last ?: Exception(tr("Не удалось скачать"))
}
fun applyPlaylistMetadata(
    downloaded: File,
    track: PlaylistTrack,
    dir: File
): File {

    // Убираем имя исполнителя/автора из начала заголовка, чтобы оно не дублировалось в имени файла.
    // На SoundCloud трек часто заливает не сам исполнитель: тогда автор берётся из «Автор - Название»
    // и убирается из названия, а не подменяется именем загрузившего.
    val thirdParty = track.source.equals("SoundCloud", ignoreCase = true)
    val parsedName = cleanTrackName(track.title, uploader = track.artist, knownArtist = track.artist.takeUnless { thirdParty })
    val cleanTitle = parsedName.title
    val artistName = if (thirdParty) parsedName.artist.ifBlank { track.artist } else track.artist
    val safeName = cleanTitle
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
        throw Exception(tr("Не удалось переименовать аудиофайл"))
    }

    File(dir, "$oldBase.txt").delete()

    val newBase = target.nameWithoutExtension
    // своя обложка сервиса (ниже) заменит эту; если её нет, остаётся уже скачанная
    val oldCover = File(dir, "$oldBase.jpg")
    if (newBase != oldBase && oldCover.exists()) {
        File(dir, "$newBase.jpg").delete()
        oldCover.renameTo(File(dir, "$newBase.jpg"))
    }
    val oldInfo = File(dir, "$oldBase.info")
    if (oldInfo.exists()) oldInfo.renameTo(File(dir, "$newBase.info"))
    writeImportSourceInfo(dir, newBase, track)

    File(dir, "$newBase.txt").writeText(artistName)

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
        } catch (loggedError: Exception) { AppLog.error("Caught exception in Downloads.applyPlaylistMetadata", loggedError) }
    }

    return target
}

// ====================== Модель и файлы ======================
