package dev.ftune.player

import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.graphics.toPixelMap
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
import androidx.compose.material.icons.rounded.Fullscreen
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
                                titleText(track.title, track.artist, MaterialTheme.colorScheme.onSurfaceVariant),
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

/** Большой обложке мало обычных 640 px: у картинки 16:9 после обрезки оставалось бы всего 360. */
private const val BIG_COVER_SIDE = 1600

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
    var lyricsOpen by remember { mutableStateOf(false) }
    var lyricsTools by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var eqOpen by remember { mutableStateOf(false) }
    if (eqOpen) {
        @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
        AlertDialog(
            onDismissRequest = { eqOpen = false },
            modifier = Modifier.fillMaxWidth(0.95f),
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            title = { DialogTitle(Icons.Rounded.Equalizer, tr("Эквалайзер")) },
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
    val voicePulse = remember { mutableFloatStateOf(0f) }
    val voiceFollower = remember(player) { VoiceFollower() }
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
        voiceFollower.reset()
        if (!windowActive || !Pulse.enabled) {
            pulse.floatValue = 0f
            voicePulse.floatValue = 0f
            return@LaunchedEffect
        }
        do {
            withFrameNanos { now ->
                pulse.floatValue = detector.update(if (isPlaying) player.level else 0f, now)
                voicePulse.floatValue =
                    if (Pulse.vocal) voiceFollower.update(if (isPlaying) player.voice else 0f, now) else 0f
            }
        } while (isPlaying || pulse.floatValue > 0.005f || voicePulse.floatValue > 0.005f)
        pulse.floatValue = 0f
        voicePulse.floatValue = 0f
    }
    val playingK = animateFloatAsState(if (isPlaying) 1f else 0f, tween(600))
    // свечение пульса — в цвете обложки (яркий основной оттенок), без обложки — цвет темы
    val themeGlow = MaterialTheme.colorScheme.primary
    // через общий кэш обложек (Skia): ImageIO не читает, например, WebP
    val smallCover = rememberCover(track?.cover, 32)
    val coverGlow = remember(smallCover) { smallCover?.let(::coverGlowColor) }
    val glowState = animateColorAsState(coverGlow ?: themeGlow, tween(500), label = "glow")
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
                val beat = pulse.floatValue * Pulse.strength
                // удар заметно вспыхивает и «раздувает» свечение; между ударами фон остаётся спокойным
                val a = playingK.value * (0.05f + 0.30f * beat)
                drawRect(
                    Brush.radialGradient(
                        listOf(glowState.value.copy(alpha = a.coerceIn(0f, 0.65f)), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.4f),
                        radius = size.maxDimension * (0.55f + 0.20f * beat)
                    )
                )
                // вокал: тот же цвет чуть светлее, ближе к обложке, без расширения и прыжков
                val sing = voicePulse.floatValue * Pulse.strength
                if (sing > 0.005f) {
                    val light = androidx.compose.ui.graphics.lerp(glowState.value, Color.White, 0.35f)
                    drawRect(
                        Brush.radialGradient(
                            listOf(light.copy(alpha = (playingK.value * 0.14f * sing).coerceIn(0f, 0.22f)), Color.Transparent),
                            center = Offset(size.width / 2f, size.height * 0.4f),
                            radius = size.maxDimension * 0.42f
                        )
                    )
                }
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
                            text = { Text(tr("Чистый экран")) },
                            leadingIcon = { Icon(Icons.Rounded.Fullscreen, null) },
                            onClick = {
                                menu = false
                                UserActivity.manual = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Эквалайзер")) },
                            leadingIcon = { Icon(Icons.Rounded.GraphicEq, null) },
                            onClick = {
                                menu = false
                                eqOpen = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Тексты песен")) },
                            leadingIcon = { Icon(Icons.Rounded.FormatQuote, null) },
                            onClick = {
                                menu = false
                                lyricsOpen = true
                                lyricsTools = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("В плейлист…")) },
                            leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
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
                        track?.file?.let { TrackInfoItem(it) }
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

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp)) {
            val big = minOf(maxWidth, maxHeight)
            val up by animateFloatAsState(if (lyricsOpen) 1f else 0f, tween(380, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            if (lyricsOpen || up > 0f) LyricsView(track?.title, track?.artist, { player.duration }, { player.currentPosition }, { player.seekTo(it) }, Modifier.fillMaxSize().padding(top = 56.dp).graphicsLayer { alpha = up }, track?.file, lyricsTools, { lyricsTools = it }, beat = { pulse.floatValue * Pulse.strength })
            // обложка подпрыгивает в бит, если включено в настройках (значение читается при рисовании)
            Box(Modifier.align(Alignment.TopCenter)
                .offset(y = androidx.compose.ui.unit.lerp((maxHeight - big) / 2, 0.dp, up))
                .size(androidx.compose.ui.unit.lerp(big, 56.dp, up))
                .graphicsLayer {
                    val k = if (Pulse.bounce) 1f + 0.04f * pulse.floatValue * Pulse.strength * playingK.value * (1f - up) else 1f
                    scaleX = k
                    scaleY = k
                }) {
                Cover(
                    track?.cover,
                    Modifier.fillMaxSize()
                        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { lyricsOpen = !lyricsOpen }
                        .then(
                            if (lyricsOpen) Modifier else Modifier.swipeGestures(
                                onLeft = { player.seekToNextMediaItem() },
                                onRight = { player.seekToPreviousMediaItem() },
                                onDown = onClose,
                                followX = true
                            )
                        )
                        .then(if (up == 0f) morph.bigCoverModifier else Modifier),
                    corner = androidx.compose.ui.unit.lerp(24.dp, 12.dp, up),
                    iconSize = androidx.compose.ui.unit.lerp(96.dp, 28.dp, up),
                    maxSide = BIG_COVER_SIDE
                )
            }
            }

            Column(appear.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                track?.let { titleText(it.title, it.artist, MaterialTheme.colorScheme.onSurfaceVariant) }
                    ?: androidx.compose.ui.text.AnnotatedString(tr("Ничего не играет")),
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
            Row(verticalAlignment = Alignment.CenterVertically) {
            VolumeButton(volume)
            }
            Spacer(Modifier.height(8.dp))
            }
        }
        CleanScreen(
            enabled = track != null && !lyricsOpen && !menu && !eqOpen,
            title = track?.title.orEmpty(),
            artist = track?.artist.orEmpty(),
            background = { BlurredCoverBackground(track?.cover, track?.stamp ?: 0L) },
            cover = { Cover(track?.cover, it, corner = 24.dp, iconSize = 96.dp, maxSide = BIG_COVER_SIDE) },
            timeline = {
                MinimalTimeline(
                    position = smooth, duration = duration, onDragging = {},
                    onSeek = { ms -> player.seekTo(ms); smooth.snapTo(ms); position = ms }
                )
            },
            beat = { pulse.floatValue * Pulse.strength }
        )
        }
    }
}

/**
 * Играющий трек: от обложки мягкими волнами расходится тонкое кольцо цвета темы.
 * Рисуется поверх соседей и не влияет на раскладку; на паузе плавно гаснет.
 */


/**
 * Яркий основной оттенок обложки для свечения пульса: оттенок берётся по пикселям, взвешенным насыщенностью и
 * яркостью (серый фон не «обесцвечивает» результат), насыщенность подтягивается вверх. У серой обложки — светло-серый.
 */
private fun coverGlowColor(img: ImageBitmap): Color {
    val pixels = img.toPixelMap()
    val hsb = FloatArray(3)
    var hx = 0.0; var hy = 0.0; var w = 0.0; var sSum = 0.0
    for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
        val p = pixels[x, y]
        java.awt.Color.RGBtoHSB((p.red * 255).toInt(), (p.green * 255).toInt(), (p.blue * 255).toInt(), hsb)
        val wt = (hsb[1] * hsb[2]).toDouble()
        val ang = hsb[0] * 2.0 * Math.PI
        hx += Math.cos(ang) * wt
        hy += Math.sin(ang) * wt
        sSum += hsb[1] * wt
        w += wt
    }
    if (w < 0.02 * pixels.width * pixels.height) return Color.hsv(0f, 0f, 0.85f) // почти чёрно-белая обложка
    val hue = ((Math.atan2(hy, hx) / (2.0 * Math.PI) + 1.0) % 1.0).toFloat()
    return Color.hsv(hue * 360f, (sSum / w).toFloat().coerceIn(0.45f, 1f), 0.95f)
}

/** Бегущие столбики эквалайзера поверх обложки играющего трека (в списках). */
