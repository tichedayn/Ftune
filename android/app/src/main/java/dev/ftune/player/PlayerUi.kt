package dev.ftune.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.rounded.Lyrics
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { player.seekToPreviousMediaItem() }) {
                    Icon(Icons.Rounded.SkipPrevious, tr("Предыдущий трек"), Modifier.size(28.dp))
                }
                IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                    PlayPauseIcon(isPlaying, 30.dp)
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

    val pulse = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val voice = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val detector = remember { BeatDetector() }
    val follower = remember { VoiceFollower() }
    val glow = MaterialTheme.colorScheme.primary
    LaunchedEffect(isPlaying, Pulse.enabled, track?.file) {
        detector.reset()
        follower.reset()
        pulse.floatValue = 0f
        voice.floatValue = 0f
        if (isPlaying && Pulse.enabled) while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                val (bass, vocal) = PulseTap.now()
                pulse.floatValue = detector.update(bass, now)
                voice.floatValue = if (Pulse.vocal) follower.update(vocal, now) else 0f
            }
        }
    }

    Surface(Modifier.fillMaxSize().trackActivity()) {
        BlurredCoverBackground(track?.cover, track?.stamp ?: 0L)
        PreloadNextBlur(player, track?.file?.absolutePath, shuffle, repeatMode)
        Box(Modifier.fillMaxSize().drawBehind {
            val level = (pulse.floatValue + voice.floatValue * 0.4f) * Pulse.strength
            if (level > 0.01f) drawRect(
                Brush.radialGradient(
                    listOf(glow.copy(alpha = (level * 0.35f).coerceIn(0f, 0.6f)), Color.Transparent),
                    center = center, radius = size.maxDimension * 0.7f
                )
            )
        })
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

            // тексту отдаётся вся высота между шапкой и названием трека
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val big = minOf(maxWidth * 0.85f, maxHeight)
            val up by animateFloatAsState(if (lyricsOpen) 1f else 0f, tween(380, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            if (lyricsOpen || up > 0f) LyricsView(track?.title, track?.artist, { player.duration }, { player.currentPosition }, { player.seekTo(it) }, rememberVocals(track?.file), Modifier.fillMaxSize().padding(top = 56.dp).graphicsLayer { alpha = up }, track?.file, lyricsTools, { lyricsTools = it })
            Cover(
                track?.cover,
                Modifier.align(Alignment.TopCenter)
                .offset(y = androidx.compose.ui.unit.lerp((maxHeight - big) / 2, 0.dp, up))
                .size(androidx.compose.ui.unit.lerp(big, 56.dp, up))
                    .graphicsLayer {
                        val k = if (Pulse.bounce) 1f + 0.04f * pulse.floatValue * Pulse.strength * (1f - up) else 1f
                        scaleX = k
                        scaleY = k
                    }
                    .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { lyricsOpen = !lyricsOpen }
                    .then(
                        if (lyricsOpen) Modifier else Modifier.swipeGestures(
                            onLeft = { player.seekToNextMediaItem() },
                            onRight = { player.seekToPreviousMediaItem() },
                            onDown = onClose,
                            followX = true
                        )
                    ),
                corner = androidx.compose.ui.unit.lerp(24.dp, 12.dp, up),
                maxSide = 1024,
                iconSize = androidx.compose.ui.unit.lerp(96.dp, 28.dp, up)
            )
            }
            Spacer(Modifier.height(8.dp))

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
                    PlayPauseIcon(isPlaying, 40.dp, tint = MaterialTheme.colorScheme.onPrimary)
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
        androidx.activity.compose.BackHandler(UserActivity.manual) { UserActivity.close() }
        CleanScreen(
            enabled = track != null && !lyricsOpen && !menu && !eqOpen,
            title = track?.title.orEmpty(),
            artist = track?.artist.orEmpty(),
            background = { BlurredCoverBackground(track?.cover, track?.stamp ?: 0L) },
            cover = { Cover(track?.cover, it, corner = 24.dp, iconSize = 96.dp, maxSide = 1024) },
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


/**
 * Играющий трек: от обложки мягкими волнами расходится тонкое кольцо цвета темы.
 * Рисуется поверх соседей и не влияет на раскладку; на паузе плавно гаснет.
 */


/** Бегущие столбики эквалайзера поверх обложки играющего трека (в списках). */
