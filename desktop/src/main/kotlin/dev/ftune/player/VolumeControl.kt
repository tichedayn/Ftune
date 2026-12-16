package dev.ftune.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt

/** Общая громкость для обоих плееров. Запоминает уровень, с которого выключили звук. */
class VolumeState(private val player: Player, private val store: LibraryStore) {
    var value by mutableIntStateOf(player.volume)
        private set
    private var beforeDrag: Int? = null

    /** Подхватить изменения, сделанные не отсюда (загрузка настроек, сброс). */
    fun sync() {
        if (beforeDrag == null) value = player.volume
    }

    fun drag(v: Int) {
        if (beforeDrag == null) beforeDrag = value
        apply(v)
    }

    fun commit() {
        // увели ползунок в ноль — вернуть надо то, что было до этого движения
        val from = beforeDrag
        if (value == 0 && from != null && from > 0) store.preMuteVolume = from
        beforeDrag = null
        store.volume = value
    }

    fun toggleMute() {
        if (value > 0) {
            store.preMuteVolume = value
            apply(0)
        } else {
            apply(store.preMuteVolume)
        }
        store.volume = value
    }

    private fun apply(v: Int) {
        value = v.coerceIn(0, 100)
        player.volume = value
    }
}

private fun volumeIcon(v: Int) = when {
    v <= 0 -> Icons.AutoMirrored.Rounded.VolumeOff
    v < 50 -> Icons.AutoMirrored.Rounded.VolumeDown
    else -> Icons.AutoMirrored.Rounded.VolumeUp
}

private class AbovePosition(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize
    ): IntOffset {
        val x = anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
        return IntOffset(
            x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            (anchorBounds.top - popupContentSize.height - gap).coerceAtLeast(0)
        )
    }
}

/** Кнопка-динамик: по нажатию вверх вылетает вертикальный ползунок, в нём же — выключение звука. */
@Composable
fun VolumeButton(state: VolumeState, tint: Color = LocalContentColor.current) {
    var open by remember { mutableStateOf(false) }
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = open
    val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 4.dp.roundToPx() }
    Box {
        IconButton(onClick = { open = !open }) {
            MorphIcon(volumeIcon(state.value), tr("Громкость"), Modifier.size(22.dp), tint = tint)
        }
        if (visible.currentState || visible.targetState) {
            Popup(
                popupPositionProvider = remember(gap) { AbovePosition(gap) },
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true)
            ) {
                val origin = TransformOrigin(0.5f, 1f)
                AnimatedVisibility(
                    visibleState = visible,
                    enter = fadeIn(tween(140)) + scaleIn(tween(220), 0.85f, origin) + slideInVertically(tween(220)) { it / 6 },
                    exit = fadeOut(tween(120)) + scaleOut(tween(160), 0.9f, origin) + slideOutVertically(tween(160)) { it / 8 }
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
                        shadowElevation = 6.dp,
                        modifier = Modifier.padding(8.dp)
                    ) {
                        Column(
                            Modifier.width(52.dp).padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("${state.value}%", fontSize = 12.sp)
                            VerticalVolume(state, Modifier.padding(vertical = 8.dp).width(40.dp).height(132.dp))
                            IconButton(onClick = { state.toggleMute() }) {
                                MorphIcon(
                                    volumeIcon(state.value),
                                    if (state.value == 0) tr("Включить звук") else tr("Выключить звук"),
                                    Modifier.size(22.dp),
                                    tint = if (state.value == 0) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalVolume(state: VolumeState, modifier: Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    Canvas(
        modifier.pointerInput(state) {
            val pad = 8.dp.toPx()
            fun level(y: Float) = ((1f - (y - pad) / (size.height - 2 * pad)) * 100f).roundToInt().coerceIn(0, 100)
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                state.drag(level(down.position.y))
                do {
                    val event = awaitPointerEvent()
                    event.changes.firstOrNull()?.let {
                        if (it.pressed) state.drag(level(it.position.y))
                        it.consume()
                    }
                } while (event.changes.any { it.pressed })
                state.commit()
            }
        }
    ) {
        val pad = 8.dp.toPx()
        val w = 6.dp.toPx()
        val h = size.height - 2 * pad
        val x = (size.width - w) / 2
        val top = pad + h * (1f - state.value / 100f)
        val round = CornerRadius(w / 2)
        drawRoundRect(track, Offset(x, pad), Size(w, h), round)
        drawRoundRect(primary, Offset(x, top), Size(w, pad + h - top), round)
        drawCircle(primary, 8.dp.toPx(), Offset(size.width / 2, top))
    }
}
