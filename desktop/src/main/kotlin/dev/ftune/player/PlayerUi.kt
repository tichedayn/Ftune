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
        .offset { IntOffset(ox.value.roundToInt(), oy.value.roundToInt()) }
        .graphicsLayer { alpha = 1f - (abs(ox.value) / 800f).coerceAtMost(0.4f) }
}

/**
 * Тонкая полоса прогресса над свёрнутым плеером: нажатие перематывает, при зажатии появляется ползунок,
 * который можно вести мышью (перемотка применяется при отпускании).
 */
@Composable
private fun MiniSeekBar(position: SmoothPosition, duration: Long, onSeek: (Long) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val thumb by animateDpAsState(if (drag != null) 7.dp else 0.dp, tween(120))
    val dur by rememberUpdatedState(duration)
    val seek by rememberUpdatedState(onSeek)
    Canvas(
        Modifier.fillMaxWidth().height(14.dp).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (dur <= 0L) return@awaitEachGesture
                down.consume()
                var f = (down.position.x / size.width).coerceIn(0f, 1f)
                drag = f
                do {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull()
                    if (c != null) {
                        f = (c.position.x / size.width).coerceIn(0f, 1f)
                        drag = f
                        c.consume()
                    }
                } while (ev.changes.any { it.pressed })
                seek((dur * f).toLong())
                drag = null
            }
        }
    ) {
        // позиция читается только здесь, при рисовании: полоса плывёт каждый кадр без перекомпоновок
        val frac = drag ?: if (dur > 0) (position.ms / dur).coerceIn(0f, 1f) else 0f
        val cy = size.height / 2
        val h = 3.dp.toPx()
        drawRect(track, Offset(0f, cy - h / 2), Size(size.width, h))
        drawRect(primary, Offset(0f, cy - h / 2), Size(size.width * frac, h))
        if (thumb > 0.dp) drawCircle(primary, thumb.toPx(), Offset(size.width * frac, cy))
    }
}

/**
 * Свёрнутый плеер — плоская полоса на всю ширину, того же цвета, что и боковая рейка (без «уголков»).
 * Слева обложка и название, строго по центру — шафл / назад / пауза / вперёд / повтор,
 * справа — громкость (по нажатию вверх вылетает ползунок) и таймер в углу (на узком окне остаются только назад / пауза / вперёд).
 */
@Composable
fun MiniPlayer(
    player: Player,
    track: Track,
    isPlaying: Boolean,
    shuffle: Boolean,
    repeatMode: Int,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    volume: VolumeState,
    morph: PlayerMorph,
    onOpen: () -> Unit
) {
    var position by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var prevPresses by remember { mutableIntStateOf(0) }
    var nextPresses by remember { mutableIntStateOf(0) }
    val smooth = rememberSmoothPosition(player, isPlaying)
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            duration = player.duration.coerceAtLeast(0)
            delay(250)
        }
    }
    val noRipple = remember { MutableInteractionSource() }
    val active = MaterialTheme.colorScheme.primary
    val idle = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
        modifier = morph.barModifier.fillMaxWidth()
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            MiniSeekBar(smooth, duration) { ms ->
                player.seekTo(ms)
                smooth.snapTo(ms)
                position = ms
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 560.dp
                            val info: @Composable (Modifier) -> Unit = { m ->
                    Row(m, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp)) {
                            PlayingRing(isPlaying, 10.dp)
                            Cover(track.cover, Modifier.size(48.dp).then(morph.smallCoverModifier), corner = 10.dp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f, fill = false)) {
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
                                    color = idle
                                )
                            }
                        }
                    }
                }
                val playBtn: @Composable () -> Unit = {
                    FilledIconButton(onClick = { player.togglePlayPause() }, modifier = Modifier.size(44.dp)) {
                        PlayPauseIcon(isPlaying, 26.dp)
                    }
                }
                if (wide) {
                    // вся полоса, кроме кнопок, открывает большой плеер
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(interactionSource = noRipple, indication = null, onClick = onOpen)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // три зоны: левая и правая одинаковой ширины, поэтому средняя точно по центру полосы
                        info(Modifier.weight(1f).padding(end = 8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onToggleShuffle) {
                                MorphIcon(Icons.Rounded.Shuffle, tr("Случайный порядок"), Modifier.size(22.dp).popOnChange(shuffle), tint = if (shuffle) active else idle)
                            }
                            IconButton(onClick = { prevPresses++; player.seekToPreviousMediaItem() }) {
                                SkipIcon(Icons.Rounded.SkipPrevious, tr("Назад"), prevPresses, -1, 30.dp)
                            }
                            playBtn()
                            IconButton(onClick = { nextPresses++; player.seekToNextMediaItem() }) {
                                SkipIcon(Icons.Rounded.SkipNext, tr("Вперёд"), nextPresses, 1, 30.dp)
                            }
                            IconButton(onClick = onCycleRepeat) {
                                MorphIcon(
                                    if (repeatMode == REPEAT_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                    when (repeatMode) {
                                        REPEAT_ONE -> tr("Повтор: один трек")
                                        REPEAT_ALL -> tr("Повтор: весь список")
                                        else -> tr("Повтор выключен")
                                    },
                                    Modifier.size(22.dp).popOnChange(repeatMode),
                                    tint = if (repeatMode != REPEAT_OFF) active else idle
                                )
                            }
                        }
                        Row(
                            Modifier.weight(1f).padding(start = 8.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            VolumeButton(volume, tint = if (volume.value == 0) active else idle)
                            // таймер — в самом правом углу полосы
                            Text("${fmt(position)} / ${fmt(duration)}", fontSize = 12.sp, color = idle)
                        }
                    }
                } else {
                    // узкое окно: слева обложка и название, справа назад / пауза / вперёд
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(interactionSource = noRipple, indication = null, onClick = onOpen)
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        info(Modifier.weight(1f))
                        IconButton(onClick = { prevPresses++; player.seekToPreviousMediaItem() }) {
                            SkipIcon(Icons.Rounded.SkipPrevious, tr("Назад"), prevPresses, -1, 28.dp)
                        }
                        playBtn()
                        IconButton(onClick = { nextPresses++; player.seekToNextMediaItem() }) {
                            SkipIcon(Icons.Rounded.SkipNext, tr("Вперёд"), nextPresses, 1, 28.dp)
                        }
                    }
                }
            }
        }
    }
}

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

private val previewDir: File by lazy { File(AppPaths.dataDir, "cache/blur").also { it.mkdirs() } }

private fun blurKey(cover: File): String = "${cover.absolutePath}:${cover.lastModified()}"

private fun sha1Hex(text: String): String =
    java.security.MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }

/**
 * Маленькая (PREVIEW_SIDE×PREVIEW_SIDE) квадратная копия обложки. Берётся с диска, а если её ещё нет —
 * один раз делается из полной обложки. Так большая картинка декодируется только при первом показе трека.
 */
private fun previewBytes(cover: File): ByteArray {
    val file = File(previewDir, sha1Hex(blurKey(cover)) + ".jpg")
    try {
        if (file.exists() && file.length() > 0) return file.readBytes()
    } catch (loggedError: Exception) { AppLog.error("Caught exception in PlayerUi.kt:371", loggedError) }
    val src = org.jetbrains.skia.Image.makeFromEncoded(cover.readBytes())
    val side = minOf(src.width, src.height).toFloat()
    val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(PREVIEW_SIDE, PREVIEW_SIDE)
    surface.canvas.drawImageRect(
        src,
        org.jetbrains.skia.Rect.makeXYWH((src.width - side) / 2f, (src.height - side) / 2f, side, side),
        org.jetbrains.skia.Rect.makeWH(PREVIEW_SIDE.toFloat(), PREVIEW_SIDE.toFloat())
    )
    val bytes = surface.makeImageSnapshot()
        .encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 90)?.bytes
        ?: return cover.readBytes()
    try {
        file.writeBytes(bytes)
        trimPreviews()
    } catch (loggedError: Exception) { AppLog.error("Caught exception in PlayerUi.kt:387", loggedError) }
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
private fun PreloadNextBlur(player: Player, current: File?, shuffle: Boolean, repeatMode: Int) {
    LaunchedEffect(current, shuffle, repeatMode) {
        // не мешаем самому показу текущего трека
        delay(400)
        val next = player.peekNextMediaItem()?.file ?: return@LaunchedEffect
        val cover = File(next.parentFile, next.nameWithoutExtension + ".jpg")
        withContext(Dispatchers.IO) {
            try {
                if (cover.exists()) blurFor(cover)
            } catch (loggedError: Throwable) { AppLog.error("Caught exception in PlayerUi.kt:439", loggedError) }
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
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenLocation: () -> Unit,
    volume: VolumeState,
    morph: PlayerMorph,
    onClose: () -> Unit,
    /** Место сверху под полосу заголовка окна: размытый фон идёт под неё, а содержимое начинается ниже. */
    topInset: Dp = 0.dp
) {
    var menu by remember { mutableStateOf(false) }
    var eqOpen by remember { mutableStateOf(false) }
    if (eqOpen) {
        AlertDialog(
            onDismissRequest = { eqOpen = false },
            title = { Text(tr("Эквалайзер")) },
            text = { EqualizerContent(switch = { c, f -> SmallSwitch(checked = c, onCheckedChange = f) }) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { eqOpen = false }) { Text(tr("Готово")) } }
        )
    }
    var prevPresses by remember { mutableIntStateOf(0) }
    var nextPresses by remember { mutableIntStateOf(0) }
    var position by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }

    // Фон пульсирует в бит. Значение читается только при рисовании, перекомпоновки не вызывает.
    val pulse = remember { mutableFloatStateOf(0f) }
    val detector = remember(player) { BeatDetector() }
    val windowActive = WindowActivity.active
    // смена трека / пауза / возобновление: детектор прогревается заново, иначе старт даёт серию ложных вспышек
    val pulseOn = Pulse.enabled
    var pulseTick by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val l: () -> Unit = { pulseTick++ }
        Pulse.listeners += l
        onDispose { Pulse.listeners -= l }
    }
    LaunchedEffect(player, isPlaying, windowActive, track?.file, pulseTick) {
        detector.reset()
        if (!windowActive || !Pulse.enabled) {
            pulse.floatValue = 0f
            return@LaunchedEffect
        }
        do {
            withFrameNanos { now -> pulse.floatValue = detector.update(if (isPlaying) player.level else 0f, now) }
        } while (isPlaying || pulse.floatValue > 0.005f)
        pulse.floatValue = 0f
    }
    val playingK = animateFloatAsState(if (isPlaying) 1f else 0f, tween(600))
    val glow = MaterialTheme.colorScheme.primary
    // кнопки и подписи проявляются, когда окно уже почти раскрылось
    val appear = Modifier.graphicsLayer { alpha = ((morph.progress.value - 0.35f) / 0.65f).coerceIn(0f, 1f) }

    val smooth = rememberSmoothPosition(player, isPlaying)
    LaunchedEffect(player) {
        while (true) {
            if (!dragging) position = player.currentPosition
            duration = player.duration.coerceAtLeast(0)
            delay(250)
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // Свободные поля по бокам (и фон целиком) занимает увеличенная размытая обложка
        BlurredCoverBackground(track?.cover, track?.stamp ?: 0L)
        PreloadNextBlur(player, track?.file, shuffle, repeatMode)
        // мягкая вспышка в такт ударам
        Box(
            Modifier.fillMaxSize().drawBehind {
                val beat = pulse.floatValue
                val a = playingK.value * (0.04f + 0.15f * beat)
                drawRect(
                    Brush.radialGradient(
                        listOf(glow.copy(alpha = a.coerceIn(0f, 0.2f)), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.4f),
                        radius = size.maxDimension * (0.6f + 0.06f * beat)
                    )
                )
            }
        )
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxSize()
                .padding(top = topInset)
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(appear.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                        val turn by animateFloatAsState(if (menu) 90f else 0f, tween(220))
                        Icon(Icons.Rounded.MoreVert, tr("Меню"), Modifier.graphicsLayer { rotationZ = turn })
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

            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
            Cover(
                track?.cover,
                Modifier.size(minOf(maxWidth, maxHeight)).swipeGestures(
                    onLeft = { player.seekToNextMediaItem() },
                    onRight = { player.seekToPreviousMediaItem() },
                    onDown = onClose,
                    followX = true
                ).then(morph.bigCoverModifier),
                corner = 24.dp,
                iconSize = 96.dp
            )
            }

            Column(appear.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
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
            // минималистичный таймлайн: тонкая линия, точка и утолщение — только при наведении / перетаскивании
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
                Text(fmt(position), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(fmt(duration), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleShuffle) {
                    MorphIcon(
                        Icons.Rounded.Shuffle, tr("Случайный порядок"), Modifier.popOnChange(shuffle),
                        tint = if (shuffle) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { prevPresses++; player.seekToPreviousMediaItem() }) {
                    SkipIcon(Icons.Rounded.SkipPrevious, tr("Назад"), prevPresses, -1, 36.dp)
                }
                FilledIconButton(
                    onClick = { player.togglePlayPause() },
                    modifier = Modifier.size(72.dp)
                ) {
                    PlayPauseIcon(isPlaying, 40.dp)
                }
                IconButton(onClick = { nextPresses++; player.seekToNextMediaItem() }) {
                    SkipIcon(Icons.Rounded.SkipNext, tr("Вперёд"), nextPresses, 1, 36.dp)
                }
                IconButton(onClick = onCycleRepeat) {
                    MorphIcon(
                        if (repeatMode == REPEAT_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        when (repeatMode) {
                            REPEAT_ONE -> tr("Повтор: один трек")
                            REPEAT_ALL -> tr("Повтор: весь список")
                            else -> tr("Повтор выключен")
                        },
                        modifier = Modifier.popOnChange(repeatMode),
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
            VolumeButton(volume)
            Spacer(Modifier.height(8.dp))
            }
        }
        }
    }
}

/**
 * Играющий трек: от обложки мягкими волнами расходится тонкое кольцо цвета темы.
 * Рисуется поверх соседей и не влияет на раскладку; на паузе плавно гаснет.
 */
@Composable
fun PlayingRing(playing: Boolean, corner: Dp) {
    val k by animateFloatAsState(if (playing) 1f else 0f, tween(400))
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
    Canvas(Modifier.fillMaxSize()) {
        // две волны со сдвигом на полпериода
        for (shift in floatArrayOf(0f, 0.5f)) {
            val p = (phase + shift) % 1f
            val grow = 7.dp.toPx() * p
            val a = (1f - p) * 0.55f * k
            drawRoundRect(
                color.copy(alpha = a),
                topLeft = Offset(-grow, -grow),
                size = Size(size.width + grow * 2, size.height + grow * 2),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius((corner.toPx() + grow)),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}

/** Бегущие столбики эквалайзера поверх обложки играющего трека (в списках). */
@Composable
fun EqualizerOverlay(playing: Boolean, corner: Dp, modifier: Modifier = Modifier) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "eq")
    val periods = intArrayOf(520, 740, 610, 880)
    val phases = periods.mapIndexed { i, ms ->
        t.animateFloat(
            0.25f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(
                tween(ms, easing = FastOutSlowInEasing),
                androidx.compose.animation.core.RepeatMode.Reverse
            ),
            label = "bar$i"
        )
    }
    val level by animateFloatAsState(if (playing) 1f else 0.18f, tween(350))
    val color = MaterialTheme.colorScheme.primary
    Box(modifier.clip(RoundedCornerShape(corner)).background(Color.Black.copy(alpha = 0.42f)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(22.dp)) {
            val n = phases.size
            val gap = 3.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            for (i in 0 until n) {
                val h = size.height * (0.2f + 0.8f * phases[i].value * level).coerceIn(0.12f, 1f)
                drawRoundRect(
                    color,
                    topLeft = Offset(i * (w + gap), size.height - h),
                    size = Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2)
                )
            }
        }
    }
}
