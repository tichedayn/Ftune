package dev.ftune.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.exp

/**
 * Позиция трека, которая «плывёт» каждый кадр. Плеер отдаёт позицию рывками, поэтому между отсчётами
 * позиция достраивается по часам, а новые отсчёты подтягиваются мягко — без скачков.
 * Значение читают только при рисовании, так что перекомпоновок не бывает.
 * (Перенос из ПК-версии; кадры не гоняются, пока приложение свёрнуто — Compose в это время их не запрашивает.)
 */
class SmoothPosition {
    internal val state = mutableFloatStateOf(0f)
    @Volatile internal var snap = -1f

    /** Позиция в миллисекундах (читать внутри draw-блока). */
    val ms: Float get() = state.floatValue

    /** Сразу встать на позицию (после перемотки), не дожидаясь, пока плеер её подтвердит. */
    fun snapTo(positionMs: Long) {
        snap = positionMs.toFloat()
        state.floatValue = positionMs.toFloat()
    }
}

@Composable
fun rememberSmoothPosition(player: Player, isPlaying: Boolean): SmoothPosition {
    val sp = remember(player) { SmoothPosition() }
    val playing by rememberUpdatedState(isPlaying)
    LaunchedEffect(player) {
        var base = player.currentPosition.toFloat()
        var baseNs = System.nanoTime()
        var lastPolled = player.currentPosition
        var lastNs = 0L
        var holdUntil = 0L
        sp.state.floatValue = base
        while (true) {
            var settled = false
            withFrameNanos { now ->
                val dt = if (lastNs == 0L) 0.016f else ((now - lastNs) / 1e9f).coerceIn(0.001f, 0.1f)
                lastNs = now
                val s = sp.snap
                if (s >= 0f) {
                    sp.snap = -1f
                    base = s
                    baseNs = now
                    lastPolled = Long.MIN_VALUE
                    holdUntil = now + 350_000_000L // плеер ещё не успел подтвердить перемотку
                }
                val p = player.currentPosition
                if (now >= holdUntil && p != lastPolled) {
                    lastPolled = p
                    base = p.toFloat()
                    baseNs = now
                }
                val predicted = if (playing) base + (now - baseNs) / 1e6f else base
                val cur = sp.state.floatValue
                val diff = predicted - cur
                sp.state.floatValue =
                    if (abs(diff) > 800f) predicted else cur + diff * (1f - exp(-dt / 0.09f))
                settled = !playing && abs(diff) < 0.5f
            }
            if (settled) delay(120) // на паузе кадры не гоняем
        }
    }
    return sp
}

/**
 * Тонкая полоса прогресса над свёрнутым плеером: нажатие перематывает, при касании и ведении пальцем
 * появляется точка (перемотка применяется при отпускании).
 */
@Composable
fun MiniSeekBar(position: SmoothPosition, duration: Long, onSeek: (Long) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val thumb by animateFloatAsState(if (drag != null) 1f else 0f, tween(120), label = "mini-thumb")
    val dur by rememberUpdatedState(duration)
    val seek by rememberUpdatedState(onSeek)
    Canvas(
        Modifier.fillMaxWidth().height(16.dp).pointerInput(Unit) {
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
        val h = 2.dp.toPx() + 1.dp.toPx() * thumb
        drawRect(track, Offset(0f, cy - h / 2), Size(size.width, h))
        drawRect(primary, Offset(0f, cy - h / 2), Size(size.width * frac, h))
        if (thumb > 0.01f) drawCircle(primary, 6.dp.toPx() * thumb, Offset(size.width * frac, cy))
    }
}

/**
 * Минималистичный таймлайн большого плеера: тонкая линия без ползунка. При касании и перетаскивании
 * линия чуть утолщается и появляется небольшая точка. Цвета — из темы.
 *
 * @param onDragging позиция в мс, пока тянут; null — отпустили (после [onSeek]).
 */
@Composable
fun MinimalTimeline(
    position: SmoothPosition,
    duration: Long,
    onDragging: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val grow by animateFloatAsState(if (drag != null) 1f else 0f, tween(160), label = "timeline-grow")
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    val dur by rememberUpdatedState(duration)
    val seek by rememberUpdatedState(onSeek)
    val dragging by rememberUpdatedState(onDragging)
    Canvas(
        modifier.fillMaxWidth().height(28.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (dur <= 0L) return@awaitEachGesture
                    down.consume()
                    var f = (down.position.x / size.width).coerceIn(0f, 1f)
                    drag = f
                    dragging((dur * f).toLong())
                    do {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull()
                        if (c != null) {
                            f = (c.position.x / size.width).coerceIn(0f, 1f)
                            drag = f
                            dragging((dur * f).toLong())
                            c.consume()
                        }
                    } while (ev.changes.any { it.pressed })
                    seek((dur * f).toLong())
                    drag = null
                    dragging(null)
                }
            }
    ) {
        val frac = drag ?: if (dur > 0) (position.ms / dur).coerceIn(0f, 1f) else 0f
        val h = (2.dp + 2.dp * grow).toPx()
        val cy = size.height / 2
        val r = CornerRadius(h / 2, h / 2)
        drawRoundRect(track, Offset(0f, cy - h / 2), Size(size.width, h), r)
        if (frac > 0f) {
            drawRoundRect(primary, Offset(0f, cy - h / 2), Size(size.width * frac, h), r)
        }
        if (grow > 0.01f) drawCircle(primary, 6.dp.toPx() * grow, Offset(size.width * frac, cy))
    }
}
