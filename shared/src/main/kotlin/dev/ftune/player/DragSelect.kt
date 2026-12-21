package dev.ftune.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Выделение списка одним жестом: зажать строку и, не отпуская, вести палец (мышь) вверх или вниз —
 * все строки между точкой нажатия и текущей позицией выделяются. Если строка, с которой начали,
 * уже была выделена, жест, наоборот, снимает выделение. У краёв списка он сам прокручивается.
 *
 * @param orderedIds идентификаторы выделяемых строк в порядке списка
 * @param keyToId    превращает ключ элемента LazyColumn в идентификатор (null — это не выделяемая строка)
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun Modifier.dragSelect(
    state: LazyListState,
    orderedIds: () -> List<String>,
    keyToId: (Any) -> String?,
    selection: () -> Set<String>,
    onSelection: (Set<String>) -> Unit
): Modifier {
    val haptic = LocalHapticFeedback.current
    val ordered by rememberUpdatedState(orderedIds)
    val toId by rememberUpdatedState(keyToId)
    val current by rememberUpdatedState(selection)
    val apply by rememberUpdatedState(onSelection)

    return this.pointerInput(state) {
        coroutineScope {
            val scope = this
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                // мышью — только левая кнопка (правая открывает меню)
                if (down.type == PointerType.Mouse && currentEvent.buttons.isSecondaryPressed) return@awaitEachGesture

                // 1. ждём «зажатие»: палец/кнопка удержаны на месте дольше обычного нажатия
                var cancelled = false
                val timedOut = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val c = ev.changes.firstOrNull { it.id == down.id }
                        if (c == null || !c.pressed || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            cancelled = true
                            return@withTimeoutOrNull
                        }
                    }
                } == null
                if (cancelled || !timedOut) return@awaitEachGesture

                fun idAt(y: Float): String? {
                    val items = state.layoutInfo.visibleItemsInfo
                    val hit = items.firstOrNull { y >= it.offset && y < it.offset + it.size } ?: return null
                    return toId(hit.key)
                }

                val ids = ordered()
                val anchorId = idAt(down.position.y) ?: return@awaitEachGesture
                val anchor = ids.indexOf(anchorId)
                if (anchor < 0) return@awaitEachGesture

                val base = current()
                val adding = anchorId !in base
                var lastY = down.position.y
                var lastId = anchorId

                fun update() {
                    val now = ordered()
                    val a = now.indexOf(anchorId)
                    val b = now.indexOf(lastId)
                    if (a < 0 || b < 0) return
                    val range = now.subList(minOf(a, b), maxOf(a, b) + 1)
                    apply(if (adding) base + range else base - range.toSet())
                }

                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                update()

                // 2. тянем: прокрутка у краёв и пересчёт диапазона
                val height = size.height.toFloat()
                val edge = 56.dp.toPx()
                val job = scope.launch {
                    while (isActive) {
                        val speed = when {
                            lastY < edge -> -(edge - lastY) / edge
                            lastY > height - edge -> (lastY - (height - edge)) / edge
                            else -> 0f
                        }
                        if (speed != 0f) {
                            state.scrollBy(speed.coerceIn(-1f, 1f) * 28.dp.toPx())
                            idAt(lastY.coerceIn(0f, height - 1f))?.let { lastId = it }
                            update()
                        }
                        delay(16)
                    }
                }
                try {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                        // не даём строке получить «клик», а списку — начать обычную прокрутку
                        ev.changes.forEach { it.consume() }
                        if (!c.pressed) break
                        lastY = c.position.y
                        idAt(lastY.coerceIn(0f, height - 1f))?.let { lastId = it }
                        update()
                    }
                } finally {
                    job.cancel()
                }
            }
        }
    }
}
