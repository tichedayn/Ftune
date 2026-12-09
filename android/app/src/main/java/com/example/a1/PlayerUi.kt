package com.example.a1

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.rounded.Edit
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
        .offset { IntOffset(ox.value.roundToInt(), oy.value.roundToInt()) }
        .graphicsLayer { alpha = 1f - (abs(ox.value) / 800f).coerceAtMost(0.4f) }
}

@Composable
fun MiniPlayer(player: Player, track: Track, isPlaying: Boolean, onOpen: () -> Unit) {
    var position by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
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
                    .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Cover(track.cover, Modifier.size(48.dp), corner = 10.dp)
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
                    Icon(Icons.Rounded.SkipPrevious, "Предыдущий трек", Modifier.size(28.dp))
                }
                IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        null, Modifier.size(30.dp)
                    )
                }
                IconButton(onClick = { player.seekToNextMediaItem() }) {
                    Icon(Icons.Rounded.SkipNext, "Следующий трек", Modifier.size(28.dp))
                }
            }
            LinearProgressIndicator(
                progress = {
                    if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
                },
                modifier = Modifier.fillMaxWidth().height(2.dp)
            )
        }
    }
}

/**
 * Фон большого плеера: обложка, увеличенная и размытая, поверх неё полупрозрачная подложка цвета темы,
 * чтобы текст и кнопки читались. При смене трека фон плавно перетекает. Без обложки — обычный фон.
 * Размытие работает на Android 12+; на более старых версиях показывается просто обычный фон.
 */
@Composable
fun BlurredCoverBackground(cover: File?, stamp: Long) {
    if (Build.VERSION.SDK_INT < 31) return
    val bmp by produceState<ImageBitmap?>(null, cover?.absolutePath, stamp) {
        value = withContext(Dispatchers.IO) {
            try {
                if (cover != null && cover.exists()) {
                    val o = BitmapFactory.Options().apply { inSampleSize = 4 }
                    BitmapFactory.decodeFile(cover.absolutePath, o)?.asImageBitmap()
                } else null
            } catch (e: Exception) {
                null
            }
        }
    }
    val surface = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxSize().clipToBounds()) {
        Crossfade(targetState = bmp, animationSpec = tween(500), label = "cover-bg") { b ->
            if (b != null) {
                Image(
                    b, null,
                    Modifier.fillMaxSize()
                        .graphicsLayer { scaleX = 1.6f; scaleY = 1.6f }
                        .blur(48.dp, BlurredEdgeTreatment.Unbounded),
                    contentScale = ContentScale.Crop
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
    var position by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }

    LaunchedEffect(player) {
        while (true) {
            if (!dragging) position = player.currentPosition
            duration = player.duration.coerceAtLeast(0)
            delay(500)
        }
    }

    Surface(Modifier.fillMaxSize()) {
        BlurredCoverBackground(track?.cover, track?.stamp ?: 0L)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .swipeGestures(onDown = onClose, followDown = true)
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Свернуть", Modifier.size(32.dp))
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
                        Icon(Icons.Rounded.MoreVert, "Меню")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("В плейлист…") },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                            onClick = {
                                menu = false
                                onAddToPlaylist()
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
                            text = { Text("Открыть расположение") },
                            leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                            onClick = {
                                menu = false
                                onOpenLocation()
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
                iconSize = 96.dp
            )
            Spacer(Modifier.weight(1f))

            Text(
                track?.title ?: "Ничего не играет",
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
            Slider(
                value = position.toFloat().coerceIn(0f, maxOf(duration, 1L).toFloat()),
                onValueChange = {
                    dragging = true
                    position = it.toLong()
                },
                onValueChangeFinished = {
                    player.seekTo(position)
                    dragging = false
                },
                valueRange = 0f..maxOf(duration, 1L).toFloat()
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
                        Icons.Rounded.Shuffle, "Случайный порядок",
                        tint = if (shuffle) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { player.seekToPreviousMediaItem() }) {
                    Icon(Icons.Rounded.SkipPrevious, "Назад", Modifier.size(36.dp))
                }
                FilledIconButton(
                    onClick = { if (player.isPlaying) player.pause() else player.play() },
                    modifier = Modifier.size(72.dp)
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        "Пуск/пауза", Modifier.size(40.dp)
                    )
                }
                IconButton(onClick = { player.seekToNextMediaItem() }) {
                    Icon(Icons.Rounded.SkipNext, "Вперёд", Modifier.size(36.dp))
                }
                IconButton(onClick = onCycleRepeat) {
                    Icon(
                        if (repeatMode == REPEAT_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        when (repeatMode) {
                            REPEAT_ONE -> "Повтор: один трек"
                            REPEAT_ALL -> "Повтор: весь список"
                            else -> "Повтор выключен"
                        },
                        tint = if (repeatMode != REPEAT_OFF) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                when (repeatMode) {
                    REPEAT_ONE -> "Повтор: один трек"
                    REPEAT_ALL -> "Повтор: весь список"
                    else -> "Повтор выключен"
                } + if (shuffle) " · случайный порядок" else "",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
