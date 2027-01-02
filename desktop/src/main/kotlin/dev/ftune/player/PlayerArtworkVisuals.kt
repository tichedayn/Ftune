package dev.ftune.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val blurCache = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 16
}

/** Сторона уменьшенной копии, которая лежит на диске рядом с кэшем; хватает с запасом для BLUR_SIDE. */
private const val PREVIEW_SIDE = 64

/** Сторона уменьшенной копии для фона. Чем меньше, тем дешевле размытие; на весь экран копия всё равно растягивается. */
private const val BLUR_SIDE = 32

/** Радиус размытия в пикселях копии (подобран так, чтобы вид остался как у 96×96 с радиусом 5). */
private const val BLUR_SIGMA = 1.7f

/** При быстром переключении треков размытие считается только для последнего, после этой паузы. */
private const val BLUR_DEBOUNCE_MS = 150L

/** Сколько превью хранить на диске; при превышении самые старые удаляются. */
private const val PREVIEW_KEEP = 400

private val previewDir: File by lazy {
    // прежняя папка копила копии одной и той же картинки (имя зависело от даты файла) — удаляем её
    File(AppPaths.dataDir, "cache/blur").deleteRecursively()
    File(AppPaths.dataDir, "cache/blur2").also { it.mkdirs() }
}

private fun blurKey(cover: File): String = "${cover.absolutePath}:${cover.lastModified()}"

private fun sha1Hex(data: ByteArray): String =
    java.security.MessageDigest.getInstance("SHA-1").digest(data)
        .joinToString("") { "%02x".format(it) }

/**
 * Маленькая (PREVIEW_SIDE×PREVIEW_SIDE) квадратная копия обложки. Берётся с диска, а если её ещё нет —
 * один раз делается из полной обложки. Так большая картинка декодируется только при первом показе трека.
 */
@Synchronized
private fun previewBytes(cover: File): ByteArray {
    // имя — по содержимому обложки: одна картинка (весь альбом, перезаписанный файл) хранится один раз
    val source = cover.readBytes()
    val file = File(previewDir, sha1Hex(source) + ".jpg")
    try {
        if (file.exists() && file.length() > 0) return file.readBytes()
    } catch (loggedError: Exception) { AppLog.error("Caught exception in PlayerArtworkVisuals.previewBytes", loggedError) }
    val src = org.jetbrains.skia.Image.makeFromEncoded(source)
    val side = minOf(src.width, src.height).toFloat()
    val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(PREVIEW_SIDE, PREVIEW_SIDE)
    surface.canvas.drawImageRect(
        src,
        org.jetbrains.skia.Rect.makeXYWH((src.width - side) / 2f, (src.height - side) / 2f, side, side),
        org.jetbrains.skia.Rect.makeWH(PREVIEW_SIDE.toFloat(), PREVIEW_SIDE.toFloat())
    )
    val bytes = surface.makeImageSnapshot()
        .encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 90)?.bytes
        ?: return source
    try {
        file.writeBytes(bytes)
        trimPreviews()
    } catch (loggedError: Exception) { AppLog.error("Caught exception in PlayerArtworkVisuals.previewBytes #2", loggedError) }
    return bytes
}

private fun trimPreviews() {
    val files = previewDir.listFiles() ?: return
    if (files.size <= PREVIEW_KEEP) return
    files.sortedBy { it.lastModified() }.take(files.size - PREVIEW_KEEP + 50).forEach { it.delete() }
}

/** Размытая копия BLUR_SIDE×BLUR_SIDE: при растягивании выглядит как большое размытие, но не считается заново каждый кадр. */
private fun blurredCopy(bytes: ByteArray): ImageBitmap? = try {
    val src = org.jetbrains.skia.Image.makeFromEncoded(bytes)
    val side = minOf(src.width, src.height).toFloat()
    val left = (src.width - side) / 2f
    val top = (src.height - side) / 2f
    val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(BLUR_SIDE, BLUR_SIDE)
    val paint = org.jetbrains.skia.Paint().apply {
        imageFilter = org.jetbrains.skia.ImageFilter.makeBlur(BLUR_SIGMA, BLUR_SIGMA, org.jetbrains.skia.FilterTileMode.CLAMP)
    }
    surface.canvas.drawImageRect(
        src,
        org.jetbrains.skia.Rect.makeXYWH(left, top, side, side),
        org.jetbrains.skia.Rect.makeWH(BLUR_SIDE.toFloat(), BLUR_SIDE.toFloat()),
        paint
    )
    surface.makeImageSnapshot().toComposeImageBitmap()
} catch (e: Throwable) {
    null
}

/** Размытый фон для обложки: из памяти, иначе считается (из превью) и кладётся в память. Вызывать не на UI-потоке. */
private fun blurFor(cover: File): ImageBitmap? {
    val key = blurKey(cover)
    synchronized(blurCache) { blurCache[key] }?.let { return it }
    val bmp = blurredCopy(previewBytes(cover)) ?: return null
    synchronized(blurCache) { blurCache[key] = bmp }
    return bmp
}

/** Заранее готовит размытие для следующего трека очереди, пока играет текущий. */
@Composable
internal fun PreloadNextBlur(player: Player, current: File?, shuffle: Boolean, repeatMode: Int) {
    LaunchedEffect(current, shuffle, repeatMode) {
        // не мешаем самому показу текущего трека
        delay(400)
        val next = player.peekNextMediaItem()?.file ?: return@LaunchedEffect
        val cover = coverFile(next.parentFile, next.nameWithoutExtension)
        withContext(Dispatchers.IO) {
            try {
                if (cover.exists()) blurFor(cover)
            } catch (loggedError: Throwable) { AppLog.error("Caught exception in PlayerArtworkVisuals.PreloadNextBlur", loggedError) }
        }
    }
}

/**
 * Фон большого плеера: размытая обложка, поверх неё полупрозрачная подложка цвета темы,
 * чтобы текст и кнопки читались. При смене трека фон плавно перетекает. Без обложки — обычный фон.
 */
@Composable
fun BlurredCoverBackground(cover: File?, stamp: Long) {
    // stamp в ключ не входит: от текста автора картинка не меняется, а меняется lastModified самой обложки
    val key = cover?.let { blurKey(it) }
    val first = remember { booleanArrayOf(true) }
    val bmp by produceState<ImageBitmap?>(key?.let { k -> synchronized(blurCache) { blurCache[k] } }, key) {
        if (cover == null || key == null) {
            value = null
            first[0] = false
            return@produceState
        }
        val hit = synchronized(blurCache) { blurCache[key] }
        if (hit != null) {
            value = hit
            first[0] = false
            return@produceState
        }
        // при быстром листании ждём: если трек успеет смениться, эта задача отменится и ничего не посчитается
        if (!first[0]) delay(BLUR_DEBOUNCE_MS)
        first[0] = false
        value = withContext(Dispatchers.IO) {
            try {
                if (cover.exists()) blurFor(cover) else null
            } catch (e: Throwable) {
                null
            }
        }
    }
    val surface = MaterialTheme.colorScheme.surface
    // В светлой теме полупрозрачная подложка слишком сильно пропускает цвета обложки:
    // тёмные и насыщенные обложки превращают весь экран в чужой по цвету фон.
    // Сохраняем выразительный фон в тёмной теме, а в светлой почти полностью
    // накрываем его цветом поверхности приложения.
    val surfaceLuminance =
        surface.red * 0.2126f + surface.green * 0.7152f + surface.blue * 0.0722f
    val overlayTop = if (surfaceLuminance > 0.5f) 0.90f else 0.50f
    val overlayBottom = if (surfaceLuminance > 0.5f) 0.96f else 0.80f
    Box(Modifier.fillMaxSize().clipToBounds()) {
        Crossfade(targetState = bmp, animationSpec = tween(250)) { b ->
            if (b != null) {
                Image(
                    b, null,
                    Modifier.fillMaxSize().graphicsLayer { scaleX = 1.2f; scaleY = 1.2f },
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High
                )
            } else {
                Box(Modifier.fillMaxSize())
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(surface.copy(alpha = overlayTop), surface.copy(alpha = overlayBottom))
                )
            )
        )
    }
}

