package dev.ftune.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogState
import androidx.compose.ui.window.DialogWindow
import kotlinx.coroutines.delay
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File

/** Что сейчас показывает основное окно: трей берёт тему отсюда, а не выбирает свою. */
object WindowTheme {
    var theme by mutableStateOf<AppTheme?>(null)
    var shapes by mutableStateOf<AppTheme?>(null)
    var dark by mutableStateOf<Boolean?>(null)
}

/** Состояние и действия основного окна, нужные мини-плееру (чтобы перемешивание, повтор и громкость были общими). */
object TrayControls {
    var shuffle by mutableStateOf(false)
    var repeat by mutableIntStateOf(0)
    var toggleShuffle: () -> Unit = {}
    var cycleRepeat: () -> Unit = {}
    var volume: VolumeState? = null
}

/**
 * Мини-плеер по правому клику на значок в трее: обложка, название, перемотка, перемешивание, повтор,
 * «назад / пауза / вперёд», громкость. Окно прозрачное, форму и анимации рисует Compose.
 * Закрывается, когда фокус уходит в другое место.
 */
@Composable
fun TrayMiniPlayer(
    visible: Boolean,
    state: DialogState,
    player: Player,
    store: LibraryStore,
    onFocusLost: () -> Unit,
    onOpenApp: () -> Unit,
    onQuit: () -> Unit
) {
    // окно остаётся на экране, пока играет анимация закрытия
    var dialogVisible by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    var expanding by remember { mutableStateOf(false) }
    // Окно показывается сразу, а сама анимация появления запускается позже — когда окно уже на экране и рисует кадры
    // (см. LaunchedEffect в окне ниже): иначе она проигрывалась за невидимым ещё окном, и пользователь видел «просто появилось».
    LaunchedEffect(visible) {
        if (visible) {
            expanding = false
            dialogVisible = true
        } else {
            shown = false
            delay(260)
            dialogVisible = false
        }
    }
    DialogWindow(
        onCloseRequest = onFocusLost,
        state = state,
        visible = dialogVisible,
        title = AppPaths.APP_NAME,
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = true,
        onPreviewKeyEvent = {
            if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) { onFocusLost(); true } else false
        }
    ) {
        val win = window
        DisposableEffect(win) {
            val l = object : WindowAdapter() {
                override fun windowLostFocus(e: WindowEvent) { onFocusLost() }
            }
            win.addWindowFocusListener(l)
            onDispose { win.removeWindowFocusListener(l) }
        }
        LaunchedEffect(visible) {
            if (visible) {
                // ждём, пока окно реально показано и отрисовало несколько кадров, и только потом запускаем появление
                while (!win.isShowing) delay(8)
                repeat(3) { withFrameNanos { } }
                shown = true
                win.toFront()
                win.requestFocus()
            }
        }

        // та же тема, что и в окне (в том числе динамическая); до первой отрисовки окна — из настроек
        val systemDark = isSystemInDarkTheme()
        val saved = remember(visible) { AppTheme.byId(store.theme).let { if (it == AppTheme.DYNAMIC) AppTheme.CLASSIC else it } }
        val dark = WindowTheme.dark ?: store.dark ?: systemDark
        val shownTheme = WindowTheme.theme ?: saved
        val baseTheme = WindowTheme.shapes ?: saved
        AppMaterialTheme(colorScheme = appColorScheme(shownTheme, dark), shapes = appShapes(baseTheme)) {
            val origin = TransformOrigin(0.8f, 1f)
            // Появление — зеркало закрытия: те же длительности, масштаб, сдвиг и точка привязки
            AnimatedVisibility(
                visible = shown,
                enter = fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.9f, transformOrigin = origin) +
                    slideInVertically(tween(200)) { it / 10 },
                exit = if (expanding)
                    fadeOut(tween(220)) + scaleOut(tween(240), targetScale = 1.18f, transformOrigin = TransformOrigin.Center)
                else
                    fadeOut(tween(160)) + scaleOut(tween(200), targetScale = 0.9f, transformOrigin = origin) +
                        slideOutVertically(tween(200)) { it / 10 }
            ) {
                TrayMiniContent(
                    player = player,
                    onOpenApp = { expanding = true; onOpenApp() },
                    onQuit = onQuit
                )
            }
        }
    }
}

private fun trayTime(ms: Long): String {
    val s = (ms.coerceAtLeast(0L) / 1000).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

/** Тонкая полоса с перетаскиванием. Доля читается только при рисовании, поэтому движение не вызывает перекомпоновку. */
@Composable
private fun MiniBar(frac: () -> Float, height: androidx.compose.ui.unit.Dp, onPick: (Float) -> Unit, onDone: () -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    val fill = cs.primary
    Box(
        Modifier.fillMaxWidth().height(16.dp)
            .pointerInput(Unit) {
                detectTapGestures { o -> onPick((o.x / size.width).coerceIn(0f, 1f)); onDone() }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { onPick((it.x / size.width).coerceIn(0f, 1f)) },
                    onDragEnd = onDone,
                    onDragCancel = onDone,
                    onHorizontalDrag = { c, _ -> onPick((c.position.x / size.width).coerceIn(0f, 1f)) }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier.fillMaxWidth().height(height).clip(CircleShape)
                .background(cs.onSurface.copy(alpha = 0.16f))
                .drawBehind { drawRect(fill, size = Size(size.width * frac().coerceIn(0f, 1f), size.height)) }
        )
    }
}

@Composable
private fun TrayMiniContent(player: Player, onOpenApp: () -> Unit, onQuit: () -> Unit) {
    var smoothMs by remember { mutableFloatStateOf(0f) }
    var shuf by remember { mutableStateOf(player.shuffleModeEnabled) }
    var rep by remember { mutableIntStateOf(player.repeatMode) }
    var volHint by remember { mutableStateOf<Int?>(null) }
    var hintTick by remember { mutableIntStateOf(0) }
    var item by remember { mutableStateOf(player.currentMediaItem) }
    var playing by remember { mutableStateOf(player.isPlaying) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    val vol = TrayControls.volume

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onMediaItemTransition(item2: MediaItem?, reason: Int) { item = item2 }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    // плавная позиция: между опросами плеера движемся по часам, как в основном окне
    LaunchedEffect(player) {
        var base = player.currentPosition.toFloat()
        var baseNs = System.nanoTime()
        var lastP = player.currentPosition
        var lastNs = 0L
        smoothMs = base
        while (true) {
            withFrameNanos { now ->
                val dt = if (lastNs == 0L) 0.016f else ((now - lastNs) / 1e9f).coerceIn(0.001f, 0.1f)
                lastNs = now
                val p = player.currentPosition
                if (p != lastP) { lastP = p; base = p.toFloat(); baseNs = now }
                val predicted = if (player.isPlaying) base + (now - baseNs) / 1e6f else base
                val diff = predicted - smoothMs
                smoothMs = if (kotlin.math.abs(diff) > 800f) predicted else smoothMs + diff * (1f - kotlin.math.exp(-dt / 0.09f))
            }
        }
    }
    LaunchedEffect(hintTick) {
        if (hintTick > 0) { delay(1100); volHint = null }
    }
    LaunchedEffect(player) {
        while (true) {
            item = player.currentMediaItem
            playing = player.isPlaying
            // режимы читаем прямо из плеера: пока главное окно скрыто в трей, его интерфейс не перерисовывается
            shuf = player.shuffleModeEnabled
            rep = player.repeatMode
            if (scrub == null) pos = player.currentPosition
            dur = player.duration.coerceAtLeast(0L)
            vol?.sync()
            delay(250)
        }
    }

    val cs = MaterialTheme.colorScheme
    val cover = remember(item) {
        item?.file?.let { f -> File(f.parentFile, f.nameWithoutExtension + ".jpg").takeIf { it.exists() } }
    }
    val has = item != null
    val fracNow: () -> Float = { scrub ?: if (dur > 0) smoothMs / dur else 0f }
    val iconTint = cs.onSurface
    val dim = cs.onSurfaceVariant

    Surface(
        Modifier.fillMaxSize().pointerInput(vol) {
            // колесо мыши над окном — громкость
            awaitPointerEventScope {
                while (true) {
                    val ev = awaitPointerEvent()
                    if (ev.type == PointerEventType.Scroll && vol != null) {
                        val dy = ev.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                        if (dy != 0f) {
                            vol.drag((vol.value + if (dy < 0) 5 else -5).coerceIn(0, 100))
                            vol.commit()
                            volHint = vol.value
                            hintTick++
                        }
                    }
                }
            }
        },
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceColorAtElevation(3.dp),
        contentColor = cs.onSurface,
        border = BorderStroke(1.dp, cs.onSurface.copy(alpha = 0.12f))
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Crossfade(cover, animationSpec = tween(300), label = "cover") { f ->
                    Cover(f, Modifier.size(50.dp), corner = 13.dp)
                }
                Spacer(Modifier.width(10.dp))
                Crossfade(item?.let { shownTitle(it.title, it.artist.orEmpty()) } to item?.artist, animationSpec = tween(250), modifier = Modifier.weight(1f), label = "title") { (t, a) ->
                    Column {
                        Text(
                            t ?: tr("Ничего не играет"),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold
                        )
                        if (!a.isNullOrEmpty()) {
                            Text(
                                a, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall, color = dim
                            )
                        }
                    }
                }
                IconButton(onClick = onOpenApp, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.OpenInFull, tr("Открыть"), Modifier.size(16.dp), tint = dim)
                }
                IconButton(onClick = onQuit, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.PowerSettingsNew, tr("Выход"), Modifier.size(16.dp), tint = dim)
                }
            }
            Spacer(Modifier.height(4.dp))
            MiniBar(
                fracNow, 4.dp,
                onPick = { if (dur > 0) { scrub = it; pos = (it * dur).toLong() } },
                onDone = { scrub?.let { f -> if (dur > 0) player.seekTo((f * dur).toLong()) }; scrub = null }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(trayTime(if (scrub != null) (scrub!! * dur).toLong() else pos), style = MaterialTheme.typography.labelSmall, color = dim)
                volHint?.let { Text(tr("Громкость") + " $it%", style = MaterialTheme.typography.labelSmall, color = cs.primary) }
                Text(if (dur > 0) trayTime(dur) else "", style = MaterialTheme.typography.labelSmall, color = dim)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { TrayControls.toggleShuffle(); shuf = player.shuffleModeEnabled }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Shuffle, tr("Перемешать"), Modifier.size(19.dp),
                        tint = if (shuf) cs.primary else dim)
                }
                IconButton(onClick = { player.seekToPreviousMediaItem() }, enabled = has, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, tr("Предыдущий трек"), Modifier.size(26.dp), tint = iconTint)
                }
                FilledIconButton(
                    onClick = { player.togglePlayPause() }, enabled = has, modifier = Modifier.size(44.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = cs.primary, contentColor = cs.onPrimary)
                ) {
                    PlayPauseIcon(playing, 24.dp, tint = cs.onPrimary)
                }
                IconButton(onClick = { player.seekToNextMediaItem() }, enabled = has, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Rounded.SkipNext, tr("Следующий трек"), Modifier.size(26.dp), tint = iconTint)
                }
                IconButton(onClick = { TrayControls.cycleRepeat(); rep = player.repeatMode }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if (rep == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        tr("Повтор"), Modifier.size(19.dp),
                        tint = if (rep != Player.REPEAT_MODE_OFF) cs.primary else dim
                    )
                }
                IconButton(onClick = { vol?.toggleMute() }, enabled = vol != null, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if ((vol?.value ?: 1) <= 0) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        tr("Громкость"), Modifier.size(19.dp), tint = dim
                    )
                }
            }
        }
    }
}
