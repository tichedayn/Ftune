package dev.ftune.player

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
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.schabi.newpipe.extractor.Page
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ====================== Интерфейс ======================

// Кэш ограничен по объёму, а не по числу: из 16 штук обложки главной вытеснялись строками библиотеки,
// и при возврате с экрана плейлиста их приходилось заново читать и декодировать (лаги и пустые кадры).
private const val COVER_CACHE_BYTES = 160L * 1024 * 1024
private var coverCacheBytes = 0L
private val coverCache = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean {
        if (coverCacheBytes <= COVER_CACHE_BYTES || size <= 1) return false
        coverCacheBytes -= eldest!!.value.width.toLong() * eldest.value.height * 4
        return true
    }
    override fun put(key: String, value: ImageBitmap): ImageBitmap? {
        val prev = super.put(key, value)
        coverCacheBytes += value.width.toLong() * value.height * 4
        if (prev != null) coverCacheBytes -= prev.width.toLong() * prev.height * 4
        return prev
    }
}

/**
 * Декодирует обложку сразу в уменьшенном виде (по длинной стороне не больше [maxSide]).
 * Раньше каждая обложка грузилась в полном размере (у YouTube это 1280x720) и все строки списка
 * декодировались параллельно прямо во время анимации открытия плейлиста — отсюда лаги.
 */
private fun decodeCoverScaled(bytes: ByteArray, maxSide: Int): ImageBitmap? = try {
    val src = org.jetbrains.skia.Image.makeFromEncoded(bytes)
    val longest = maxOf(src.width, src.height)
    if (longest <= maxSide) {
        src.toComposeImageBitmap()
    } else {
        val k = maxSide.toFloat() / longest
        val w = (src.width * k).toInt().coerceAtLeast(1)
        val h = (src.height * k).toInt().coerceAtLeast(1)
        val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(w, h)
        // сглаженное уменьшение: без него мелкие детали рябят и «ступенятся»
        surface.canvas.drawImageRect(
            src,
            org.jetbrains.skia.Rect.makeWH(src.width.toFloat(), src.height.toFloat()),
            org.jetbrains.skia.Rect.makeWH(w.toFloat(), h.toFloat()),
            org.jetbrains.skia.FilterMipmap(org.jetbrains.skia.FilterMode.LINEAR, org.jetbrains.skia.MipmapMode.LINEAR),
            null,
            true
        )
        surface.makeImageSnapshot().toComposeImageBitmap()
    }
} catch (e: Throwable) {
    null
}

// не больше двух одновременных декодирований: иначе они забивают процессор во время анимаций
private val coverGate = kotlinx.coroutines.sync.Semaphore(2)

private fun coverKey(file: File, maxSide: Int) = "${file.absolutePath}:${file.lastModified()}:$maxSide"

private suspend fun loadCover(file: File, maxSide: Int): ImageBitmap? {
    val key = coverKey(file, maxSide)
    synchronized(coverCache) { coverCache[key] }?.let { return it }
    return coverGate.withPermit {
        synchronized(coverCache) { coverCache[key] } ?: withContext(Dispatchers.IO) {
            try {
                if (file.exists()) decodeCoverScaled(file.readBytes(), maxSide) else null
            } catch (e: Exception) {
                null
            }
        }?.also { synchronized(coverCache) { coverCache[key] = it } }
    }
}

/** Заранее кладёт обложки в кэш (в фоне), чтобы экран плейлиста открывался без декодирования на лету. */
suspend fun prefetchCovers(files: List<File>, maxSide: Int = 640) {
    for (f in files) loadCover(f, maxSide)
}

/** Обложка из файла; недавно показанные берутся из памяти сразу, без пустого кадра. */
@Composable
fun rememberCover(file: File?, maxSide: Int = 640): ImageBitmap? {
    val key = file?.let { coverKey(it, maxSide) }
    val bmp by produceState(key?.let { k -> synchronized(coverCache) { coverCache[k] } }, key) {
        value = if (file == null) null else loadCover(file, maxSide)
    }
    return bmp
}

@Composable
fun Cover(file: File?, modifier: Modifier, corner: Dp = 12.dp, iconSize: Dp = 28.dp, maxSide: Int = 640) {
    val bmp = rememberCover(file, maxSide)
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        if (b != null) {
            Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
        } else {
            Icon(
                Icons.Rounded.MusicNote, null,
                Modifier.size(iconSize),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
