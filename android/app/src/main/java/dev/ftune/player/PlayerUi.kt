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

/**
 * Жесты по плееру: влево/вправо — переключение, вверх/вниз — раскрыть/свернуть.
 * Обработчик касаний стоит ДО смещения, поэтому зона касания не «убегает» из-под пальца
 * (из-за этого раньше жесты дёргались). Ось жеста определяется один раз в начале движения,
 * после отпускания содержимое плавно возвращается на место.
 */
@Composable
fun Modifier.swipeGestures(
    onLeft: () -> Unit = {},
    onRight: () -> Unit = {},
    onUp: () -> Unit = {},
    onDown: () -> Unit = {},
    followX: Boolean = false,
    followUp: Boolean = false,
    followDown: Boolean = false
): Modifier {
    val scope = rememberCoroutineScope()
    val ox = remember { Animatable(0f) }
    val oy = remember { Animatable(0f) }
    val left by rememberUpdatedState(onLeft)
    val right by rememberUpdatedState(onRight)
    val up by rememberUpdatedState(onUp)
    val down by rememberUpdatedState(onDown)
    return this
        .pointerInput(Unit) {
            val threshold = 72.dp.toPx()
            val lockSlop = 10.dp.toPx()
            var sx = 0f
            var sy = 0f
            var axis = 0 // 0 — ещё не определена, 1 — горизонталь, 2 — вертикаль
            val settle: () -> Unit = {
                axis = 0
                scope.launch { ox.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) }
                scope.launch { oy.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) }
            }
            detectDragGestures(
                onDragStart = {
                    sx = 0f
                    sy = 0f
                    axis = 0
                },
                onDragEnd = {
                    if (axis == 1) {
                        if (sx <= -threshold) left() else if (sx >= threshold) right()
                    } else if (axis == 2) {
                        if (sy <= -threshold) up() else if (sy >= threshold) down()
                    }
                    settle()
                },
                onDragCancel = { settle() },
                onDrag = { change, amount ->
                    change.consume()
                    sx += amount.x
                    sy += amount.y
                    if (axis == 0 && (abs(sx) > lockSlop || abs(sy) > lockSlop)) {
                        axis = if (abs(sx) >= abs(sy)) 1 else 2
                    }
                    if (axis == 1 && followX) {
                        scope.launch { ox.snapTo(sx * 0.6f) }
                    } else if (axis == 2) {
                        val y = when {
                            sy < 0f && followUp -> {
                                val cap = 28.dp.toPx()
                                -cap * (1f - exp(sy / (110.dp.toPx())))
                            }
                            sy > 0f && followDown -> sy * 0.6f
                            else -> 0f
                        }
                        scope.launch { oy.snapTo(y) }
                    }
                }
            )
        }
        // смещение и прозрачность — только в фазе рисования: раскладка не пересчитывается на каждом кадре жеста
        .graphicsLayer {
            translationX = ox.value
            translationY = oy.value
            alpha = 1f - (abs(ox.value) / 800f).coerceAtMost(0.4f)
        }
}

@Composable
fun MiniPlayer(player: Player, track: Track, isPlaying: Boolean, onOpen: () -> Unit) {
    var duration by remember { mutableStateOf(0L) }
    val smooth = rememberSmoothPosition(player, isPlaying)
    LaunchedEffect(player) {
        while (true) {
            duration = player.duration.coerceAtLeast(0)
            delay(500)
        }
    }
    Surface(
        tonalElevation = 6.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            // тонкая полоса прогресса: плывёт плавно, нажатие / ведение пальцем перематывает
            Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp)) {
                MiniSeekBar(smooth, duration) { ms ->
                    player.seekTo(ms)
                    smooth.snapTo(ms)
                }
            }
            Row(
                Modifier.fillMaxWidth()
                    .swipeGestures(
                        onLeft = { player.seekToNextMediaItem() },
                        onRight = { player.seekToPreviousMediaItem() },
                        onUp = onOpen,
                        followX = true,
                        followUp = true
                    )
                    .clickable(onClick = onOpen)
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(48.dp)) {
                    PlayingRing(isPlaying, 10.dp, Modifier.fillMaxSize())
                    Cover(track.cover, Modifier.size(48.dp), corner = 10.dp, maxSide = 192)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        track.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (track.artist.isNotEmpty()) {
                        Text(
                            track.artist,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { player.seekToPreviousMediaItem() }) {
                    Icon(Icons.Rounded.SkipPrevious, tr("Предыдущий трек"), Modifier.size(28.dp))
                }
                IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        null, Modifier.size(30.dp)
                    )
                }
                IconButton(onClick = { player.seekToNextMediaItem() }) {
                    Icon(Icons.Rounded.SkipNext, tr("Следующий трек"), Modifier.size(28.dp))
                }
            }
        }
    }
}

/**
 * Фон большого плеера: обложка, увеличенная и размытая, поверх неё полупрозрачная подложка цвета темы,
 * чтобы текст и кнопки читались. При смене трека фон плавно перетекает. Без обложки — обычный фон.
 * Размытие работает на Android 12+; на более старых версиях показывается просто обычный фон.
 */
/** Длинная сторона уменьшенной копии обложки, на которой считается размытие. */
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
private fun PreloadNextBlur(player: Player, currentId: String?, shuffle: Boolean, repeatMode: Int) {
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
            } catch (loggedError: Throwable) { AppLog.error("Caught exception in PlayerUi.kt:258", loggedError) }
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

@Composable
fun FullPlayer(
    player: Player,
    track: Track?,
    isPlaying: Boolean,
    source: String,
    shuffle: Boolean,
    repeatMode: Int,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onOpenLocation: () -> Unit,
    onClose: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    var eqOpen by remember { mutableStateOf(false) }
    if (eqOpen) {
        AlertDialog(
            onDismissRequest = { eqOpen = false },
            title = { Text(tr("Эквалайзер")) },
            text = { EqualizerContent() },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { eqOpen = false }) { Text(tr("Готово")) } }
        )
    }
    var position by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    val smooth = rememberSmoothPosition(player, isPlaying)

    LaunchedEffect(player) {
        while (true) {
            if (!dragging) position = player.currentPosition
            duration = player.duration.coerceAtLeast(0)
            delay(500)
        }
    }

    Surface(Modifier.fillMaxSize()) {
        BlurredCoverBackground(track?.cover, track?.stamp ?: 0L)
        PreloadNextBlur(player, track?.file?.absolutePath, shuffle, repeatMode)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .swipeGestures(onDown = onClose, followDown = true)
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.KeyboardArrowDown, tr("Свернуть"), Modifier.size(32.dp))
                }
                Text(
                    source,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Box {
                    IconButton(onClick = { menu = true }, enabled = track != null) {
                        Icon(Icons.Rounded.MoreVert, tr("Меню"))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(tr("Эквалайзер")) },
                            leadingIcon = { Icon(Icons.Rounded.GraphicEq, null) },
                            onClick = {
                                menu = false
                                eqOpen = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("В плейлист…")) },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                            onClick = {
                                menu = false
                                onAddToPlaylist()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Изменить…")) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                            onClick = {
                                menu = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Открыть расположение")) },
                            leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                            onClick = {
                                menu = false
                                onOpenLocation()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Удалить")) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            onClick = {
                                menu = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))
            Cover(
                track?.cover,
                Modifier.fillMaxWidth(0.85f).aspectRatio(1f).swipeGestures(
                    onLeft = { player.seekToNextMediaItem() },
                    onRight = { player.seekToPreviousMediaItem() },
                    onDown = onClose,
                    followX = true
                ),
                corner = 24.dp,
                maxSide = 1024,
                iconSize = 96.dp
            )
            Spacer(Modifier.weight(1f))

            Text(
                track?.title ?: tr("Ничего не играет"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            if (!track?.artist.isNullOrEmpty()) {
                Text(
                    track!!.artist,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(8.dp))
            // минималистичный таймлайн: тонкая линия; точка и утолщение — только при касании
            MinimalTimeline(
                position = smooth,
                duration = duration,
                onDragging = { ms ->
                    if (ms != null) {
                        dragging = true
                        position = ms
                    } else dragging = false
                },
                onSeek = { ms ->
                    player.seekTo(ms)
                    smooth.snapTo(ms)
                    position = ms
                }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmt(position), fontSize = 12.sp)
                Text(fmt(duration), fontSize = 12.sp)
            }

            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        Icons.Rounded.Shuffle, tr("Случайный порядок"),
                        tint = if (shuffle) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { player.seekToPreviousMediaItem() }) {
                    Icon(Icons.Rounded.SkipPrevious, tr("Назад"), Modifier.size(36.dp))
                }
                FilledIconButton(
                    onClick = { if (player.isPlaying) player.pause() else player.play() },
                    modifier = Modifier.size(72.dp)
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        tr("Пуск/пауза"), Modifier.size(40.dp)
                    )
                }
                IconButton(onClick = { player.seekToNextMediaItem() }) {
                    Icon(Icons.Rounded.SkipNext, tr("Вперёд"), Modifier.size(36.dp))
                }
                IconButton(onClick = onCycleRepeat) {
                    Icon(
                        if (repeatMode == REPEAT_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        when (repeatMode) {
                            REPEAT_ONE -> tr("Повтор: один трек")
                            REPEAT_ALL -> tr("Повтор: весь список")
                            else -> tr("Повтор выключен")
                        },
                        tint = if (repeatMode != REPEAT_OFF) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                when (repeatMode) {
                    REPEAT_ONE -> tr("Повтор: один трек")
                    REPEAT_ALL -> tr("Повтор: весь список")
                    else -> tr("Повтор выключен")
                } + if (shuffle) tr(" · случайный порядок") else "",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}


/**
 * Играющий трек: от обложки мягкими волнами расходится тонкое кольцо цвета темы.
 * Рисуется поверх соседей и не влияет на раскладку; на паузе плавно гаснет.
 */
@Composable
fun PlayingRing(playing: Boolean, corner: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val k by androidx.compose.animation.core.animateFloatAsState(if (playing) 1f else 0f, tween(400), label = "ring-k")
    if (k <= 0.01f) return
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "ring")
    val phase by t.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(
            tween(1800, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "phase"
    )
    val color = MaterialTheme.colorScheme.primary
    androidx.compose.foundation.Canvas(modifier) {
        // две волны со сдвигом на полпериода
        for (shift in floatArrayOf(0f, 0.5f)) {
            val p = (phase + shift) % 1f
            val grow = 7.dp.toPx() * p
            val a = (1f - p) * 0.55f * k
            drawRoundRect(
                color.copy(alpha = a),
                topLeft = androidx.compose.ui.geometry.Offset(-grow, -grow),
                size = androidx.compose.ui.geometry.Size(size.width + grow * 2, size.height + grow * 2),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx() + grow),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}

/** Бегущие столбики эквалайзера поверх обложки играющего трека (в списках). */
@Composable
fun EqualizerOverlay(playing: Boolean, corner: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "eq")
    val periods = intArrayOf(520, 740, 610, 880)
    val phases = periods.mapIndexed { i, ms ->
        t.animateFloat(
            0.25f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(
                tween(ms, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                androidx.compose.animation.core.RepeatMode.Reverse
            ),
            label = "bar$i"
        )
    }
    val level by androidx.compose.animation.core.animateFloatAsState(if (playing) 1f else 0.18f, tween(350), label = "eq-level")
    val color = MaterialTheme.colorScheme.primary
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.42f)),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
            val n = phases.size
            val gap = 3.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            for (i in 0 until n) {
                val h = size.height * (0.2f + 0.8f * phases[i].value * level).coerceIn(0.12f, 1f)
                drawRoundRect(
                    color,
                    topLeft = androidx.compose.ui.geometry.Offset(i * (w + gap), size.height - h),
                    size = androidx.compose.ui.geometry.Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2)
                )
            }
        }
    }
}
