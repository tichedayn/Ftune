package dev.ftune.player

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val BLUR_SIZE = 32

/** При быстром переключении треков размытие считается только для последнего, после этой паузы. */
private const val BLUR_DEBOUNCE_MS = 150L

/** Готовые размытые фоны недавних треков: возврат к ним мгновенный. */
private val blurCache = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 16
}

private fun blurKey(cover: File): String = "${cover.absolutePath}:${cover.lastModified()}"

/** Размытый фон для обложки: из памяти, иначе считается и кладётся в память. Вызывать не на UI-потоке. */
private fun blurFor(cover: File): ImageBitmap? {
    val key = blurKey(cover)
    synchronized(blurCache) { blurCache[key] }?.let { return it }
    val bmp = softBlurredCover(cover) ?: return null
    synchronized(blurCache) { blurCache[key] = bmp }
    return bmp
}

/** Заранее готовит размытие для следующего трека очереди, пока играет текущий. */
@Composable
internal fun PreloadNextBlur(player: Player, currentId: String?, shuffle: Boolean, repeatMode: Int) {
    LaunchedEffect(currentId, shuffle, repeatMode) {
        // не мешаем самому показу текущего трека
        kotlinx.coroutines.delay(400)
        // Player у Media3 нужно трогать с главного потока; эффект как раз на нём
        val idx = player.nextMediaItemIndex
        if (idx < 0 || idx >= player.mediaItemCount) return@LaunchedEffect
        val audio = File(player.getMediaItemAt(idx).mediaId)
        val cover = File(audio.parentFile, audio.nameWithoutExtension + ".jpg")
        withContext(Dispatchers.IO) {
            try {
                if (cover.exists()) blurFor(cover)
            } catch (loggedError: Throwable) { AppLog.error("Caught exception in PlayerArtworkVisuals.PreloadNextBlur", loggedError) }
        }
    }
}

/**
 * Размытие делается один раз при смене трека на маленькой копии обложки (~32 px), а на экране эта копия
 * просто растягивается на весь фон со сглаживанием. Так нет ни RenderEffect на весь экран, ни слоёв с масштабом,
 * из-за которых при выезде плеера мог мелькать «кусок» фона; работает и на Android ниже 12.
 */
private fun softBlurredCover(file: File): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    if (longest <= 0) return null
    // грубо уменьшаем при декодировании (дёшево по памяти), затем точно до BLUR_SIZE по длинной стороне
    var sample = 1
    while (longest / (sample * 2) >= BLUR_SIZE * 2) sample *= 2
    val decoded = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    val scale = BLUR_SIZE.toFloat() / maxOf(decoded.width, decoded.height)
    val small = if (scale < 1f) {
        android.graphics.Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
            true
        )
    } else decoded
    if (small !== decoded) decoded.recycle()
    val bmp = small.copy(android.graphics.Bitmap.Config.ARGB_8888, true) ?: return null
    if (bmp !== small) small.recycle()
    val w = bmp.width
    val h = bmp.height
    val px = IntArray(w * h)
    bmp.getPixels(px, 0, w, 0, 0, w, h)
    val r = (maxOf(w, h) / 10).coerceAtLeast(2)
    val tmp = IntArray(w * h)
    repeat(3) {
        boxBlurPass(px, tmp, w, h, r, horizontal = true)
        boxBlurPass(tmp, px, w, h, r, horizontal = false)
    }
    bmp.setPixels(px, 0, w, 0, 0, w, h)
    return bmp.asImageBitmap()
}

private fun boxBlurPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
    val lines = if (horizontal) h else w
    val len = if (horizontal) w else h
    val div = 2 * r + 1
    for (line in 0 until lines) {
        fun idx(i: Int): Int {
            val c = i.coerceIn(0, len - 1)
            return if (horizontal) line * w + c else c * w + line
        }
        var sr = 0; var sg = 0; var sb = 0
        for (i in -r..r) {
            val c = src[idx(i)]
            sr += (c shr 16) and 0xFF; sg += (c shr 8) and 0xFF; sb += c and 0xFF
        }
        for (i in 0 until len) {
            dst[idx(i)] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
            val add = src[idx(i + r + 1)]
            val rem = src[idx(i - r)]
            sr += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
            sg += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
            sb += (add and 0xFF) - (rem and 0xFF)
        }
    }
}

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
        if (!first[0]) kotlinx.coroutines.delay(BLUR_DEBOUNCE_MS)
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
    // подложка цвета темы под фоном: пока обложка грузится или меняется, ничего не мелькает
    Box(Modifier.fillMaxSize().background(surface).clipToBounds()) {
        Crossfade(targetState = bmp, animationSpec = tween(500), label = "cover-bg") { b ->
            if (b != null) {
                Image(
                    b, null,
                    Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium
                )
            } else {
                Box(Modifier.fillMaxSize())
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(surface.copy(alpha = 0.50f), surface.copy(alpha = 0.80f)))
            )
        )
    }
}

