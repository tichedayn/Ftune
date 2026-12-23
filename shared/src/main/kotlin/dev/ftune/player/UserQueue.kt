package dev.ftune.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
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
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File

/** Только то, что пользователь сам добавил в очередь (mediaId = путь к файлу), в порядке проигрывания. */
object UserQueue {
    var ids by mutableStateOf(emptyList<String>())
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
        confirmButton = { TextButton(onClick = { open = false }) { Text(tr("Готово")) } }
    )
}

private val QUEUE_ROW = 56.dp

/** Список очереди: строку можно тащить мышью, а пальцем — за значок слева или после долгого нажатия. */
@Composable
private fun QueueList(ids: List<String>, onMove: (Int, Int) -> Unit, onRemove: (String) -> Unit) {
    val state = rememberLazyListState()
    val rowPx = with(LocalDensity.current) { QUEUE_ROW.toPx() }
    var dragId by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableStateOf(0f) }
    var local by remember { mutableStateOf<List<String>?>(null) }
    // пока тащим, порядок свой; если очередь за это время изменилась (сменился трек), берём новую
    val current by rememberUpdatedState(ids)
    val shown = local?.takeIf { it.size == ids.size && it.toSet() == ids.toSet() } ?: ids
    val move by rememberUpdatedState(onMove)

    /** Меняет местами с соседями, пока смещение больше половины строки. */
    fun settle() {
        val id = dragId ?: return
        val list = (local?.takeIf { it.toSet() == current.toSet() } ?: current).toMutableList()
        var i = list.indexOf(id)
        if (i < 0) return
        val first = state.firstVisibleItemIndex
        val scroll = state.firstVisibleItemScrollOffset
        var touched = false
        while (offset > rowPx / 2 && i < list.lastIndex) {
            touched = touched || i == first || i + 1 == first
            list.add(i + 1, list.removeAt(i)); i++; offset -= rowPx
        }
        while (offset < -rowPx / 2 && i > 0) {
            touched = touched || i == first || i - 1 == first
            list.add(i - 1, list.removeAt(i)); i--; offset += rowPx
        }
        offset = offset.coerceIn(-rowPx, rowPx)
        local = list
        // LazyColumn держится за ключ первой строки: без этого список прыгает при её перестановке
        if (touched) state.requestScrollToItem(first, scroll)
    }

    fun finish() {
        val id = dragId ?: return
        val from = current.indexOf(id)
        val to = local?.indexOf(id) ?: from
        if (from >= 0 && to >= 0 && from != to) move(from, to.coerceAtMost(current.lastIndex))
        dragId = null
        local = null
        offset = 0f
    }

    // автопрокрутка, когда строку подвели к краю списка
    LaunchedEffect(dragId) {
        while (dragId != null) {
            withFrameNanos { }
            val info = state.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == dragId } ?: continue
            val top = item.offset + offset
            val step = when {
                top < info.viewportStartOffset -> -rowPx / 8
                top + item.size > info.viewportEndOffset -> rowPx / 8
                else -> 0f
            }
            if (step != 0f) {
                offset += state.scrollBy(step)
                settle()
            }
        }
    }

    fun Modifier.dragRow(id: String, immediate: Boolean) = pointerInput(id, immediate) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val start = if (immediate || down.type == PointerType.Mouse)
                awaitVerticalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
            else awaitLongPressOrCancellation(down.id)
            if (start != null && dragId == null) {
                offset = 0f
                dragId = id
                try {
                    drag(start.id) { change ->
                        offset += change.positionChange().y
                        change.consume()
                        settle()
                    }
                } finally {
                    finish()
                }
            }
        }
    }

    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), state = state) {
        items(shown, key = { it }) { id ->
            val dragged = id == dragId
            val file = remember(id) { File(id) }
            val cover = remember(id) { File(file.parentFile, file.nameWithoutExtension + ".jpg").takeIf { it.exists() } }
            val artist = remember(id) {
                runCatching { File(file.parentFile, file.nameWithoutExtension + ".txt").readText().trim() }.getOrDefault("")
            }
            val colors = MaterialTheme.colorScheme
            Surface(
                modifier = Modifier.fillMaxWidth().height(QUEUE_ROW)
                    .zIndex(if (dragged) 1f else 0f)
                    .graphicsLayer { translationY = if (dragged) offset else 0f }
                    .dragRow(id, immediate = false),
                shape = RoundedCornerShape(12.dp),
                color = if (dragged) colors.surfaceVariant else Color.Transparent,
                shadowElevation = if (dragged) 6.dp else 0.dp
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(32.dp, QUEUE_ROW).dragRow(id, immediate = true), contentAlignment = Alignment.Center) {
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
    }
}
