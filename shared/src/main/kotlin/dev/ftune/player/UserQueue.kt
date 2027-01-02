package dev.ftune.player

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/** Только то, что пользователь сам добавил в очередь (mediaId = путь к файлу), в порядке проигрывания. */
object UserQueue {
    var ids by mutableStateOf(emptyList<String>())
    /** Добавленные через «Играть следующим»: они стоят впереди остальных, в порядке нажатий. */
    var next = emptySet<String>()
    fun remove(id: String) {
        if (id in ids) ids = ids - id
    }
}

/** Иконка очереди в углу библиотеки: горит, только когда в очереди есть треки. */
@Composable
fun QueueButton(modifier: Modifier, onPlay: (Boolean) -> Unit, onMove: (Int, Int) -> Unit, onRemove: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val ids = UserQueue.ids
    val lit = ids.isNotEmpty()
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = { open = true },
        enabled = lit,
        modifier = modifier.padding(12.dp).size(48.dp),
        shape = CircleShape,
        color = if (lit) colors.primary else colors.surfaceVariant.copy(alpha = 0.6f),
        shadowElevation = if (lit) 6.dp else 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.QueueMusic, tr("Очередь"), tint = if (lit) colors.onPrimary else colors.onSurfaceVariant.copy(alpha = 0.4f))
        }
    }
    if (open && lit) AlertDialog(
        onDismissRequest = { open = false },
        title = { DialogTitle(Icons.Rounded.QueueMusic, tr("Очередь")) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onPlay(false); open = false }) { Text(tr("Играть"), maxLines = 1) }
                    FilledTonalButton(onClick = { onPlay(true); open = false }) { Text(tr("Вперемешку"), maxLines = 1) }
                }
                QueueList(ids, onMove, onRemove)
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(tr("Готово")) } },
        dismissButton = {
            TextButton(onClick = { open = false; ids.toList().forEach(onRemove) }) { Text(tr("Очистить очередь")) }
        }
    )
}

private val QUEUE_ROW = 56.dp

/**
 * Список очереди: строку можно тащить мышью, а пальцем — за значок слева или после долгого нажатия.
 * Жест висит на неподвижной обёртке списка, а тащимая строка рисуется поверх него отдельной копией:
 * как бы далеко ни увели указатель и куда бы ни пролистался список, перетаскивание не обрывается.
 */
@Composable
private fun QueueList(ids: List<String>, onMove: (Int, Int) -> Unit, onRemove: (String) -> Unit) {
    val state = rememberLazyListState()
    val density = LocalDensity.current
    val rowPx = with(density) { QUEUE_ROW.toPx() }
    val handlePx = with(density) { 32.dp.toPx() }
    val removePx = with(density) { 40.dp.toPx() }
    var dragId by remember { mutableStateOf<String?>(null) }
    // top — где нарисована тащимая строка (всегда внутри списка), want — куда её тянет указатель
    var top by remember { mutableStateOf(0f) }
    var want by remember { mutableStateOf(0f) }
    var local by remember { mutableStateOf<List<String>?>(null) }
    // пока тащим, порядок свой; если очередь за это время изменилась (сменился трек), берём новую
    val current by rememberUpdatedState(ids)
    val shown = local?.takeIf { it.size == ids.size && it.toSet() == ids.toSet() } ?: ids
    val move by rememberUpdatedState(onMove)
    val scope = rememberCoroutineScope()
    var settling by remember { mutableStateOf(false) }

    fun order(): List<String> = local?.takeIf { it.size == current.size && it.toSet() == current.toSet() } ?: current

    fun clampTop() {
        val info = state.layoutInfo
        val min = info.viewportStartOffset.toFloat()
        top = want.coerceIn(min, maxOf(min, info.viewportEndOffset - rowPx))
    }

    /** Переносит трек на то место списка, над которым сейчас середина тащимой строки. */
    fun settle() {
        val id = dragId ?: return
        val list = order().toMutableList()
        val i = list.indexOf(id)
        if (i < 0) return
        val center = top + rowPx / 2
        val to = state.layoutInfo.visibleItemsInfo
            .firstOrNull { center >= it.offset && center < it.offset + it.size }?.index ?: return
        if (to == i || to > list.lastIndex) return
        val first = state.firstVisibleItemIndex
        val scroll = state.firstVisibleItemScrollOffset
        list.add(to, list.removeAt(i))
        local = list
        // LazyColumn держится за ключ первой строки: без этого список прыгает при её перестановке
        if (first in minOf(i, to)..maxOf(i, to)) state.requestScrollToItem(first, scroll)
    }

    fun finish() {
        val id = dragId ?: return
        clampTop()
        settle()
        val from = current.indexOf(id)
        val to = order().indexOf(id)
        if (from >= 0 && to >= 0 && from != to) move(from, to)
        // отпущенная строка доезжает до своего места, а не прыгает в него
        settling = true
        scope.launch {
            try {
                repeat(2) { withFrameNanos { } }
                val target = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }?.offset?.toFloat() ?: top
                animate(top, target, animationSpec = tween(160)) { value, _ -> top = value }
            } finally {
                dragId = null
                local = null
                settling = false
            }
        }
    }

    // перестановка и автопрокрутка: пока указатель за краем списка, он листается
    LaunchedEffect(dragId) {
        while (dragId != null) {
            withFrameNanos { }
            if (settling) continue
            clampTop()
            val over = want - top
            if (over != 0f) {
                // чем дальше увели за край, тем быстрее листаем
                val speed = abs(over).coerceIn(rowPx / 16, rowPx / 4)
                state.scrollBy(if (over > 0f) speed else -speed)
            }
            settle()
        }
    }

    val reorder = Modifier.pointerInput(Unit) {
        // всё слушаем на проходе Initial: раньше прокрутки списка и кнопок внутри строк
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (dragId != null || down.position.x > size.width - removePx) return@awaitEachGesture
            val y = down.position.y
            val row = state.layoutInfo.visibleItemsInfo
                .firstOrNull { y >= it.offset && y < it.offset + it.size } ?: return@awaitEachGesture
            val id = row.key as? String ?: return@awaitEachGesture

            if (down.type == PointerType.Mouse || down.position.x < handlePx) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed) return@awaitEachGesture
                    if (abs(change.position.y - y) > viewConfiguration.touchSlop) break
                }
            } else if (awaitLongPressOrCancellation(down.id) == null) return@awaitEachGesture

            val grab = y - row.offset
            want = row.offset.toFloat()
            top = want
            dragId = id
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                        ?: break
                    val released = !change.pressed
                    // положение берём от указателя напрямую: ошибка не накапливается
                    want = change.position.y - grab
                    change.consume()
                    clampTop()
                    if (released) break
                }
            } finally {
                finish()
            }
        }
    }

    Box(Modifier.fillMaxWidth().then(reorder)) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), state = state) {
            items(shown, key = { it }) { id ->
                val hidden = id == dragId
                // на месте тащимой строки остаётся пустота
                QueueRow(id, Modifier.animateItem().graphicsLayer { alpha = if (hidden) 0f else 1f }, false, onRemove)
            }
        }
        dragId?.takeIf { it in ids }?.let { id ->
            QueueRow(id, Modifier.offset { IntOffset(0, top.roundToInt()) }, true, onRemove)
        }
    }
}

@Composable
private fun QueueRow(id: String, modifier: Modifier, lifted: Boolean, onRemove: (String) -> Unit) {
    val file = remember(id) { File(id) }
    val cover = remember(id) { coverFile(file.parentFile, file.nameWithoutExtension).takeIf { it.exists() } }
    val artist = remember(id) {
        readArtist(file.parentFile, file.nameWithoutExtension)
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().height(QUEUE_ROW),
        shape = RoundedCornerShape(12.dp),
        color = if (lifted) colors.surfaceVariant else Color.Transparent,
        shadowElevation = if (lifted) 6.dp else 0.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp, QUEUE_ROW), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.DragHandle, tr("Перетащить"), Modifier.size(20.dp), tint = colors.onSurfaceVariant.copy(alpha = 0.6f))
            }
            Cover(cover, Modifier.size(44.dp), corner = 8.dp, iconSize = 20.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    titleText(file.nameWithoutExtension, artist, colors.onSurfaceVariant),
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (artist.isNotEmpty()) Text(
                    artist, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { onRemove(id) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, null) }
        }
    }
}
